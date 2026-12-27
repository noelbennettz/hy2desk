package us.leaf3stones.hy2desk.platform

import us.leaf3stones.hy2desk.AppPaths
import java.awt.Desktop
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.Path

/** Start-on-login registration for the packaged app. */
object Autostart {
    private const val WIN_RUN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run"
    private const val WIN_VALUE = "hy2desk"

    /** jpackage sets this to the native launcher; absent when run from Gradle. */
    private val appPath: String? = System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }

    val supported: Boolean get() = appPath != null

    private fun linuxFile(): Path {
        val base = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }
            ?: Path.of(System.getProperty("user.home")).resolve(".config").toString()
        return Path.of(base).resolve("autostart/hy2desk.desktop")
    }

    private fun macPlist(): Path =
        Path.of(System.getProperty("user.home")).resolve("Library/LaunchAgents/us.leaf3stones.hy2desk.plist")

    fun isEnabled(): Boolean = when (AppPaths.os) {
        "windows" -> SystemProxy.exec("reg", "query", WIN_RUN_KEY, "/v", WIN_VALUE).code == 0
        "macos" -> Files.exists(macPlist())
        else -> Files.exists(linuxFile())
    }

    fun set(enabled: Boolean): Boolean {
        val exe = appPath ?: return false
        return try {
            when (AppPaths.os) {
                "windows" -> {
                    val r = if (enabled) {
                        SystemProxy.exec(
                            "reg", "add", WIN_RUN_KEY, "/v", WIN_VALUE, "/t", "REG_SZ", "/d", "\"$exe\"", "/f",
                        )
                    } else {
                        SystemProxy.exec("reg", "delete", WIN_RUN_KEY, "/v", WIN_VALUE, "/f")
                    }
                    r.code == 0
                }
                "macos" -> {
                    val plist = macPlist()
                    if (!enabled) {
                        Files.deleteIfExists(plist)
                        true
                    } else {
                        Files.createDirectories(plist.parent)
                        Files.writeString(
                            plist,
                            """
                            <?xml version="1.0" encoding="UTF-8"?>
                            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" \
                              "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
                            <plist version="1.0">
                            <dict>
                                <key>Label</key><string>us.leaf3stones.hy2desk</string>
                                <key>ProgramArguments</key>
                                <array><string>${xmlEscape(exe)}</string></array>
                                <key>RunAtLoad</key><true/>
                            </dict>
                            </plist>
                            """.trimIndent() + "\n",
                        )
                        true
                    }
                }
                else -> {
                    val file = linuxFile()
                    if (!enabled) {
                        Files.deleteIfExists(file)
                        true
                    } else {
                        Files.createDirectories(file.parent)
                        Files.writeString(
                            file,
                            """
                            [Desktop Entry]
                            Type=Application
                            Name=Hy2desk
                            Comment=A simple Hysteria 2 client
                            Exec="${exe.replace("\"", "\\\"")}"
                            Terminal=false
                            X-GNOME-Autostart-enabled=true
                            """.trimIndent() + "\n",
                        )
                        true
                    }
                }
            }
        } catch (e: Exception) {
            AppPaths.log("autostart change failed: ${e.message}")
            false
        }
    }

    private fun xmlEscape(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}

