package us.leaf3stones.hy2desk

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Where hy2desk keeps its files, per platform, plus the bundled core lookup. */
object AppPaths {
    private val osName = System.getProperty("os.name").lowercase()
    val os: String = when {
        osName.contains("win") -> "windows"
        osName.contains("mac") || osName.contains("darwin") -> "macos"
        else -> "linux"
    }
    private val arch: String = System.getProperty("os.arch").lowercase()
    val isArm: Boolean = arch.contains("aarch64") || arch.contains("arm64")

    private val home: Path = Path.of(System.getProperty("user.home"))

    val configDir: Path = System.getProperty("hy2desk.configDir")?.takeIf { it.isNotBlank() }?.let { Path.of(it) }
        ?: System.getenv("HY2DESK_CONFIG_DIR")?.takeIf { it.isNotBlank() }?.let { Path.of(it) }
        ?: when (os) {
            "windows" -> Path.of(System.getenv("APPDATA") ?: home.resolve("AppData/Roaming").toString())
                .resolve("hy2desk")
            "macos" -> home.resolve("Library/Application Support/hy2desk")
            else -> Path.of(
                System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: home.resolve(".config").toString(),
            ).resolve("hy2desk")
        }

    val cacheDir: Path = System.getProperty("hy2desk.cacheDir")?.takeIf { it.isNotBlank() }?.let { Path.of(it) }
        ?: System.getenv("HY2DESK_CACHE_DIR")?.takeIf { it.isNotBlank() }?.let { Path.of(it) }
        ?: when (os) {
            "windows" -> Path.of(System.getenv("LOCALAPPDATA") ?: home.resolve("AppData/Local").toString())
                .resolve("hy2desk")
            "macos" -> home.resolve("Library/Caches/hy2desk")
            else -> Path.of(
                System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() } ?: home.resolve(".cache").toString(),
            ).resolve("hy2desk")
        }

    val logsDir: Path = configDir.resolve("logs")
    val exportsDir: Path = configDir.resolve("exports")
    val sessionDir: Path = cacheDir.resolve("session")
    val profilesFile: Path = configDir.resolve("profiles.json")
    val settingsFile: Path = configDir.resolve("settings.json")
    val proxyStateFile: Path = configDir.resolve("proxy-state.json")
    val pendingLinkFile: Path = configDir.resolve("pending-link.txt")
    val instanceLockFile: Path = configDir.resolve("instance.lock")
    val appLogFile: Path = logsDir.resolve("app.log")

    /** Core platform key, matching core/core.properties. */
    val corePlatform: String = when (os) {
        "windows" -> "windows-amd64"
        "macos" -> if (isArm) "darwin-arm64" else "darwin-amd64"
        else -> "linux-amd64"
    }

    val coreBinaryName: String = when (corePlatform) {
        "windows-amd64" -> "hysteria-windows-amd64.exe"
        "darwin-arm64" -> "hysteria-darwin-arm64"
        "darwin-amd64" -> "hysteria-darwin-amd64"
        else -> "hysteria-linux-amd64"
    }

    init {
        Files.createDirectories(configDir)
        Files.createDirectories(cacheDir)
        Files.createDirectories(logsDir)
        Files.createDirectories(sessionDir)
    }

    fun coreResourceAvailable(): Boolean =
        AppPaths::class.java.getResourceAsStream("/core/$coreBinaryName") != null

    /**
     * Extract the bundled core binary next to the app's cache and make it
     * executable. Returns the path even when the resource is missing; callers
     * check [coreResourceAvailable] first.
     */
    fun coreBinary(): Path {
        val dest = cacheDir.resolve("bin").resolve(coreBinaryName)
        val resource = "/core/$coreBinaryName"
        val bytes = AppPaths::class.java.getResourceAsStream(resource)?.use { it.readBytes() }
            ?: return dest
        Files.createDirectories(dest.parent)
        if (!Files.exists(dest) || Files.size(dest) != bytes.size.toLong()) {
            val tmp = dest.resolveSibling(dest.fileName.toString() + ".tmp")
            Files.write(tmp, bytes)
            try {
                Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING)
            }
        }
        dest.toFile().setExecutable(true, false)
        return dest
    }

    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    @Synchronized
    fun log(message: String) {
        try {
            Files.createDirectories(logsDir)
            if (Files.exists(appLogFile) && Files.size(appLogFile) > 2_000_000) {
                val old = logsDir.resolve("app.log.1")
                Files.deleteIfExists(old)
                Files.move(appLogFile, old, StandardCopyOption.REPLACE_EXISTING)
            }
            val line = "${LocalTime.now().format(timeFmt)} $message\n"
            Files.writeString(
                appLogFile,
                line,
                java.nio.file.StandardOpenOption.CREATE,
                java.nio.file.StandardOpenOption.APPEND,
            )
        } catch (_: Exception) {
            // Logging must never take the app down.
        }
    }
}
