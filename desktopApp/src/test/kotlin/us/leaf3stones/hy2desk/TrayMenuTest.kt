package us.leaf3stones.hy2desk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import us.leaf3stones.hy2desk.core.TunnelState
import us.leaf3stones.hy2desk.data.Profile
import us.leaf3stones.hy2desk.i18n.Translator
import us.leaf3stones.hy2desk.platform.TrayCommand
import us.leaf3stones.hy2desk.platform.TrayEntry
import us.leaf3stones.hy2desk.platform.TrayMenu

/** The tray menu tree is the same on every platform; only its native renderer differs. */
class TrayMenuTest {
    private val s = Translator("en")
    private val home = Profile(id = "home", name = "Home", server = "home.example", port = 443, auth = "pw")
    private val work = Profile(id = "work", name = "Work", server = "work.example", port = 443, auth = "pw")

    private fun entries(
        state: TunnelState,
        activeId: String? = null,
        selectedId: String? = null,
        profiles: List<Profile> = listOf(home, work),
    ) = TrayMenu.entries(state, "Home", activeId, selectedId, profiles, s)

    @Test
    fun `connected menu offers disconnect and marks the profile in use`() {
        val entries = entries(TunnelState.Connected, activeId = "work", selectedId = "home")
        assertEquals(TrayEntry.Header("● Connected · Home"), entries.first())
        val commands = entries.filterIsInstance<TrayEntry.Item>().mapNotNull { it.command }
        assertTrue(TrayCommand.Disconnect in commands)
        assertFalse(TrayCommand.Connect in commands)
        assertTrue(TrayCommand.Open in commands)
        assertTrue(TrayCommand.Settings in commands)
        assertTrue(TrayCommand.Quit in commands)
        val submenu = entries.filterIsInstance<TrayEntry.Submenu>().single()
        val profileItems = submenu.items.filterIsInstance<TrayEntry.ProfileItem>()
        assertEquals(listOf("Home", "Work"), profileItems.map { it.label })
        assertEquals(listOf(false, true), profileItems.map { it.checked })
    }

    @Test
    fun `idle menu offers connect and marks the selected profile`() {
        val entries = entries(TunnelState.Idle, selectedId = "work")
        assertEquals(TrayEntry.Header("● Not connected"), entries.first())
        val connect = entries.filterIsInstance<TrayEntry.Item>().single { it.command == TrayCommand.Connect }
        assertTrue(connect.enabled)
        val submenu = entries.filterIsInstance<TrayEntry.Submenu>().single()
        val profileItems = submenu.items.filterIsInstance<TrayEntry.ProfileItem>()
        assertEquals(listOf(false, true), profileItems.map { it.checked })
    }

    @Test
    fun `empty profile list disables connect and explains the empty submenu`() {
        val entries = entries(TunnelState.Error("failed"), profiles = emptyList())
        assertEquals(TrayEntry.Header("● Connection error"), entries.first())
        val connect = entries.filterIsInstance<TrayEntry.Item>().single { it.command == TrayCommand.Connect }
        assertFalse(connect.enabled)
        val submenu = entries.filterIsInstance<TrayEntry.Submenu>().single()
        val empty = submenu.items.single()
        assertFalse(empty is TrayEntry.Item && empty.enabled)
    }

    @Test
    fun `disconnecting disables the disconnect row until teardown finishes`() {
        val connecting = entries(TunnelState.Connecting)
        val connectingDisconnect = connecting.filterIsInstance<TrayEntry.Item>()
            .single { it.command == TrayCommand.Disconnect }
        assertTrue(connectingDisconnect.enabled)
        val disconnecting = entries(TunnelState.Disconnecting)
        val disconnectingDisconnect = disconnecting.filterIsInstance<TrayEntry.Item>()
            .single { it.command == TrayCommand.Disconnect }
        assertFalse(disconnectingDisconnect.enabled)
    }
}
