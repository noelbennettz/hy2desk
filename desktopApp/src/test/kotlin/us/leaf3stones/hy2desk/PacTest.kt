package us.leaf3stones.hy2desk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import us.leaf3stones.hy2desk.proxy.PacScript
import us.leaf3stones.hy2desk.proxy.PacServer
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files

class PacTest {
    @Test
    fun `bundled direct list is present and rendered into the PAC script`() {
        assertTrue(PacScript.directDomainCount > 5_000)
        val script = PacScript.render(18080)
        assertTrue(script.contains("PROXY 127.0.0.1:18080"))
        assertTrue(script.contains("\"cn\":1"))
        assertTrue(script.contains("\"baidu.com\":1"))
        assertTrue(script.contains("\"qq.com\":1"))
        assertTrue(script.contains("FindProxyForURL"))
        assertFalse(script.contains("\"cn\":1,\"cn\":1"))
    }

    @Test
    fun `PAC script sends local and China hosts direct and the rest to the proxy`() {
        val node = findNode()
        assumeTrue("node not on PATH; skipping JS evaluation", node != null)
        val dir = Files.createTempDirectory("hy2desk-pac-js")
        try {
            val pac = dir.resolve("proxy.pac")
            Files.writeString(pac, PacScript.render(18080))
            val runner = dir.resolve("run.js")
            Files.writeString(
                runner,
                """
                const fs = require('fs');
                const vm = require('vm');
                const ctx = {};
                vm.createContext(ctx);
                vm.runInContext(fs.readFileSync(process.argv[2], 'utf8'), ctx);
                const cases = [
                  ['http://localhost:8080/', 'localhost', 'DIRECT'],
                  ['http://printer/', 'printer', 'DIRECT'],
                  ['http://nas.local/', 'nas.local', 'DIRECT'],
                  ['http://192.168.1.1/', '192.168.1.1', 'DIRECT'],
                  ['http://10.0.0.8/', '10.0.0.8', 'DIRECT'],
                  ['http://127.0.0.1:8080/', '127.0.0.1', 'DIRECT'],
                  ['http://[::1]/', '::1', 'DIRECT'],
                  ['https://www.baidu.com/', 'www.baidu.com', 'DIRECT'],
                  ['https://www.qq.com/', 'www.qq.com', 'DIRECT'],
                  ['https://example.cn/', 'example.cn', 'DIRECT'],
                  ['https://www.google.com/', 'www.google.com', 'PROXY 127.0.0.1:18080'],
                  ['http://8.8.8.8/', '8.8.8.8', 'PROXY 127.0.0.1:18080'],
                  ['http://[2001:4860:4860::8888]/', '2001:4860:4860::8888', 'PROXY 127.0.0.1:18080']
                ];
                for (const [url, host, want] of cases) {
                  const got = ctx.FindProxyForURL(url, host);
                  if (got !== want) {
                    console.error(host + ': got ' + got + ', want ' + want);
                    process.exit(1);
                  }
                }
                """.trimIndent(),
            )
            val process = ProcessBuilder(node, runner.toString(), pac.toString()).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val code = process.waitFor()
            assertEquals("node PAC check failed: $output", 0, code)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `PAC server serves only the script path on loopback`() {
        val server = PacServer()
        try {
            assertNull(server.url)
            val url = server.start(18081)
            assertNotNull(url)
            assertTrue(url!!.startsWith("http://127.0.0.1:"))
            assertTrue(server.isRunning)

            val ok = URL(url).openConnection() as HttpURLConnection
            ok.connectTimeout = 3_000
            ok.readTimeout = 5_000
            assertEquals(200, ok.responseCode)
            assertTrue(ok.contentType.orEmpty().startsWith("application/x-ns-proxy-autoconfig"))
            val body = ok.inputStream.bufferedReader().use { it.readText() }
            assertTrue(body.contains("PROXY 127.0.0.1:18081"))
            assertTrue(body.contains("FindProxyForURL"))

            val base = url.substringBefore("/proxy.pac")
            val missing = URL("$base/not-here").openConnection() as HttpURLConnection
            missing.connectTimeout = 3_000
            missing.readTimeout = 5_000
            assertEquals(404, missing.responseCode)

            server.stop()
            assertFalse(server.isRunning)
            assertNull(server.url)
        } finally {
            server.stop()
        }
    }

    private fun findNode(): String? {
        val path = System.getenv("PATH").orEmpty()
        val names = if (AppPaths.os == "windows") listOf("node.exe") else listOf("node", "nodejs")
        for (dir in path.split(File.pathSeparator)) {
            if (dir.isBlank()) continue
            for (name in names) {
                val candidate = File(dir, name)
                if (candidate.isFile && candidate.canExecute()) return candidate.absolutePath
            }
        }
        return null
    }
}
