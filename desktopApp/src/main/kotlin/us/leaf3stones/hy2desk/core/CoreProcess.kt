package us.leaf3stones.hy2desk.core

import kotlin.concurrent.thread
import us.leaf3stones.hy2desk.AppPaths
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Path
import java.util.concurrent.TimeUnit

private const val LOOPBACK = "127.0.0.1"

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
        /**
         * A core left running by a force-quit or crash of an older instance has
         * our session file on its command line. Stop those before starting a new
         * one so orphaned cores do not pile up across restarts.
         */
        fun killOrphanCores() {
            try {
                val marker = AppPaths.sessionDir.toString()
                val binary = AppPaths.coreBinaryPath.toString()
                val self = ProcessHandle.current().pid()
                var killed = 0
                ProcessHandle.allProcesses().forEach { handle ->
                    if (handle.pid() == self) return@forEach
                    val cmd = handle.info().commandLine().orElse("")
                    // Only a process started from our extracted core binary with
                    // a config file inside our private session directory.
                    val looksLikeCore = cmd.contains(binary) && cmd.contains(marker)
                    if (looksLikeCore && handle.isAlive) {
                        handle.destroy()
                        killed++
                    }
                }
                if (killed > 0) AppPaths.log("stopped $killed orphan core process(es)")
            } catch (e: Exception) {
                AppPaths.log("orphan core cleanup failed: ${e.message}")
            }
        }

        /**
         * Wait until every loopback [port] accepts TCP and the process is still
         * alive after a short settle delay. The settle check catches a core that
         * lost a port race to another process and exited on bind failure before
         * the relay forwards any traffic to that port.
         */
        fun awaitListening(
            ports: List<Int>,
            timeoutMs: Long = 10_000,
            settleMs: Long = 200,
            alive: () -> Boolean = { true },
        ): Boolean {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                if (!alive()) return false
                if (ports.all { canConnect(it) }) {
                    if (settleMs > 0) {
                        try {
                            Thread.sleep(settleMs)
                        } catch (_: InterruptedException) {
                            return false
                        }
                    }
                    return alive() && ports.all { canConnect(it) }
                }
                try {
                    Thread.sleep(60)
                } catch (_: InterruptedException) {
                    return false
                }
            }
            return false
        }

        fun awaitListening(
            port: Int,
            timeoutMs: Long = 10_000,
            settleMs: Long = 200,
            alive: () -> Boolean = { true },
        ): Boolean = awaitListening(listOf(port), timeoutMs, settleMs, alive)

        private fun canConnect(port: Int): Boolean = try {
            Socket().use { it.connect(InetSocketAddress(LOOPBACK, port), 400) }
            true
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Two loopback ports held bound while the session YAML is prepared. Callers
 * close the reservation immediately before starting the core so the window in
 * which another local process could take the ports is as small as possible.
 */
class PortReservation internal constructor(
    private val socks: ServerSocket,
    private val http: ServerSocket,
) : AutoCloseable {
    val socksPort: Int = socks.localPort
    val httpPort: Int = http.localPort

    @Volatile
    private var closed = false

    override fun close() {
        if (closed) return
        closed = true
        try {
            socks.close()
        } catch (_: Exception) {
        }
        try {
            http.close()
        } catch (_: Exception) {
        }
    }
}

/** Reserve a distinct pair of loopback ports for the core's internal listeners. */
fun reserveLoopbackPorts(): PortReservation? = try {
    val socks = ServerSocket()
    socks.bind(InetSocketAddress(LOOPBACK, 0))
    val http = try {
        ServerSocket().apply { bind(InetSocketAddress(LOOPBACK, 0)) }
    } catch (e: Exception) {
        socks.close()
        throw e
    }
    PortReservation(socks, http)
} catch (_: IOException) {
    null
}
