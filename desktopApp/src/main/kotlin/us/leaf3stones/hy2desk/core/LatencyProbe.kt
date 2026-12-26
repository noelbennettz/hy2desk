package us.leaf3stones.hy2desk.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import us.leaf3stones.hy2desk.AppPaths
import us.leaf3stones.hy2desk.data.HysteriaConfigBuilder
import us.leaf3stones.hy2desk.data.Profile
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Measures one profile's round-trip latency by talking to the node through a
 * throwaway local core, the same way Hy2droid does it: the Hysteria server only
 * listens on UDP/QUIC, so we ask the core's local HTTP proxy for a generate_204
 * endpoint and time the first response byte. The hostname is resolved by the
 * server, so a polluted local resolver cannot skew the result.
 */
class LatencyProbe(private val binary: java.nio.file.Path) {

    /** Returns the measured latency in ms, or null when the probe failed. */
    suspend fun measure(profile: Profile): Int? = withContext(Dispatchers.IO) {
        if (profile.server.isBlank()) return@withContext null
        val (socksPort, httpPort) = CoreProcess.freePorts() ?: return@withContext null
        val configFile = AppPaths.sessionDir.resolve("latency-${UUID.randomUUID()}.yaml").toFile()
        activeConfigs.add(configFile.absolutePath)
        clearStaleConfigs()
        try {
            configFile.writeText(
                HysteriaConfigBuilder.build(
                    profile,
                    proxyAuth = null,
                    socksPort = socksPort,
                    httpPort = httpPort,
                    lazy = true,
                ),
            )
            val process = startCore(configFile) ?: return@withContext null
            try {
                if (!awaitListening(process, httpPort)) return@withContext null
                PROBE_TARGETS.firstNotNullOfOrNull { roundTrip(httpPort, it) }
            } finally {
                stop(process)
            }
        } catch (e: Exception) {
            AppPaths.log("latency probe failed: ${e.message}")
            null
        } finally {
            activeConfigs.remove(configFile.absolutePath)
            configFile.delete()
        }
    }

    private fun startCore(configFile: File): Process? = try {
        ProcessBuilder(binary.toString(), "-c", configFile.absolutePath)
            .redirectErrorStream(true)
            .start()
            .also(::drainQuietly)
    } catch (e: Exception) {
        AppPaths.log("could not start probe core: ${e.message}")
        null
    }

    private fun clearStaleConfigs() {
        try {
            Files.newDirectoryStream(AppPaths.sessionDir, "latency-*.yaml").use { stream ->
                stream.forEach {
                    if (it.toAbsolutePath().toString() !in activeConfigs) runCatching { Files.deleteIfExists(it) }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun stop(process: Process) {
        try {
            process.destroy()
            if (!process.waitFor(REAP_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly()
                process.waitFor(REAP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            }
        } catch (_: Exception) {
        }
    }

    /** Time from request write to first response byte, or null on error/timeout. */
    private fun roundTrip(httpPort: Int, target: String): Int? = try {
        val host = URI(target).host
        Socket().use { socket ->
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(LOOPBACK, httpPort), CONNECT_TIMEOUT_MS)
            socket.soTimeout = READ_TIMEOUT_MS
            val request = buildString {
                append("GET ").append(target).append(" HTTP/1.1\r\n")
                append("Host: ").append(host).append("\r\n")
                append("User-Agent: hy2desk-latency\r\n")
                append("Connection: close\r\n\r\n")
            }
            val output = socket.getOutputStream()
            val started = System.nanoTime()
            output.write(request.toByteArray())
            output.flush()
            val firstByte = socket.getInputStream().read()
            val elapsed = (System.nanoTime() - started) / 1_000_000
            if (firstByte < 0) null else elapsed.toInt()
        }
    } catch (_: Exception) {
        null
    }

    private fun awaitListening(process: Process, port: Int): Boolean {
        val deadline = System.currentTimeMillis() + STARTUP_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            if (!process.isAlive) return false
            try {
                Socket().use { it.connect(InetSocketAddress(LOOPBACK, port), CONNECT_TIMEOUT_MS) }
                return true
            } catch (_: Exception) {
                try {
                    Thread.sleep(POLL_INTERVAL_MS)
                } catch (_: InterruptedException) {
                    return false
                }
            }
        }
        return false
    }

    private fun drainQuietly(process: Process) {
        Thread {
            try {
                process.inputStream.use { input ->
                    val buffer = ByteArray(4096)
                    while (input.read(buffer) >= 0) {
                        // Discarded: the throwaway probe's output is not logged.
                    }
                }
            } catch (_: Exception) {
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    companion object {
        private val activeConfigs: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
        private const val LOOPBACK = "127.0.0.1"
        private const val STARTUP_TIMEOUT_MS = 5_000L
        private const val READ_TIMEOUT_MS = 3_000
        private const val CONNECT_TIMEOUT_MS = 800
        private const val POLL_INTERVAL_MS = 50L
        private const val REAP_TIMEOUT_MS = 1_500L

        private val PROBE_TARGETS = listOf(
            "http://www.gstatic.com/generate_204",
            "http://cp.cloudflare.com/generate_204",
        )

        /** Unused helper kept for symmetry with Hy2droid's probe. */
        @Suppress("unused")
        private fun freePorts(): Pair<Int, Int>? = try {
            ServerSocket(0).use { first ->
                ServerSocket(0).use { second -> first.localPort to second.localPort }
            }
        } catch (_: Exception) {
            null
        }
    }
}
