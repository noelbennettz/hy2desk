package us.leaf3stones.hy2desk

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import javax.imageio.ImageIO
import us.leaf3stones.hy2desk.core.TunnelState
import us.leaf3stones.hy2desk.i18n.Strings
import us.leaf3stones.hy2desk.i18n.Translator
import us.leaf3stones.hy2desk.platform.SingleInstance
import us.leaf3stones.hy2desk.ui.App
import us.leaf3stones.hy2desk.ui.Hy2DeskTheme
import us.leaf3stones.hy2desk.ui.TrayMenuContent
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.Image
import java.awt.MouseInfo
import java.awt.Point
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

private fun eventPoint(event: MouseEvent): Point = try {
    event.locationOnScreen
} catch (_: Exception) {
    MouseInfo.getPointerInfo()?.location ?: Point(0, 0)
}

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

    val trayAvailable = SystemTray.isSupported()
    AppPaths.log("starting Hy2desk ${AppInfo.VERSION} os=${AppPaths.os} tray=$trayAvailable")

    application {
        val vm = remember { AppViewModel(initialLink = initialLink, traySupported = trayAvailable) }
        var windowVisible by remember { mutableStateOf(true) }
        var appWindow by remember { mutableStateOf<java.awt.Window?>(null) }
        var trayMenuVisible by remember { mutableStateOf(false) }
        var trayMenuSubmenu by remember { mutableStateOf(false) }
        var trayMenuPos by remember { mutableStateOf(DpOffset(0.dp, 0.dp)) }
        val windowState = rememberWindowState(width = 430.dp, height = 680.dp)
        val appIcon = painterResource("icons/app-icon.png")

        val settings by vm.settings.collectAsState()
        val state by vm.tunnelState.collectAsState()
        val profiles by vm.profiles.collectAsState()
        val selectedId by vm.selectedId.collectAsState()
        val activeId by vm.activeProfileId.collectAsState()
        val s = remember(settings.language) { Translator(Strings.resolve(settings.language)) }

        fun showMain(openSettings: Boolean = false) {
            windowVisible = true
            if (openSettings) vm.requestOpenSettings()
            appWindow?.let { window ->
                window.isVisible = true
                window.toFront()
                window.requestFocus()
            }
        }

        fun openTrayMenu(point: Point) {
            val bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
            val menuWidth = 264
            val x = (point.x - menuWidth + 24).coerceIn(bounds.x + 6, bounds.x + bounds.width - menuWidth - 6)
            val y = (point.y + 14).coerceIn(bounds.y + 6, bounds.y + bounds.height - 420)
            trayMenuPos = DpOffset(x.dp, y.dp)
            trayMenuSubmenu = false
            trayMenuVisible = true
        }

        fun quit() {
            vm.shutdown()
            instance.release()
            exitApplication()
        }

        val trayIcon: TrayIcon? = remember {
            if (!trayAvailable) {
                null
            } else {
                try {
                    TrayIcon(loadTrayImage("tray-off.png"), "Hy2desk", null).also { icon ->
                        icon.isImageAutoSize = true
                        icon.addMouseListener(object : MouseAdapter() {
                            override fun mousePressed(e: MouseEvent) {
                                if (e.isPopupTrigger) openTrayMenu(eventPoint(e))
                            }

                            override fun mouseReleased(e: MouseEvent) {
                                if (e.isPopupTrigger) openTrayMenu(eventPoint(e))
                            }

                            override fun mouseClicked(e: MouseEvent) {
                                if (e.isPopupTrigger) return
                                if (e.button == MouseEvent.BUTTON1) {
                                    showMain()
                                } else if (e.button == MouseEvent.BUTTON3) {
                                    openTrayMenu(eventPoint(e))
                                }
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
                trayIcon?.let { icon -> runCatching { SystemTray.getSystemTray().remove(icon) } }
            }
        }

        LaunchedEffect(trayIcon, state, activeId, profiles, settings.language) {
            if (trayIcon != null) {
                loadTrayImage(trayIconName(state))?.let { trayIcon.image = it }
                val activeName = profiles.firstOrNull { it.id == activeId }?.name.orEmpty()
                trayIcon.toolTip = if (state is TunnelState.Connected) {
                    s.t("tray_connected", activeName)
                } else {
                    "Hy2desk"
                }
            }
        }

        LaunchedEffect(trayIcon) {
            vm.notifications.collect { n ->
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
                trayMenuVisible = false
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

        if (trayMenuVisible) {
            val menuHeight = if (trayMenuSubmenu) {
                (70 + profiles.size.coerceAtMost(8) * 37).coerceIn(130, 420).dp
            } else {
                272.dp
            }
            val trayMenuState = rememberWindowState(
                size = DpSize(264.dp, menuHeight),
                position = WindowPosition(trayMenuPos.x, trayMenuPos.y),
            )
            LaunchedEffect(menuHeight, trayMenuPos) {
                trayMenuState.size = DpSize(264.dp, menuHeight)
                trayMenuState.position = WindowPosition(trayMenuPos.x, trayMenuPos.y)
            }
            Window(
                onCloseRequest = { trayMenuVisible = false },
                visible = true,
                state = trayMenuState,
                undecorated = true,
                transparent = true,
                alwaysOnTop = true,
                resizable = false,
                focusable = true,
                title = "Hy2desk menu",
            ) {
                val shownAt = remember { System.currentTimeMillis() }
                LaunchedEffect(Unit) {
                    try {
                        window.background = java.awt.Color(0, 0, 0, 0)
                        window.toFront()
                        window.requestFocus()
                    } catch (_: Exception) {
                    }
                }
                DisposableEffect(window) {
                    val listener = object : java.awt.event.WindowAdapter() {
                        override fun windowLostFocus(e: java.awt.event.WindowEvent?) {
                            // Ignore the focus bounce while the popup is being mapped.
                            if (System.currentTimeMillis() - shownAt > 250) trayMenuVisible = false
                        }
                    }
                    window.addWindowFocusListener(listener)
                    onDispose { window.removeWindowFocusListener(listener) }
                }
                Hy2DeskTheme(settings.theme) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                        TrayMenuContent(
                            state = state,
                            activeName = profiles.firstOrNull { it.id == activeId }?.name.orEmpty(),
                            profiles = profiles,
                            selectedId = selectedId,
                            submenu = trayMenuSubmenu,
                            onSubmenu = { trayMenuSubmenu = it },
                            s = s,
                            onConnect = {
                                trayMenuVisible = false
                                vm.connect()
                            },
                            onDisconnect = {
                                trayMenuVisible = false
                                vm.disconnect()
                            },
                            onSelectProfile = { id ->
                                trayMenuVisible = false
                                vm.selectProfile(id)
                            },
                            onOpen = {
                                trayMenuVisible = false
                                showMain()
                            },
                            onSettings = {
                                trayMenuVisible = false
                                showMain(openSettings = true)
                            },
                            onQuit = {
                                trayMenuVisible = false
                                quit()
                            },
                        )
                    }
                }
            }
        }
    }
}
