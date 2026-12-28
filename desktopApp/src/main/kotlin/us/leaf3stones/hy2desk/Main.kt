package us.leaf3stones.hy2desk

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import us.leaf3stones.hy2desk.core.TunnelState
import us.leaf3stones.hy2desk.data.HysteriaUri
import us.leaf3stones.hy2desk.data.WindowBounds
import us.leaf3stones.hy2desk.i18n.Strings
import us.leaf3stones.hy2desk.i18n.Translator
import us.leaf3stones.hy2desk.platform.DeepLink
import us.leaf3stones.hy2desk.platform.GtkTrayMenu
import us.leaf3stones.hy2desk.platform.Notifier
import us.leaf3stones.hy2desk.platform.SingleInstance
import us.leaf3stones.hy2desk.platform.TrayCommand
import us.leaf3stones.hy2desk.platform.TrayEntry
import us.leaf3stones.hy2desk.platform.TrayMenu
import us.leaf3stones.hy2desk.platform.TraySupport
import us.leaf3stones.hy2desk.ui.App
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.Image
import java.awt.Point
import java.awt.Rectangle
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent

private fun loadTrayImage(resource: String): Image? = try {
    AppPaths::class.java.getResourceAsStream("/icons/$resource")?.use { ImageIO.read(it) }
} catch (_: Exception) {
    null
}

private fun trayIconName(state: TunnelState): String = when (state) {
    is TunnelState.Connected -> "tray-on.png"
    is TunnelState.Connecting, is TunnelState.Disconnecting, is TunnelState.Error -> "tray-busy.png"
    else -> "tray-off.png"
}

private fun eventPoint(event: MouseEvent): Point {
    // XTrayIconPeer already translates tray events into root/screen coordinates;
    // MouseInfo can return a stale cached pointer position on X11.
    if (AppPaths.os == "linux") return Point(event.x, event.y)
    return try {
        event.locationOnScreen
    } catch (_: Exception) {
        Point(0, 0)
    }
}

/** Put a saved window back on a connected screen, or centre it on the primary screen. */
private fun clampWindowBounds(saved: WindowBounds): Rectangle {
    val screens = GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices
        .map { it.defaultConfiguration.bounds }
    val primary = screens.firstOrNull()
        ?: return Rectangle(saved.x, saved.y, saved.width.coerceAtLeast(380), saved.height.coerceAtLeast(540))
    val maxWidth = screens.maxOf { it.width }
    val maxHeight = screens.maxOf { it.height }
    val width = saved.width.coerceIn(380, maxWidth)
    val height = saved.height.coerceIn(540, maxHeight)
    val rect = Rectangle(saved.x, saved.y, width, height)
    val visible = screens.any { screen ->
        val overlap = screen.intersection(rect)
        overlap.width >= 120 && overlap.height >= 120
    }
    if (visible) return rect
    return Rectangle(
        primary.x + (primary.width - width) / 2,
        primary.y + (primary.height - height) / 2,
        width.coerceAtMost(primary.width),
        height.coerceAtMost(primary.height),
    )
}

