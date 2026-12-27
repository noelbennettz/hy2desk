package us.leaf3stones.hy2desk.platform

import us.leaf3stones.hy2desk.AppPaths
import us.leaf3stones.hy2desk.quiet
import java.util.concurrent.ConcurrentHashMap

/**
 * Desktop notifications. Linux uses libnotify's notify-send when present (the
 * tray extension may not expose AWT balloon messages). Newer notify-send builds
 * support `--wait --action=default=...`, which lets a click on the notification
 * open the main window; older builds fall back to a plain notification. Windows
 * and macOS go through TrayIcon.displayMessage in Main.
 */
object Notifier {
    private val active = ConcurrentHashMap.newKeySet<Process>()

    @Volatile
    private var hookInstalled = false

    private val hasActions: Boolean by lazy {
        val binary = SystemProxy.onPath("notify-send") ?: return@lazy false
        val help = SystemProxy.exec(binary, "--help", timeoutSeconds = 3)
        help.output.contains("--action") && help.output.contains("--wait")
    }

    private fun ensureHook() {
        if (hookInstalled) return
        synchronized(this) {
            if (!hookInstalled) {
                Runtime.getRuntime().addShutdownHook(Thread({ shutdown() }, "hy2desk-notify-cleanup"))
                hookInstalled = true
            }
        }
    }

    fun shutdown() {
        active.forEach { process -> quiet { process.destroy() } }
        active.clear()
    }

    fun showLinux(
        title: String,
        message: String,
        error: Boolean,
        actionLabel: String,
        onOpen: () -> Unit,
    ): Boolean {
        if (AppPaths.os != "linux") return false
        val binary = SystemProxy.onPath("notify-send") ?: return false
        return if (hasActions) {
            showClickable(binary, title, message, error, actionLabel, onOpen)
        } else {
            showPlain(binary, title, message, error)
        }
    }

    private fun showClickable(
        binary: String,
        title: String,
        message: String,
        error: Boolean,
        actionLabel: String,
        onOpen: () -> Unit,
    ): Boolean {
        ensureHook()
        return try {
            val process = ProcessBuilder(
                binary,
                "-a", "hy2desk",
                "-u", if (error) "critical" else "normal",
                "-A", "default=" + actionLabel.ifBlank { "Open" },
                "--wait",
                title,
                message,
            )
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            active += process
            Thread({
                try {
                    val chosen = process.inputStream.bufferedReader().use { it.readLine() }?.trim()
                    if (chosen == "default") onOpen()
                    process.waitFor()
                } catch (_: Exception) {
                } finally {
                    active -= process
                }
            }, "hy2desk-notify").apply {
                isDaemon = true
                start()
            }
            true
        } catch (e: Exception) {
            AppPaths.log("notify-send failed: ${e.message}")
            false
        }
    }

    private fun showPlain(binary: String, title: String, message: String, error: Boolean): Boolean = try {
        ProcessBuilder(
            binary,
            "-a", "hy2desk",
            "-u", if (error) "critical" else "normal",
            title,
            message,
        )
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        true
    } catch (e: Exception) {
        AppPaths.log("notify-send failed: ${e.message}")
        false
    }
}
