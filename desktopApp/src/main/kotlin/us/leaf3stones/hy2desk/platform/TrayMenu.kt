package us.leaf3stones.hy2desk.platform

import us.leaf3stones.hy2desk.core.TunnelState
import us.leaf3stones.hy2desk.data.Profile
import us.leaf3stones.hy2desk.i18n.Translator
import java.awt.CheckboxMenuItem
import java.awt.Menu
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.event.ItemEvent

/** Actions the tray menu can send back to the app. */
enum class TrayCommand { Connect, Disconnect, Open, Settings, Quit }

/** Platform-neutral tray menu tree, rendered by the platform tray backend. */
sealed interface TrayEntry {
    data class Header(val text: String) : TrayEntry
    data class Item(
        val label: String,
        val command: TrayCommand? = null,
        val enabled: Boolean = true,
    ) : TrayEntry
    data class ProfileItem(val id: String, val label: String, val checked: Boolean) : TrayEntry
    data class Submenu(val label: String, val items: List<TrayEntry>, val enabled: Boolean = true) : TrayEntry
    data object Separator : TrayEntry
}

/**
 * Builds the tray menu tree shared by Windows, macOS and Linux.
 *
 * Windows and macOS render it with AWT's native PopupMenu (Win32 / NSMenu);
 * Linux renders it with [GtkTrayMenu] (GTK3) and falls back to the same AWT
 * PopupMenu when GTK cannot be loaded. Windows/Linux open it on right click;
 * on macOS the menu bar icon opens it on click, as macOS users expect.
 */
object TrayMenu {
    fun entries(
        state: TunnelState,
        activeName: String,
        activeId: String?,
        selectedId: String?,
        profiles: List<Profile>,
        s: Translator,
    ): List<TrayEntry> {
        val connected = state is TunnelState.Connected
        val busy = connected || state is TunnelState.Connecting || state is TunnelState.Disconnecting
        val header = when (state) {
            is TunnelState.Connected -> s.t("tray_connected", activeName.ifBlank { s["app_name"] })
            is TunnelState.Connecting -> s["tray_connecting"]
            is TunnelState.Error -> s["tray_error"]
            else -> s["status_idle"]
        }
        val markedId = if (connected) activeId ?: selectedId else selectedId
        return buildList {
            add(TrayEntry.Header("● $header"))
            add(TrayEntry.Separator)
            if (busy) {
                add(
                    TrayEntry.Item(
                        label = s["tray_disconnect"],
                        command = TrayCommand.Disconnect,
                        enabled = state !is TunnelState.Disconnecting,
                    ),
                )
            } else {
                add(
                    TrayEntry.Item(
                        label = s["tray_connect"],
                        command = TrayCommand.Connect,
                        enabled = profiles.isNotEmpty(),
                    ),
                )
            }
            add(
                TrayEntry.Submenu(
                    label = s["tray_switch_profile"],
                    items = if (profiles.isEmpty()) {
                        listOf(TrayEntry.Item(s["empty_profiles"], enabled = false))
                    } else {
                        profiles.map { profile ->
                            TrayEntry.ProfileItem(
                                id = profile.id,
                                label = profile.name.ifBlank { profile.authority },
                                checked = profile.id == markedId,
                            )
                        }
                    },
                ),
            )
            add(TrayEntry.Separator)
            add(TrayEntry.Item(s["tray_open"], command = TrayCommand.Open))
            add(TrayEntry.Item(s["tray_settings"], command = TrayCommand.Settings))
            add(TrayEntry.Separator)
            add(TrayEntry.Item(s["tray_quit"], command = TrayCommand.Quit))
        }
    }

    fun buildPopupMenu(
        entries: List<TrayEntry>,
        onCommand: (TrayCommand) -> Unit,
        onSelectProfile: (String) -> Unit,
    ): PopupMenu = PopupMenu().also { popup ->
        addEntries(popup, entries, onCommand, onSelectProfile)
    }

    private fun addEntries(
        menu: Menu,
        entries: List<TrayEntry>,
        onCommand: (TrayCommand) -> Unit,
        onSelectProfile: (String) -> Unit,
    ) {
        for (entry in entries) {
            when (entry) {
                is TrayEntry.Header -> {
                    menu.add(MenuItem(entry.text).apply { isEnabled = false })
                }
                is TrayEntry.Item -> {
                    menu.add(
                        MenuItem(entry.label).apply {
                            isEnabled = entry.enabled && entry.command != null
                            entry.command?.let { command ->
                                addActionListener { onCommand(command) }
                            }
                        },
                    )
                }
                is TrayEntry.ProfileItem -> {
                    menu.add(
                        CheckboxMenuItem(entry.label, entry.checked).apply {
                            addItemListener { event ->
                                if (event.stateChange == ItemEvent.SELECTED ||
                                    event.stateChange == ItemEvent.DESELECTED
                                ) {
                                    onSelectProfile(entry.id)
                                }
                            }
                        },
                    )
                }
                is TrayEntry.Submenu -> {
                    val submenu = Menu(entry.label).apply { isEnabled = entry.enabled }
                    addEntries(submenu, entry.items, onCommand, onSelectProfile)
                    menu.add(submenu)
                }
                TrayEntry.Separator -> menu.addSeparator()
            }
        }
    }
}