@Suppress("DEPRECATION")
fun main(args: Array<String>) {
    if (args.contains("--version")) {
        println("Hy2desk ${AppInfo.VERSION}")
        return
    }
    if (args.contains("--self-test")) {
        kotlin.system.exitProcess(SelfTest.run())
    }
    // Keep AWT helper windows on a sane WM class on Linux.
    if (AppPaths.os == "linux") {
        try {
            val toolkit = Class.forName("sun.awt.X11.XToolkit")
            val field = toolkit.getDeclaredField("awtAppClassName")
            field.isAccessible = true
            field.set(null, "Hy2desk")
        } catch (e: Throwable) {
            AppPaths.log("could not set X11 WM class: ${e.message}")
        }
    }
    val initialLink = args.firstOrNull {
        it.startsWith("hysteria2://", ignoreCase = true) || it.startsWith("hy2://", ignoreCase = true)
    }
    val instance = SingleInstance()
    if (!instance.tryAcquire()) {
        if (initialLink != null) SingleInstance.sendLinkToPrimary(initialLink)
        else SingleInstance.signalPrimaryShow()
        return
    }

    val hiddenArg = args.contains("--hidden")
    val trayAvailable = TraySupport.isAvailable()
    val useGtkTrayMenu = AppPaths.os == "linux" && trayAvailable && GtkTrayMenu.isAvailable()
    AppPaths.log(
        "starting Hy2desk ${AppInfo.VERSION} os=${AppPaths.os} tray=$trayAvailable " +
            "menu=${if (useGtkTrayMenu) "gtk" else "awt"}",
    )

    application {
        val vm = remember { AppViewModel(initialLink = initialLink, traySupported = trayAvailable) }
        val startHidden = remember {
            shouldStartHidden(
                hiddenFlag = hiddenArg,
                startHiddenSetting = vm.settings.value.startHiddenOnLogin,
                trayAvailable = trayAvailable,
                hasProfiles = vm.profiles.value.isNotEmpty(),
                hasInitialLink = initialLink != null,
            ).also { hidden ->
                if (hidden) AppPaths.log("starting hidden in the tray")
                else if (hiddenArg) AppPaths.log("start hidden requested but not possible; showing window")
            }
        }
        var windowVisible by remember { mutableStateOf(!startHidden) }
        var appWindow by remember { mutableStateOf<java.awt.Window?>(null) }
        val savedWindow = remember { vm.settings.value.window }
        val onWayland = remember { AppPaths.isWaylandSession() }
        val initialBounds = remember { savedWindow?.let { clampWindowBounds(it) } }
        val windowState = rememberWindowState(
            position = if (initialBounds != null && !onWayland && savedWindow?.positionSaved == true) {
                WindowPosition(initialBounds.x.dp, initialBounds.y.dp)
            } else {
                WindowPosition.PlatformDefault
            },
            size = if (initialBounds != null) {
                DpSize(initialBounds.width.dp, initialBounds.height.dp)
            } else {
                DpSize(430.dp, 640.dp)
            },
        )
        val appIcon = painterResource("icons/app-icon.png")

        val settings by vm.settings.collectAsState()
        val state by vm.tunnelState.collectAsState()
        val profiles by vm.profiles.collectAsState()
        val activeId by vm.activeProfileId.collectAsState()
        val selectedId by vm.selectedId.collectAsState()
        val s = remember(settings.language) { Translator(Strings.resolve(settings.language)) }

        fun saveWindowBounds() {
            val window = appWindow ?: return
            if (window.width < 200 || window.height < 200) return
            val previous = vm.settings.value.window
            val bounds = if (AppPaths.isWaylandSession()) {
                // Wayland compositors choose top-level positions; keep only size.
                WindowBounds(
                    x = previous?.x ?: 0,
                    y = previous?.y ?: 0,
                    width = window.width,
                    height = window.height,
                    positionSaved = previous?.positionSaved ?: false,
                )
            } else {
                WindowBounds(window.x, window.y, window.width, window.height, positionSaved = true)
            }
            vm.saveWindowBounds(bounds)
        }

        fun showMain(openSettings: Boolean = false) {
            windowVisible = true
            if (openSettings) vm.requestOpenSettings()
            appWindow?.let { window ->
                window.isVisible = true
                window.toFront()
                window.requestFocus()
            }
        }

        fun toggleMain() {
            if (windowVisible) {
                saveWindowBounds()
                windowVisible = false
            } else {
                showMain()
            }
        }

        fun quit() {
            saveWindowBounds()
            Notifier.shutdown()
            vm.shutdown()
            instance.release()
            exitApplication()
        }

        var trayEntries by remember { mutableStateOf<List<TrayEntry>>(emptyList()) }

        fun handleTrayCommand(command: TrayCommand) {
            when (command) {
                TrayCommand.Connect -> vm.connect()
                TrayCommand.Disconnect -> vm.disconnect()
                TrayCommand.Open -> showMain()
                TrayCommand.Settings -> showMain(openSettings = true)
                TrayCommand.Quit -> quit()
            }
        }

        fun handleTrayProfile(id: String) {
            vm.chooseProfile(id)
        }

        val trayIcon: TrayIcon? = remember {
            if (!trayAvailable) {
                null
            } else {
                try {
                    TrayIcon(loadTrayImage("tray-off.png"), "Hy2desk", null).also { icon ->
                        icon.isImageAutoSize = true
                        // Fires on macOS menu clicks and on a clicked balloon message.
                        icon.addActionListener { showMain() }
                        icon.addMouseListener(object : MouseAdapter() {
                            private var lastMenuAt = 0L

                            private fun openGtkMenuOnce(e: MouseEvent) {
                                if (!useGtkTrayMenu) return
                                val now = System.currentTimeMillis()
                                if (now - lastMenuAt < 250) return
                                lastMenuAt = now
                                val entries = trayEntries
                                if (entries.isNotEmpty()) {
                                    val point = eventPoint(e)
                                    GtkTrayMenu.show(
                                        entries, point.x, point.y, ::handleTrayCommand, ::handleTrayProfile,
                                    )
                                }
                            }

                            override fun mousePressed(e: MouseEvent) {
                                if (useGtkTrayMenu && (e.isPopupTrigger || e.button == MouseEvent.BUTTON3)) {
                                    openGtkMenuOnce(e)
                                }
                            }

                            override fun mouseReleased(e: MouseEvent) {
                                if (useGtkTrayMenu && (e.isPopupTrigger || e.button == MouseEvent.BUTTON3)) {
                                    openGtkMenuOnce(e)
                                }
                            }

                            override fun mouseClicked(e: MouseEvent) {
                                if (useGtkTrayMenu && e.button == MouseEvent.BUTTON3) {
                                    openGtkMenuOnce(e)
                                    return
                                }
                                if (e.isPopupTrigger) return
                                if (e.button != MouseEvent.BUTTON1) return
                                // On macOS the menu bar icon opens the native menu on click.
                                if (AppPaths.os == "macos") return
                                // The first click of a double click toggles once; the
                                // ActionListener above brings the window forward then.
                                if (e.clickCount == 1) toggleMain()
                            }
                        })
                        SystemTray.getSystemTray().add(icon)
                    }
                } catch (e: Exception) {
                    AppPaths.log("system tray unavailable: ${e.message}")
                    null
                }
            }
        }

        DisposableEffect(trayIcon) {
            onDispose {
                trayIcon?.let { icon -> quiet { SystemTray.getSystemTray().remove(icon) } }
            }
        }

        LaunchedEffect(trayIcon, state, activeId, selectedId, profiles, settings.language) {
            if (trayIcon != null) {
                loadTrayImage(trayIconName(state))?.let { trayIcon.image = it }
                val activeName = profiles.firstOrNull { it.id == activeId }
                    ?.let { it.name.ifBlank { it.authority } }
                    .orEmpty()
                trayIcon.toolTip = if (state is TunnelState.Connected) {
                    s.t("tray_connected", activeName.ifBlank { "Hy2desk" })
                } else {
                    "Hy2desk"
                }
                val entries = TrayMenu.entries(state, activeName, activeId, selectedId, profiles, s)
                trayEntries = entries
                if (useGtkTrayMenu) {
                    trayIcon.popupMenu = null
                } else {
                    trayIcon.popupMenu = TrayMenu.buildPopupMenu(
                        entries = entries,
                        onCommand = ::handleTrayCommand,
                        onSelectProfile = ::handleTrayProfile,
                    )
                }
            }
        }

        LaunchedEffect(trayIcon) {
            vm.notifications.collect { n ->
                val label = Translator(Strings.resolve(vm.settings.value.language))["tray_open"]
                val shown = Notifier.showLinux(n.title, n.message, n.error, label) {
                    SwingUtilities.invokeLater { showMain() }
                }
                if (!shown) {
                    try {
                        trayIcon?.displayMessage(
                            n.title,
                            n.message,
                            if (n.error) TrayIcon.MessageType.ERROR else TrayIcon.MessageType.INFO,
                        )
                    } catch (_: Exception) {
                    }
                }
            }
        }

        LaunchedEffect(Unit) {
            DeepLink.installMacOpenUriHandler { link ->
                val extracted = HysteriaUri.extractLink(link)
                if (extracted != null) vm.acceptExternalLink(extracted)
                else AppPaths.log("ignored open-URI event without a hysteria2 link")
            }
        }
        LaunchedEffect(Unit) {
            vm.incomingLink.collect { link ->
                if (link != null) showMain()
            }
        }
        LaunchedEffect(Unit) {
            vm.showWindowRequests.collect { showMain() }
        }

        Window(
            onCloseRequest = {
                saveWindowBounds()
                if (vm.settings.value.closeToTray && trayAvailable) {
                    windowVisible = false
                } else {
                    quit()
                }
            },
            visible = windowVisible,
            state = windowState,
            title = "Hy2desk",
            icon = appIcon,
        ) {
            LaunchedEffect(Unit) {
                window.minimumSize = Dimension(380, 540)
            }
            SideEffect { appWindow = window }
            App(vm)
        }
    }
}
