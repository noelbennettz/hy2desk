package us.leaf3stones.hy2desk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import us.leaf3stones.hy2desk.data.Profile
import us.leaf3stones.hy2desk.data.ProfileStore
import us.leaf3stones.hy2desk.data.ProxySnapshot
import us.leaf3stones.hy2desk.data.ProxyStateStore
import us.leaf3stones.hy2desk.data.Settings
import us.leaf3stones.hy2desk.data.SettingsStore
import us.leaf3stones.hy2desk.data.WindowBounds
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions

class StoresTest {
    private val dir = Files.createTempDirectory("hy2desk-stores")

    @Test
    fun `defaults are the compact quiet mode`() {
        val settings = Settings()
        assertFalse(settings.showAddress)
        assertFalse(settings.liveTraffic)
        assertFalse(settings.autoTestLatency)
        assertTrue(settings.autoSystemProxy)
        assertFalse(settings.pacRouting)
        assertEquals("local", settings.pacList)
        assertTrue(settings.autoConnectOnLaunch)
        assertFalse(settings.autostart)
        assertTrue(settings.startHiddenOnLogin)
        assertTrue(settings.closeToTray)
        assertEquals("system", settings.theme)
        assertEquals("system", settings.language)
        assertNull(settings.window)
        val resolved = us.leaf3stones.hy2desk.i18n.Strings.resolve("system")
        assertTrue(resolved in us.leaf3stones.hy2desk.i18n.Strings.LANGUAGES)
    }

    @Test
    fun `profiles and settings survive a save and load roundtrip`() {
        val profiles = listOf(
            Profile(
                id = "id-1", name = "Home", server = "2001:db8::1", port = 8443, auth = "secret",
                sni = "example.com", obfsPassword = "obfs", insecure = true, brutal = true,
                txMbps = 20, rxMbps = 50, fastOpen = false,
            ),
            Profile(id = "id-2", name = "Work", server = "work.example", port = 443, auth = "pw"),
        )
        val profileStore = ProfileStore(dir.resolve("profiles.json"))
        profileStore.save(profiles)
        assertEquals(profiles, profileStore.load())

        val settings = Settings(
            showAddress = true, liveTraffic = true, autoTestLatency = true, theme = "light",
            language = "zh-TW", autoSystemProxy = false, pacRouting = true, pacList = "iran",
            autostart = true, startHiddenOnLogin = false, closeToTray = false,
            autoConnectOnLaunch = false, selectedProfileId = "id-2",
            window = WindowBounds(x = 120, y = 80, width = 460, height = 640, positionSaved = false),
        )
        val settingsStore = SettingsStore(dir.resolve("settings.json"))
        settingsStore.save(settings)
        assertEquals(settings, settingsStore.load())
    }

    @Test
    fun `missing or corrupt files load as defaults and proxy snapshots roundtrip`() {
        assertTrue(ProfileStore(dir.resolve("none.json")).load().isEmpty())
        Files.writeString(dir.resolve("bad.json"), "{not json")
        assertTrue(SettingsStore(dir.resolve("bad.json")).load() == Settings())

        val state = ProxyStateStore(dir.resolve("proxy-state.json"))
        assertNull(state.load())
        assertNull(ProxyStateStore(dir.resolve("bad.json")).load())
        val snapshot = ProxySnapshot(platform = "linux", data = mapOf("gnome:mode" to "'manual'"))
        state.save(snapshot)
        assertEquals(snapshot, state.load())
        state.clear()
        assertNull(state.load())
    }

    @Test
    fun `launch auto-connect uses the selected profile only on a normal launch`() {
        assertTrue(shouldAutoConnectOnLaunch(null, Settings(), "profile-1"))
        assertFalse(shouldAutoConnectOnLaunch(null, Settings(), null))
        assertFalse(shouldAutoConnectOnLaunch(null, Settings(autoConnectOnLaunch = false), "profile-1"))
        assertFalse(shouldAutoConnectOnLaunch("hysteria2://example", Settings(), "profile-1"))
    }

