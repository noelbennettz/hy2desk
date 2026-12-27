package us.leaf3stones.hy2desk

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import us.leaf3stones.hy2desk.core.CoreProcess
import us.leaf3stones.hy2desk.core.reserveLoopbackPorts
import us.leaf3stones.hy2desk.data.HysteriaConfigBuilder
import us.leaf3stones.hy2desk.data.Profile
import us.leaf3stones.hy2desk.proxy.LocalProxy
import java.io.DataInputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * End-to-end check against a real local Hysteria 2 server:
 * browser-like client -> counting relay -> core (HTTP and SOCKS5) -> server ->
 * a local HTTP origin. Runs on every platform once the host's core binary has
 * been fetched with scripts/core.sh; the test certificate is committed (test
 * only) so no external tools are needed.
 */
class IntegrationTest {
    private var server: Process? = null
    private var core: CoreProcess? = null
    private var relay: LocalProxy? = null
    private var origin: HttpServer? = null
    private val tempDirs = mutableListOf<Path>()

    companion object {
        private lateinit var workDir: Path

        @BeforeClass
        @JvmStatic
        fun setUpPaths() {
            workDir = Files.createTempDirectory("hy2desk-it")
            System.setProperty("hy2desk.configDir", workDir.resolve("config").toString())
            System.setProperty("hy2desk.cacheDir", workDir.resolve("cache").toString())
        }
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    /** Copy the committed test certificate (CN=localhost, valid until 2036) into [dir]. */
    private fun copyTestCert(dir: Path) {
        for (name in listOf("cert.pem", "key.pem")) {
            val stream = IntegrationTest::class.java.getResourceAsStream("/testdata/$name")
                ?: error("missing test certificate resource $name")
            Files.write(dir.resolve(name), stream.use { it.readBytes() })
        }
    }

    @Before
    fun requirePrerequisites() {
        assumeTrue("needs the bundled core for ${AppPaths.corePlatform}", AppPaths.coreResourceAvailable())
    }

    @After
    fun tearDown() {
        quiet { relay?.stop() }
        quiet { core?.stop() }
        quiet { server?.destroyForcibly()?.waitFor(2, TimeUnit.SECONDS) }
        quiet { origin?.stop(0) }
        tempDirs.forEach { dir -> quiet { dir.toFile().deleteRecursively() } }
    }

    @Test
    fun `http and socks5 proxies relay through a local hysteria server and count bytes`() {
        val dir = Files.createTempDirectory("hy2desk-it-run").also { tempDirs.add(it) }
        copyTestCert(dir)
        val binary = AppPaths.coreBinary()
        require(binary.toFile().canExecute() || binary.toFile().setExecutable(true))

        // Origin server the tunnel exits to.
        val originPort = freePort()
        origin = HttpServer.create(InetSocketAddress("127.0.0.1", originPort), 0).also { srv ->
            srv.createContext("/hello") { ex ->
                val body = "hello-from-origin".toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            srv.start()
        }

        // Hysteria 2 server.
        val serverPort = freePort()
        val serverConfig = dir.resolve("server.yaml")
        Files.writeString(
            serverConfig,
            """
            listen: 127.0.0.1:$serverPort
            tls:
              cert: "${dir.resolve("cert.pem").toString().replace("\\", "/")}"
              key: "${dir.resolve("key.pem").toString().replace("\\", "/")}"
            auth:
              type: password
              password: "testpass"
            """.trimIndent() + "\n",
        )
        val serverLog = StringBuilder()
        server = ProcessBuilder(binary.toString(), "server", "-c", serverConfig.toString())
            .redirectErrorStream(true)
            .start()
            .also { proc ->
                Thread {
                    try {
                        proc.inputStream.bufferedReader().forEachLine { line ->
                            synchronized(serverLog) { serverLog.appendLine(line) }
                        }
                    } catch (_: Exception) {
                    }
                }.apply { isDaemon = true; start() }
            }
        waitFor(20_000) { synchronized(serverLog) { serverLog.contains("server up and running") } }
        assertTrue(
            "server did not start: $serverLog",
            synchronized(serverLog) { serverLog.contains("server up and running") },
        )

        // Core process with the same YAML builder the app uses (no auth, lazy on).
        val profile = Profile(
            id = "it",
            name = "it",
            server = "127.0.0.1",
            port = serverPort,
            auth = "testpass",
            insecure = true,
        )
        val reserved = reserveLoopbackPorts()!!
        val internalSocks = reserved.socksPort
        val internalHttp = reserved.httpPort
        val clientConfig = dir.resolve("client.yaml")
        Files.writeString(
            clientConfig,
            HysteriaConfigBuilder.build(
                profile = profile,
                proxyAuth = null,
                socksPort = internalSocks,
                httpPort = internalHttp,
                lazy = true,
            ),
        )
        reserved.close()
        val coreLog = StringBuilder()
        val c = CoreProcess(binary)
        core = c
        assertTrue(
            c.start(
                configFile = clientConfig,
                onLine = { line -> synchronized(coreLog) { coreLog.appendLine(line) } },
                onExit = {},
            ),
        )
        assertTrue(
            "core did not listen: $coreLog",
            CoreProcess.awaitListening(listOf(internalHttp, internalSocks), 15_000) { c.isAlive },
        )

        val relayReserved = reserveLoopbackPorts()!!
        val preferredHttp = relayReserved.httpPort
        val preferredSocks = relayReserved.socksPort
        relayReserved.close()
        val proxy = LocalProxy()
        relay = proxy
        assertTrue(proxy.start(preferredHttp, preferredSocks, internalHttp, internalSocks))

        // 1) HTTP proxy request (absolute-form GET through CONNECT-capable HTTP proxy).
        val httpResponse = httpViaProxy(proxy.httpPort, originPort)
        assertTrue("unexpected HTTP response: $httpResponse", httpResponse.contains("hello-from-origin"))
        assertTrue(
            "expected HTTP 200: $httpResponse",
            httpResponse.startsWith("HTTP/1.1 200") || httpResponse.startsWith("HTTP/1.0 200"),
        )
        val afterHttp = waitForCounts(proxy)

        // 2) SOCKS5 CONNECT through the relay.
        val socksResponse = socksHttpViaProxy(proxy.socksPort, originPort)
        assertTrue("unexpected SOCKS response: $socksResponse", socksResponse.contains("hello-from-origin"))
        val afterSocks = waitForCounts(proxy)
        assertTrue("relay should count upload bytes: $afterHttp -> $afterSocks", afterSocks.first > afterHttp.first)
        assertTrue("relay should count download bytes", afterSocks.second > afterHttp.second)
    }

    private fun waitForCounts(proxy: LocalProxy): Pair<Long, Long> {
        val deadline = System.currentTimeMillis() + 2_000
        var last = proxy.totals()
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(50)
            val now = proxy.totals()
            if (now == last && now.first > 0 && now.second > 0) return now
            last = now
        }
        return proxy.totals()
    }

    private fun httpViaProxy(httpPort: Int, originPort: Int): String {
        Socket().use { socket ->
            socket.soTimeout = 15_000
            socket.connect(InetSocketAddress("127.0.0.1", httpPort), 2_000)
            val request = "GET http://127.0.0.1:$originPort/hello HTTP/1.1\r\n" +
                "Host: 127.0.0.1:$originPort\r\n" +
                "Connection: close\r\n\r\n"
            socket.getOutputStream().write(request.toByteArray())
            socket.getOutputStream().flush()
            return socket.getInputStream().readBytes().decodeToString()
        }
    }

    private fun socksHttpViaProxy(socksPort: Int, originPort: Int): String {
        Socket().use { socket ->
            socket.soTimeout = 15_000
            socket.connect(InetSocketAddress("127.0.0.1", socksPort), 2_000)
            val out = socket.getOutputStream()
            val input = DataInputStream(socket.getInputStream())
            out.write(byteArrayOf(0x05, 0x01, 0x00))
            out.flush()
            val greeting = ByteArray(2)
            input.readFully(greeting)
            assertTrue(
                "unexpected SOCKS greeting: ${greeting.toList()}",
                greeting[0].toInt() == 5 && greeting[1].toInt() == 0,
            )
            val connect = byteArrayOf(
                0x05, 0x01, 0x00, 0x01,
                127, 0, 0, 1,
                ((originPort shr 8) and 0xFF).toByte(), (originPort and 0xFF).toByte(),
            )
            out.write(connect)
            out.flush()
            val head = ByteArray(4)
            input.readFully(head)
            assertTrue("unexpected SOCKS reply: ${head.toList()}", head[0].toInt() == 5 && head[1].toInt() == 0)
            // consume the bound address (IPv4 4+2 bytes)
            input.readFully(ByteArray(6))
            val request = "GET /hello HTTP/1.1\r\nHost: 127.0.0.1:$originPort\r\nConnection: close\r\n\r\n"
            out.write(request.toByteArray())
            out.flush()
            return input.readBytes().decodeToString()
        }
    }

    private fun waitFor(timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(50)
        }
    }
}
