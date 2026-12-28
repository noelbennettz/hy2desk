package us.leaf3stones.hy2desk.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import us.leaf3stones.hy2desk.AppPaths
import us.leaf3stones.hy2desk.data.Profile
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Last main-window geometry in screen pixels. */
@Serializable
data class WindowBounds(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    /**
     * False when the compositor chooses the position (Wayland); x/y are then
     * ignored on restore and only width/height are applied.
     */
    val positionSaved: Boolean = true,
)

/** App preferences. Everything noisy is off by default, matching Hy2droid. */
@Serializable
data class Settings(
    val showAddress: Boolean = false,
    val liveTraffic: Boolean = false,
    val autoTestLatency: Boolean = false,
    /** system | light | dark */
    val theme: String = "system",
    /** system | en | zh-TW | zh-CN | fr | es | ar | ru */
    val language: String = "system",
    val autoSystemProxy: Boolean = true,
    /** Use the system PAC auto-config for split routing instead of a manual proxy. */
    val pacRouting: Boolean = false,
    /** Direct-list ID for PAC routing: local | china | iran | russia. */
    val pacList: String = "local",
    val autostart: Boolean = false,
    /** Launches (manual or login item) stay in the tray instead of showing the window. */
    val startHiddenOnLogin: Boolean = true,
    val closeToTray: Boolean = true,
    /** Connect to the last selected profile when the app starts (normal launch only). */
    val autoConnectOnLaunch: Boolean = true,
    val selectedProfileId: String? = null,
    val window: WindowBounds? = null,
)

/** Snapshot of the system proxy settings before hy2desk changed them. */
@Serializable
data class ProxySnapshot(
    val platform: String,
    val managed: Boolean = true,
    val data: Map<String, String> = emptyMap(),
    val createdAt: Long = System.currentTimeMillis(),
)

object AppJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }
}

private fun writeAtomically(path: Path, text: String) {
    Files.createDirectories(path.parent)
    AppPaths.restrictDir(path.parent)
    val tmp = path.resolveSibling(path.fileName.toString() + ".tmp")
    Files.writeString(tmp, text)
    AppPaths.restrictFile(tmp)
    try {
        Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } catch (_: Exception) {
        Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING)
    }
}

class ProfileStore(private val path: Path = AppPaths.profilesFile) {
    fun load(): List<Profile> = try {
        if (!Files.exists(path)) emptyList()
        else AppJson.json.decodeFromString<List<Profile>>(Files.readString(path))
    } catch (e: Exception) {
        AppPaths.log("profiles load failed: ${e.message}")
        emptyList()
    }

    fun save(profiles: List<Profile>) {
        writeAtomically(path, AppJson.json.encodeToString(profiles))
    }
}

class SettingsStore(private val path: Path = AppPaths.settingsFile) {
    fun load(): Settings = try {
        if (!Files.exists(path)) Settings()
        else AppJson.json.decodeFromString<Settings>(Files.readString(path))
    } catch (e: Exception) {
        AppPaths.log("settings load failed: ${e.message}")
        Settings()
    }

    fun save(settings: Settings) {
        writeAtomically(path, AppJson.json.encodeToString(settings))
    }
}

class ProxyStateStore(private val path: Path = AppPaths.proxyStateFile) {
    fun load(): ProxySnapshot? = try {
        if (!Files.exists(path)) null
        else AppJson.json.decodeFromString<ProxySnapshot>(Files.readString(path))
    } catch (e: Exception) {
        AppPaths.log("proxy-state load failed: ${e.message}")
        null
    }

    fun save(snapshot: ProxySnapshot) {
        writeAtomically(path, AppJson.json.encodeToString(snapshot))
    }

    fun clear() {
        try {
            Files.deleteIfExists(path)
        } catch (e: Exception) {
            AppPaths.log("proxy-state clear failed: ${e.message}")
        }
    }
}
