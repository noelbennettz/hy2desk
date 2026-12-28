package us.leaf3stones.hy2desk.proxy

import us.leaf3stones.hy2desk.AppPaths
import us.leaf3stones.hy2desk.quiet
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Loopback HTTP server that hands the generated PAC script to the desktop.
 *
 * Browsers and system proxy stacks fetch auto-config by URL, so a real HTTP
 * endpoint is the one form that works the same on Windows, macOS, GNOME and KDE.
 * The server only answers the PAC path on 127.0.0.1 and dies with the session.
 */
class PacServer {
    private var server: ServerSocket? = null
    private var pool: ExecutorService? = null
    private var scriptPort = -1
    private var scriptList = ""

    @Volatile
    private var body: ByteArray = ByteArray(0)

    /** PAC URL while the server is running, otherwise null. */
    val url: String? get() = server?.let { "http://127.0.0.1:${it.localPort}/proxy.pac" }

    val isRunning: Boolean get() = server?.isClosed == false

    /** Start serving a PAC script for [proxyPort] and direct-list [list]; returns the URL or null. */
    @Synchronized
    fun start(proxyPort: Int, list: String = "local"): String? {
        val current = server
        if (current != null && !current.isClosed && scriptPort == proxyPort && scriptList == list) return url
        stopLocked()
        return try {
            val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
            body = PacScript.render(proxyPort, list).toByteArray(Charsets.UTF_8)
            scriptPort = proxyPort
            scriptList = list
            server = socket
            val executor = Executors.newCachedThreadPool { runnable ->
                Thread(runnable, "hy2desk-pac").apply { isDaemon = true }
            }
            pool = executor
            acceptLoop(socket, executor)
            url
        } catch (e: Exception) {
            AppPaths.log("PAC server start failed: ${e.message}")
            stopLocked()
            null
        }
    }

    @Synchronized
    fun stop() {
        stopLocked()
    }

    private fun stopLocked() {
        quiet { server?.close() }
        server = null
        quiet { pool?.shutdownNow() }
        pool = null
        scriptPort = -1
        scriptList = ""
    }

    private fun acceptLoop(server: ServerSocket, executor: ExecutorService) {
        executor.execute {
            while (!server.isClosed) {
                val client = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                try {
                    executor.execute { handle(client) }
                } catch (_: Exception) {
                    quiet { client.close() }
                }
            }
        }
    }

    private fun handle(client: Socket) {
        try {
            client.use { socket ->
                socket.soTimeout = 5_000
                val input = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                val requestLine = input.readLine() ?: return
                if (requestLine.length > MAX_REQUEST_LINE) return
                var headers = 0
                while (headers < MAX_HEADER_LINES) {
                    val line = input.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.length > MAX_HEADER_LINE) return
                    headers++
                }
                val parts = requestLine.split(" ")
                val method = parts.getOrNull(0).orEmpty()
                val path = parts.getOrNull(1)?.substringBefore('?')
                val out = socket.getOutputStream()
                if ((method == "GET" || method == "HEAD") && path == "/proxy.pac") {
                    val data = body
                    val header = "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: application/x-ns-proxy-autoconfig\r\n" +
                        "Content-Length: ${data.size}\r\n" +
                        "Cache-Control: no-store\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(header.toByteArray(Charsets.US_ASCII))
                    if (method == "GET") out.write(data)
                    out.flush()
                } else {
                    val header = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                    out.write(header.toByteArray(Charsets.US_ASCII))
                    out.flush()
                }
            }
        } catch (_: Exception) {
        }
    }

    private companion object {
        // Loopback-only server, but cap request lines so a local client cannot
        // make the reader allocate an unbounded line.
        const val MAX_REQUEST_LINE = 512
        const val MAX_HEADER_LINE = 4096
        const val MAX_HEADER_LINES = 64
    }
}
