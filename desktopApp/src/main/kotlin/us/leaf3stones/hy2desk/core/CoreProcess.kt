package us.leaf3stones.hy2desk.core

import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Lifecycle state of the local proxy session. */
sealed interface TunnelState {
    data object Idle : TunnelState
    data object Connecting : TunnelState
    data object Connected : TunnelState
    data object Disconnecting : TunnelState
    data class Error(val message: String) : TunnelState
}

data class TrafficStats(
    val txRate: Long = 0,
    val rxRate: Long = 0,
    val txTotal: Long = 0,
    val rxTotal: Long = 0,
)

/** The official Hysteria core running as a child process. */
class CoreProcess(private val binary: Path) {
    private var process: Process? = null

    val isAlive: Boolean get() = process?.isAlive == true

    /**
     * Start `hysteria -c <config>`. [onLine] receives merged stdout/stderr lines
     * and [onExit] runs once when the process ends (intentional or not).
     */
    fun start(configFile: Path, onLine: (String) -> Unit, onExit: () -> Unit): Boolean {
        if (process?.isAlive == true) return true
        val started = try {
            ProcessBuilder(binary.toString(), "-c", configFile.toString())
                .redirectErrorStream(true)
                .start()
        } catch (e: Exception) {
            onLine("failed to start core: ${e.message}")
            return false
        }
        process = started
        thread(isDaemon = true, name = "hysteria-core-log") {
            try {
                started.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        try {
                            onLine(line)
                        } catch (_: Exception) {
                        }
                    }
                }
            } catch (_: Exception) {
                // Expected when the process is destroyed mid-read.
            } finally {
                try {
                    onExit()
                } catch (_: Exception) {
                }
            }
        }
        return true
    }

    /** Stop the core: SIGTERM, then SIGKILL if it does not leave in time. */
    fun stop() {
        val p = process ?: return
        process = null
        try {
            p.destroy()
            if (!p.waitFor(3, TimeUnit.SECONDS)) {
                p.destroyForcibly()
                p.waitFor(2, TimeUnit.SECONDS)
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val LOOPBACK = "127.0.0.1"

        /** Wait until something accepts TCP connections on loopback:[port]. */
        fun awaitListening(port: Int, timeoutMs: Long = 10_000, alive: () -> Boolean = { true }): Boolean {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                if (!alive()) return false
                try {
                    Socket().use { it.connect(InetSocketAddress(LOOPBACK, port), 400) }
                    return true
                } catch (_: Exception) {
                    try {
                        Thread.sleep(60)
                    } catch (_: InterruptedException) {
                        return false
                    }
                }
            }
            return false
        }

        /** A free loopback TCP port, found by binding and releasing it. */
        fun freePort(): Int? = try {
            ServerSocket(0).use { it.localPort }
        } catch (_: IOException) {
            null
        }

        /** A pair of distinct free loopback ports. */
        fun freePorts(): Pair<Int, Int>? = try {
            ServerSocket(0).use { first ->
                ServerSocket(0).use { second -> first.localPort to second.localPort }
            }
        } catch (_: IOException) {
            null
        }
    }
}