    @Test
    fun `start hidden needs the setting, a tray, a profile and no link to import`() {
        assertTrue(
            shouldStartHidden(
                startHiddenSetting = true, trayAvailable = true, hasProfiles = true, hasInitialLink = false,
            ),
        )
        assertFalse(
            shouldStartHidden(
                startHiddenSetting = false, trayAvailable = true, hasProfiles = true, hasInitialLink = false,
            ),
        )
        assertFalse(
            shouldStartHidden(
                startHiddenSetting = true, trayAvailable = false, hasProfiles = true, hasInitialLink = false,
            ),
        )
        assertFalse(
            shouldStartHidden(
                startHiddenSetting = true, trayAvailable = true, hasProfiles = false, hasInitialLink = false,
            ),
        )
        assertFalse(
            shouldStartHidden(
                startHiddenSetting = true, trayAvailable = true, hasProfiles = true, hasInitialLink = true,
            ),
        )
    }

    @Test
    fun `selected and active profiles cannot be deleted`() {
        fun block(id: String, selected: String?, active: String?, inUse: Boolean) =
            profileDeleteBlock(id, selectedId = selected, activeProfileId = active, isActiveSession = inUse)

        assertEquals(ProfileDeleteBlock.Active, block("a", "a", "a", true))
        assertEquals(ProfileDeleteBlock.Active, block("a", "b", "a", true))
        assertEquals(ProfileDeleteBlock.Selected, block("a", "a", null, false))
        assertEquals(ProfileDeleteBlock.Selected, block("a", "a", "b", true))
        assertEquals(ProfileDeleteBlock.None, block("b", "a", "a", true))
        assertEquals(ProfileDeleteBlock.None, block("a", "b", null, false))
    }

    @Test
    fun `background retry backoff starts at two seconds and caps at thirty`() {
        assertEquals(2_000L, backgroundRetryDelayMs(1))
        assertEquals(5_000L, backgroundRetryDelayMs(2))
        assertEquals(10_000L, backgroundRetryDelayMs(3))
        assertEquals(30_000L, backgroundRetryDelayMs(4))
        assertEquals(30_000L, backgroundRetryDelayMs(99))
    }

    @Test
    fun `wayland sessions are detected from the environment`() {
        assumeTrue(AppPaths.os == "linux")
        assertTrue(AppPaths.isWaylandSession { key -> if (key == "XDG_SESSION_TYPE") "wayland" else null })
        assertTrue(AppPaths.isWaylandSession { key -> if (key == "WAYLAND_DISPLAY") "wayland-0" else null })
        assertFalse(
            AppPaths.isWaylandSession { key ->
                when (key) {
                    "XDG_SESSION_TYPE" -> "x11"
                    "WAYLAND_DISPLAY" -> "wayland-0"
                    else -> null
                }
            },
        )
        assertFalse(AppPaths.isWaylandSession { null })
    }

    @Test
    fun `posix profile, settings and proxy snapshot files are private`() {
        assumeTrue(Files.getFileStore(dir).supportsFileAttributeView("posix"))
        val privateDir = Files.createTempDirectory("hy2desk-private")
        val profiles = privateDir.resolve("profiles.json")
        ProfileStore(profiles).save(listOf(Profile(id = "1", name = "Home", server = "host", auth = "secret")))
        val settings = privateDir.resolve("settings.json")
        SettingsStore(settings).save(Settings())
        val state = privateDir.resolve("proxy-state.json")
        ProxyStateStore(state).save(ProxySnapshot(platform = "linux", data = mapOf("gnome:mode" to "'manual'")))
        val ownerOnly = PosixFilePermissions.fromString("rw-------")
        for (file in listOf(profiles, settings, state)) {
            assertEquals("permissions of $file", ownerOnly, Files.getPosixFilePermissions(file))
        }
        assertEquals(PosixFilePermissions.fromString("rwx------"), Files.getPosixFilePermissions(privateDir))
        assertTrue(PosixFilePermission.OWNER_READ in Files.getPosixFilePermissions(profiles))
    }
}
