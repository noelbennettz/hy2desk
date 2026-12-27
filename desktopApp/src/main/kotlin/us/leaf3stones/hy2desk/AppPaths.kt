package us.leaf3stones.hy2desk

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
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
        restrictDir(configDir)
        Files.createDirectories(cacheDir)
        restrictDir(cacheDir)
        Files.createDirectories(logsDir)
        restrictDir(logsDir)
        Files.createDirectories(sessionDir)
        restrictDir(sessionDir)
        for (file in listOf(profilesFile, settingsFile, proxyStateFile, pendingLinkFile, appLogFile)) {
            restrictFile(file)
        }
    }

    /** Tighten a private directory to 0700 on POSIX; a no-op on other systems. */
    fun restrictDir(path: Path) {
        try {
            if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwx------"))
            }
        } catch (_: Exception) {
            // Windows has no POSIX mode; ACLs on the user profile are the boundary.
        }
    }

    /** Tighten a file that may carry credentials or logs to 0600 on POSIX. */
    fun restrictFile(path: Path) {
        try {
            if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"))
            }
        } catch (_: Exception) {
        }
    }

    private fun restrictExecutable(path: Path) {
        try {
            if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwx------"))
            }
        } catch (_: Exception) {
        }
    }

    val coreBinaryPath: Path get() = cacheDir.resolve("bin").resolve(coreBinaryName)

    /** Wayland compositors decide top-level window positions; only size is restorable there. */
    fun isWaylandSession(env: (String) -> String? = { System.getenv(it) }): Boolean {
        if (os != "linux") return false
        val type = env("XDG_SESSION_TYPE")?.trim()?.lowercase()
        if (type == "wayland") return true
        if (type == "x11") return false
        return !env("WAYLAND_DISPLAY").isNullOrBlank()
    }

    private fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun fileSha256(path: Path): ByteArray? = try {
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(path).use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest()
    } catch (_: Exception) {
        null
    }

    fun coreResourceAvailable(): Boolean =
        AppPaths::class.java.getResourceAsStream("/core/$coreBinaryName") != null

    /**
     * Extract the bundled core binary next to the app's cache and make it
     * executable. Re-extract when the cached copy does not match the bundled
     * bytes, so a replaced or corrupted file in the cache is never executed.
     * Returns the path even when the resource is missing; callers check
     * [coreResourceAvailable] first.
     */
    fun coreBinary(): Path {
        val dest = coreBinaryPath
        val resource = "/core/$coreBinaryName"
        val bytes = AppPaths::class.java.getResourceAsStream(resource)?.use { it.readBytes() }
            ?: return dest
        Files.createDirectories(dest.parent)
        restrictDir(dest.parent)
        val intact = Files.isRegularFile(dest, LinkOption.NOFOLLOW_LINKS) &&
            Files.size(dest) == bytes.size.toLong() &&
            fileSha256(dest)?.contentEquals(sha256(bytes)) == true
        if (!intact) {
            val tmp = dest.resolveSibling(dest.fileName.toString() + ".tmp")
            Files.write(tmp, bytes)
            restrictFile(tmp)
            try {
                Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING)
            }
        }
        dest.toFile().setExecutable(true, false)
        restrictExecutable(dest)
        return dest
    }

    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    @Synchronized
    fun log(message: String) {
        try {
            Files.createDirectories(logsDir)
            restrictDir(logsDir)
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
            restrictFile(appLogFile)
        } catch (_: Exception) {
            // Logging must never take the app down.
        }
    }
}
