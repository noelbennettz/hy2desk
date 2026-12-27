package us.leaf3stones.hy2desk.platform

import us.leaf3stones.hy2desk.AppPaths
import java.awt.SystemTray
import java.nio.file.Files
import java.nio.file.Path

/**
 * Whether a tray icon will actually be visible on this desktop.
 *
 * On GNOME `SystemTray.isSupported()` can be true through XEmbed even when no
 * shell extension shows the icon, which would make "close window to tray" hide
 * the app with no way back. GNOME therefore also needs an enabled
 * AppIndicator/status-notifier extension; other Linux desktops trust AWT.
 */
object TraySupport {
    fun isAvailable(): Boolean {
        if (!SystemTray.isSupported()) return false
        if (AppPaths.os != "linux") return true
        val desktop = (System.getenv("XDG_CURRENT_DESKTOP").orEmpty() + " " +
            System.getenv("DESKTOP_SESSION").orEmpty()).lowercase()
        val gnome = desktop.contains("gnome") || desktop.contains("unity")
        if (!gnome) return true
        return gnomeHasTrayExtension()
    }

    internal fun extensionNamesProvideTray(names: String): Boolean =
        names.lineSequence()
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .any { name ->
                name.contains("appindicator") || name.contains("tray") || name.contains("statusnotifier")
            }

    private fun gnomeHasTrayExtension(): Boolean {
        val gnomeExtensions = SystemProxy.onPath("gnome-extensions")
        if (gnomeExtensions != null) {
            val result = SystemProxy.exec(gnomeExtensions, "list", "--enabled", timeoutSeconds = 5)
            if (result.code == 0) return extensionNamesProvideTray(result.output)
        }
        val gsettings = SystemProxy.onPath("gsettings") ?: return true
        val enabled = SystemProxy.exec(
            gsettings, "get", "org.gnome.shell", "enabled-extensions", timeoutSeconds = 5,
        )
        if (enabled.code != 0) return true
        if (extensionNamesProvideTray(enabled.output)) return true
        val disabled = SystemProxy.exec(
            gsettings, "get", "org.gnome.shell", "disabled-extensions", timeoutSeconds = 5,
        )
        val disabledNames = if (disabled.code == 0) disabled.output.lowercase() else ""
        // Ubuntu keeps AppIndicator as a system extension that is enabled by
        // default even when it is not in the user's enabled-extensions list.
        val extensionDirs = listOf(
            Path.of("/usr/share/gnome-shell/extensions"),
            Path.of(System.getProperty("user.home"), ".local/share/gnome-shell/extensions"),
        )
        for (dir in extensionDirs) {
            try {
                Files.list(dir).use { stream ->
                    val found = stream.anyMatch { path ->
                        val name = path.fileName.toString().lowercase()
                        extensionNamesProvideTray(name) && !disabledNames.contains(name)
                    }
                    if (found) return true
                }
            } catch (_: Exception) {
            }
        }
        return false
    }
}
