package us.leaf3stones.hy2desk

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import us.leaf3stones.hy2desk.core.CoreProcess
import us.leaf3stones.hy2desk.core.reserveLoopbackPorts
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket

class CoreProcessTest {
    @Test
    fun `reserved ports are distinct loopback ports and are released on close`() {
        val reserved = reserveLoopbackPorts()!!
        assertNotEquals(reserved.socksPort, reserved.httpPort)
        assertTrue(reserved.socksPort > 0 && reserved.httpPort > 0)
        val clash = ServerSocket()
        try {
            clash.bind(InetSocketAddress("127.0.0.1", reserved.socksPort))
            throw AssertionError("reserved port should not be bindable by another socket")
        } catch (_: IOException) {
            // Expected: the reservation holds the port until close().
        } finally {
            clash.close()
        }
        reserved.close()
        ServerSocket().use { it.bind(InetSocketAddress("127.0.0.1", reserved.socksPort)) }
        reserved.close() // idempotent
    }

    @Test
    fun `awaitListening rejects a core that dies before the settle check`() {
        ServerSocket().use { server ->
            var checks = 0
            val ready = CoreProcess.awaitListening(
                port = server.localPort,
                timeoutMs = 2_000,
                settleMs = 120,
                alive = {
                    checks++
                    checks <= 1
                },
            )
            assertFalse("a dead core must not be considered listening", ready)
        }
    }

    @Test
    fun `awaitListening returns false promptly when the process is already gone`() {
        val started = System.currentTimeMillis()
        assertFalse(CoreProcess.awaitListening(port = 1, timeoutMs = 2_000, settleMs = 0) { false })
        assertTrue("dead-process check should not wait for the timeout", System.currentTimeMillis() - started < 1_000)
    }
}
