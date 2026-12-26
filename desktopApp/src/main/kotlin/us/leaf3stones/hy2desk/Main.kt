package us.leaf3stones.hy2desk

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import us.leaf3stones.hy2desk.core.TunnelState
import us.leaf3stones.hy2desk.i18n.Strings
import us.leaf3stones.hy2desk.i18n.Translator
import us.leaf3stones.hy2desk.platform.SingleInstance
import us.leaf3stones.hy2desk.ui.App
import java.awt.Dimension

fun main(args: Array<String>) {
    if (args.contains("--version")) {
        println("hy2desk ${AppInfo.VERSION}")
        return
    }
    if (args.contains("--self-test")) {
        kotlin.system.exitProcess(SelfTest.run())
    }
    // Make GNOME match the .desktop entry (StartupWMClass=hy2desk) and its icon.
    // AWT defaults WM_CLASS to the main class name, which matches nothing.
    if (AppPaths.os == "linux") {
        try {
            val toolkit = Class.forName("sun.awt.X11.XToolkit")
            val field = toolkit.getDeclaredField("awtAppClassName")
            field.isAccessible = true
            field.set(null, "hy2desk")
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

    val trayAvailable = isTraySupported
    AppPaths.log("starting hy2desk ${AppInfo.VERSION} os=${AppPaths.os} tray=$trayAvailable")

    application {
        val vm = remember { AppViewModel(initialLink = initialLink, traySupported = trayAvailable) }
        var windowVisible by remember { mutableStateOf(true) }
        val windowState = rememberWindowState(width = 430.dp, height = 680.dp)
        val trayState = rememberTrayState()
        val appIcon = painterResource("icons/app-icon.png")

        fun quit() {
            vm.shutdown()
            instance.release()
            exitApplication()
        }

        LaunchedEffect(Unit) {
            vm.notifications.collect { n ->
                try {
                    trayState.sendNotification(
                        Notification(
                            n.title,
                            n.message,
                            if (n.error) Notification.Type.Error else Notification.Type.Info,
                        ),
                    )
                } catch (_: Exception) {
                }
            }
        }
        LaunchedEffect(Unit) {
            vm.incomingLink.collect { link ->
                if (link != null) windowVisible = true
            }
        }
        LaunchedEffect(Unit) {
            vm.showWindowRequests.collect { windowVisible = true }
        }

        Window(
            onCloseRequest = {
                if (vm.settings.value.closeToTray && trayAvailable) {
                    windowVisible = false
                } else {
                    quit()
                }
            },
            visible = windowVisible,
            state = windowState,
            title = "hy2desk",
            icon = appIcon,
        ) {
            LaunchedEffect(Unit) {
                window.minimumSize = Dimension(380, 540)
            }
            App(vm)
        }

        if (trayAvailable) {
            val settings by vm.settings.collectAsState()
            val state by vm.tunnelState.collectAsState()
            val profiles by vm.profiles.collectAsState()
            val selectedId by vm.selectedId.collectAsState()
            val activeId by vm.activeProfileId.collectAsState()
            val s = remember(settings.language) { Translator(Strings.resolve(settings.language)) }
            val activeName = profiles.firstOrNull { it.id == (activeId ?: selectedId) }?.name.orEmpty()
            val trayIcon = when (state) {
                is TunnelState.Connected -> "icons/tray-on.png"
                is TunnelState.Connecting, is TunnelState.Disconnecting, is TunnelState.Error -> "icons/tray-busy.png"
                else -> "icons/tray-off.png"
            }
            Tray(
                icon = painterResource(trayIcon),
                state = trayState,
                tooltip = if (state is TunnelState.Connected) s.t("tray_connected", activeName) else s["app_name"],
                onAction = { windowVisible = true },
                menu = {
                    val released = state is TunnelState.Idle || state is TunnelState.Error
                    val statusLine = when (state) {
                        is TunnelState.Connected -> s.t("tray_connected", activeName)
                        is TunnelState.Connecting -> s["tray_connecting"]
                        is TunnelState.Error -> s["tray_error"]
                        else -> s["status_idle"]
                    }
                    Item(statusLine, onClick = { windowVisible = true }, enabled = false)
                    Separator()
                    if (released) {
                        Item(s["tray_connect"], onClick = { vm.connect() }, enabled = profiles.isNotEmpty())
                    } else {
                        Item(s["tray_disconnect"], onClick = { vm.disconnect() })
                    }
                    Menu(s["tray_switch_profile"], enabled = profiles.isNotEmpty()) {
                        // The AWT tray fallback (Linux) supports only plain items.
                        profiles.forEach { p ->
                            val mark = if (p.id == selectedId) "✓ " else "   "
                            Item(mark + p.name, onClick = { vm.selectProfile(p.id) })
                        }
                    }
                    Separator()
                    Item(s["tray_open"], onClick = { windowVisible = true })
                    Item(s["tray_settings"], onClick = {
                        windowVisible = true
                        vm.requestOpenSettings()
                    })
                    Separator()
                    Item(s["tray_quit"], onClick = { quit() })
                },
            )
        }
    }
}