/** Registers the hysteria2:// and hy2:// URL schemes for the packaged app. */
object DeepLink {
    private val appPath: String? = System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }
    private val schemes = listOf("hysteria2", "hy2")

    fun register() {
        val exe = appPath ?: return
        // Do not claim URL handlers from an unpackaged development build.
        if (exe.contains("/build/") || exe.contains("\\build\\") || exe.contains("/tmp/")) return
        try {
            when (AppPaths.os) {
                "windows" -> for (scheme in schemes) {
                    val base = "HKCU\\Software\\Classes\\$scheme"
                    SystemProxy.exec("reg", "add", base, "/ve", "/d", "URL:hy2desk protocol", "/f")
                    SystemProxy.exec("reg", "add", base, "/v", "URL Protocol", "/d", "", "/f")
                    SystemProxy.exec(
                        "reg", "add", "$base\\shell\\open\\command", "/ve",
                        "/d", "\"$exe\" \"%1\"", "/f",
                    )
                }
                "linux" -> {
                    val home = Path.of(System.getProperty("user.home"))
                    val dataHome = Path.of(
                        System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                            ?: home.resolve(".local/share").toString(),
                    )
                    val applications = dataHome.resolve("applications")
                    val desktop = applications.resolve("hy2desk.desktop")
                    Files.createDirectories(applications)
                    // Put the app icon where the desktop entry can reference it
                    // absolutely. GNOME Shell matches the window to this entry
                    // through StartupWMClass, which is AWT's WM_CLASS (the main
                    // class name) for Compose windows.
                    val iconPath = dataHome.resolve("icons/hy2desk.png")
                    Files.createDirectories(iconPath.parent)
                    DeepLink::class.java.getResourceAsStream("/icons/icon.png")?.use { input ->
                        Files.write(iconPath, input.readBytes())
                    }
                    Files.writeString(
                        desktop,
                        """
                        [Desktop Entry]
                        Type=Application
                        Name=Hy2desk
                        Comment=A simple Hysteria 2 client
                        Exec="${exe.replace("\"", "\\\"")}" %u
                        Icon=$iconPath
                        Terminal=false
                        Categories=Network;
                        MimeType=x-scheme-handler/hysteria2;x-scheme-handler/hy2;
                        StartupWMClass=us-leaf3stones-hy2desk-MainKt
                        StartupNotify=true
                        """.trimIndent() + "\n",
                    )
                    val xdg = SystemProxy.onPath("xdg-mime") ?: return
                    for (scheme in schemes) {
                        SystemProxy.exec(xdg, "default", "hy2desk.desktop", "x-scheme-handler/$scheme")
                    }
                    SystemProxy.onPath("update-desktop-database")?.let { upd ->
                        SystemProxy.exec(upd, applications.toString())
                    }
                }
                else -> {
                    // macOS: CFBundleURLTypes is declared in Info.plist by the app bundle.
                }
            }
        } catch (e: Exception) {
            AppPaths.log("deep link registration failed: ${e.message}")
        }
    }

    /**
     * macOS delivers a URL scheme click as an Apple Event; AWT's Desktop
     * API turns it into an OpenURIEvent (queued until a handler is installed).
     */
    fun installMacOpenUriHandler(onLink: (String) -> Unit) {
        if (AppPaths.os != "macos") return
        try {
            val desktop = Desktop.getDesktop()
            if (!desktop.isSupported(Desktop.Action.APP_OPEN_URI)) {
                AppPaths.log("macOS open-URI handler is not supported by this desktop")
                return
            }
            desktop.setOpenURIHandler { event ->
                val uri = event.uri?.toString().orEmpty()
                if (uri.isNotBlank()) onLink(uri)
            }
            AppPaths.log("macOS open-URI handler installed")
        } catch (e: Exception) {
            AppPaths.log("macOS open-URI handler failed: ${e.message}")
        }
    }
}

/** One process owns the app; a second launch hands its link to the first and exits. */
class SingleInstance(private val lockFile: Path = AppPaths.instanceLockFile) {
    private var raf: RandomAccessFile? = null
    private var lock: FileLock? = null

    fun tryAcquire(): Boolean {
        return try {
            Files.createDirectories(lockFile.parent)
            val file = RandomAccessFile(lockFile.toFile(), "rw")
            val acquired = file.channel.tryLock()
            if (acquired == null) {
                file.close()
                false
            } else {
                raf = file
                lock = acquired
                true
            }
        } catch (e: Exception) {
            AppPaths.log("instance lock failed: ${e.message}")
            true // Fail open: a single instance is a convenience, not a safety gate.
        }
    }

    fun release() {
        try {
            lock?.release()
        } catch (_: Exception) {
        }
        try {
            raf?.close()
        } catch (_: Exception) {
        }
        lock = null
        raf = null
    }

    companion object {
        fun sendLinkToPrimary(link: String) {
            if (link.isBlank()) return
            try {
                Files.writeString(
                    AppPaths.pendingLinkFile,
                    link + "\n",
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND,
                )
                AppPaths.restrictFile(AppPaths.pendingLinkFile)
            } catch (e: Exception) {
                AppPaths.log("could not hand link to primary instance: ${e.message}")
            }
        }

        fun takePendingLinks(): List<String> {
            return try {
                if (!Files.exists(AppPaths.pendingLinkFile)) return emptyList()
                val text = Files.readString(AppPaths.pendingLinkFile)
                Files.deleteIfExists(AppPaths.pendingLinkFile)
                text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            } catch (_: Exception) {
                emptyList()
            }
        }

        /** A second launch without a link just asks the first instance to show its window. */
        fun signalPrimaryShow() {
            try {
                Files.writeString(
                    AppPaths.pendingLinkFile,
                    SHOW_SENTINEL + "\n",
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND,
                )
                AppPaths.restrictFile(AppPaths.pendingLinkFile)
            } catch (e: Exception) {
                AppPaths.log("could not signal primary instance: ${e.message}")
            }
        }

        const val SHOW_SENTINEL = "__hy2desk_show__"
    }
}
