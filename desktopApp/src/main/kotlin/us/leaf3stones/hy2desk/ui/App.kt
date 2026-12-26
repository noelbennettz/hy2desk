package us.leaf3stones.hy2desk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import us.leaf3stones.hy2desk.AppViewModel
import us.leaf3stones.hy2desk.data.HysteriaUri
import us.leaf3stones.hy2desk.i18n.LocalStrings
import us.leaf3stones.hy2desk.i18n.Strings
import us.leaf3stones.hy2desk.i18n.Translator

private sealed interface Screen {
    data object Home : Screen
    data object Settings : Screen
    data class Edit(val profileId: String?) : Screen
    data object Diagnostics : Screen
    data object About : Screen
    data object Licenses : Screen
}

@Composable
fun App(vm: AppViewModel) {
    val settings by vm.settings.collectAsState()
    val language = Strings.resolve(settings.language)
    val strings = remember(language) { Translator(language) }
    val direction = if (language == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr

    Hy2DeskTheme(settings.theme) {
        CompositionLocalProvider(
            LocalStrings provides strings,
            LocalLayoutDirection provides direction,
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
        ) {
            var screen by remember { mutableStateOf<Screen>(Screen.Home) }
            var addOpen by remember { mutableStateOf(false) }
            var addPrefill by remember { mutableStateOf("") }
            val snackbar = remember { SnackbarHostState() }

            val message by vm.message.collectAsState()
            LaunchedEffect(message) {
                val text = message
                if (text != null) {
                    snackbar.showSnackbar(text, duration = SnackbarDuration.Short)
                    vm.clearMessage()
                }
            }

            val incoming by vm.incomingLink.collectAsState()
            LaunchedEffect(incoming) {
                val link = incoming
                if (link != null) {
                    addPrefill = HysteriaUri.extractLink(link) ?: link
                    addOpen = true
                    screen = Screen.Home
                    vm.consumeIncomingLink()
                }
            }

            val settingsRequests by vm.openSettingsRequests.collectAsState()
            LaunchedEffect(settingsRequests) {
                if (settingsRequests > 0) screen = Screen.Settings
            }

            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                when (val current = screen) {
                    Screen.Home -> HomeScreen(
                        vm = vm,
                        onSettings = { screen = Screen.Settings },
                        onAddProfile = {
                            addPrefill = ""
                            addOpen = true
                        },
                        onEditProfile = { id -> screen = Screen.Edit(id) },
                    )
                    Screen.Settings -> SettingsScreen(
                        vm = vm,
                        onBack = { screen = Screen.Home },
                        onDiagnostics = { screen = Screen.Diagnostics },
                        onAbout = { screen = Screen.About },
                    )
                    is Screen.Edit -> EditScreen(vm, current.profileId, onDone = { screen = Screen.Home })
                    Screen.Diagnostics -> DiagnosticsScreen(vm, onBack = { screen = Screen.Settings })
                    Screen.About -> AboutScreen(
                        vm = vm,
                        onBack = { screen = Screen.Settings },
                        onLicenses = { screen = Screen.Licenses },
                    )
                    Screen.Licenses -> LicensesScreen(onBack = { screen = Screen.About })
                }

                if (addOpen) {
                    AddProfileDialog(
                        prefill = addPrefill,
                        onDismiss = { addOpen = false },
                        onImport = { text -> vm.importLink(text) },
                        onManual = {
                            addOpen = false
                            screen = Screen.Edit(null)
                        },
                    )
                }

                SnackbarHost(
                    hostState = snackbar,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
    }
}
