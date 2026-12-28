package us.leaf3stones.hy2desk.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import us.leaf3stones.hy2desk.AppInfo
import us.leaf3stones.hy2desk.AppViewModel
import us.leaf3stones.hy2desk.data.Profile
import us.leaf3stones.hy2desk.i18n.LocalStrings
import us.leaf3stones.hy2desk.i18n.Strings
import us.leaf3stones.hy2desk.platform.Autostart
import us.leaf3stones.hy2desk.proxy.PacScript
import us.leaf3stones.hy2desk.quiet
import java.util.UUID

@Composable
fun ScreenHeader(title: String, onBack: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 10.dp, end = 14.dp, top = 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(
                    HyIcons.ArrowBack,
                    contentDescription = LocalStrings.current["back"],
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        } else {
            Spacer(Modifier.width(14.dp))
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text.uppercase(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.9.sp,
        modifier = Modifier.padding(start = 6.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(content = content)
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 14.sp,
                color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.5f),
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    fontSize = 11.5.sp,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun DropdownRow(
    title: String,
    valueText: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    subtitle: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().clickable { open = true }.padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 14.sp)
                if (!subtitle.isNullOrBlank()) Text(subtitle, fontSize = 11.5.sp, color = colors.onSurfaceVariant)
            }
            Text(valueText, fontSize = 12.5.sp, color = colors.onSurfaceVariant)
            Spacer(Modifier.width(2.dp))
            Icon(
                HyIcons.ChevronRight,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (value, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        open = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}

@Composable
private fun AddressRow(title: String, address: String, onCopy: () -> Unit) {
    val s = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp)
            Text(address, fontSize = 12.sp, color = colors.onSurfaceVariant, fontFamily = Hy2DeskFonts.mono)
        }
        TextButton(onClick = onCopy) {
            Icon(HyIcons.Copy, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(s["copy"], fontSize = 12.5.sp)
        }
    }
}

@Composable
private fun NavRow(title: String, subtitle: String?, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp)
            if (!subtitle.isNullOrBlank()) Text(subtitle, fontSize = 11.5.sp, color = colors.onSurfaceVariant)
        }
        Icon(
            HyIcons.ChevronRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ResetProxyRow(onReset: () -> Unit) {
    val s = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(s["reset_system_proxy"], fontSize = 14.sp)
            Text(
                s["reset_system_proxy_summary"],
                fontSize = 11.5.sp,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
        TextButton(onClick = onReset) { Text(s["retry"], fontSize = 12.5.sp) }
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        fontSize = 11.5.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onDiagnostics: () -> Unit,
    onAbout: () -> Unit,
) {
    val s = LocalStrings.current
    val settings by vm.settings.collectAsState()
    val ports by vm.ports.collectAsState()
    val proxyResetNeeded by vm.proxyResetNeeded.collectAsState()
    val colors = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(s["settings_title"], onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        ) {
            SectionHeader(s["section_display"])
            Group {
                SwitchRow(
                    s["settings_show_address"], s["settings_show_address_summary"],
                    settings.showAddress, vm::setShowAddress,
                )
                RowDivider()
                SwitchRow(
                    s["settings_show_traffic"], s["settings_show_traffic_summary"],
                    settings.liveTraffic, vm::setLiveTraffic,
                )
                RowDivider()
                SwitchRow(
                    s["settings_auto_test_latency"], s["settings_auto_test_latency_summary"],
                    settings.autoTestLatency, vm::setAutoTestLatency,
                )
                RowDivider()
                DropdownRow(
                    title = s["theme"],
                    valueText = when (settings.theme) {
                        "light" -> s["theme_light"]
                        "dark" -> s["theme_dark"]
                        else -> s["theme_system"]
                    },
                    options = listOf(
                        "system" to s["theme_system"],
                        "light" to s["theme_light"],
                        "dark" to s["theme_dark"],
                    ),
                    onSelect = vm::setTheme,
                )
                RowDivider()
                DropdownRow(
                    title = s["language"],
                    valueText = if (settings.language == "system") {
                        s["language_system"] + " (" + Strings.displayName(Strings.systemLanguage()) + ")"
                    } else {
                        Strings.displayName(settings.language)
                    },
                    options = listOf("system" to s["language_system"]) +
                        Strings.LANGUAGES.map { it to Strings.displayName(it) },
                    onSelect = vm::setLanguage,
                )
            }

            SectionHeader(s["section_system_proxy"])
            Group {
                SwitchRow(
                    s["settings_auto_proxy"], s["settings_auto_proxy_summary"],
                    settings.autoSystemProxy && vm.peerSupported, vm::setAutoSystemProxy,
                    enabled = vm.peerSupported,
                )
                RowDivider()
                SwitchRow(
                    s["pac_routing"], s["pac_routing_summary"],
                    settings.pacRouting && settings.autoSystemProxy && vm.peerSupported,
                    vm::setPacRouting,
                    enabled = vm.peerSupported && settings.autoSystemProxy,
                )
                if (settings.pacRouting) {
                    RowDivider()
                    DropdownRow(
                        title = s["pac_list"],
                        valueText = s["pac_list_${settings.pacList}"],
                        options = PacScript.LIST_IDS.map { it to s["pac_list_$it"] },
                        onSelect = vm::setPacList,
                    )
                }
                RowDivider()
                if (!vm.peerSupported) {
                    Note(s["proxy_auto_unavailable"])
                    RowDivider()
                }
                AddressRow(
                    s["http_proxy"],
                    "127.0.0.1:${ports.http}",
                    onCopy = { vm.copyText("127.0.0.1:${ports.http}") },
                )
                RowDivider()
                AddressRow(
                    s["socks5_proxy"],
                    "127.0.0.1:${ports.socks}",
                    onCopy = { vm.copyText("127.0.0.1:${ports.socks}") },
                )
                if (proxyResetNeeded) {
                    RowDivider()
                    ResetProxyRow(onReset = vm::resetSystemProxy)
                }
            }

            SectionHeader(s["section_general"])
            Group {
                SwitchRow(
                    s["auto_connect_on_launch"], s["auto_connect_on_launch_summary"],
                    settings.autoConnectOnLaunch, vm::setAutoConnectOnLaunch,
                )
                RowDivider()
                SwitchRow(
                    s["autostart"], null,
                    settings.autostart, vm::setAutostart,
                    enabled = Autostart.supported,
                )
                RowDivider()
                SwitchRow(
                    s["start_hidden_on_login"], s["start_hidden_on_login_summary"],
                    settings.startHiddenOnLogin, vm::setStartHiddenOnLogin,
                    enabled = Autostart.supported && vm.traySupported,
                )
                RowDivider()
                SwitchRow(
                    s["close_to_tray"],
                    if (!vm.traySupported) s["close_to_tray_unavailable"] else null,
                    settings.closeToTray && vm.traySupported,
                    vm::setCloseToTray,
                    enabled = vm.traySupported,
                )
                RowDivider()
                NavRow(s["diagnostics"], s["diagnostics_summary"], onDiagnostics)
                RowDivider()
                NavRow(s["about"], s["about_summary"], onAbout)
            }

            Text(
                s["settings_proxy_footnote"],
                fontSize = 11.5.sp,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 14.dp, bottom = 24.dp),
            )
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun EditField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    password: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 13.sp) },
        singleLine = true,
        visualTransformation = if (password) {
            PasswordVisualTransformation()
        } else {
            androidx.compose.ui.text.input.VisualTransformation.None
        },
        modifier = modifier.fillMaxWidth().padding(bottom = 10.dp),
        textStyle = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
fun EditScreen(vm: AppViewModel, profileId: String?, onDone: () -> Unit) {
    val s = LocalStrings.current
    val existing: Profile? = remember(profileId) { vm.profiles.value.firstOrNull { it.id == profileId } }
    var name by remember(profileId) { mutableStateOf(existing?.name ?: "") }
    var server by remember(profileId) { mutableStateOf(existing?.server ?: "") }
    var port by remember(profileId) { mutableStateOf((existing?.port ?: 443).toString()) }
    var auth by remember(profileId) { mutableStateOf(existing?.auth ?: "") }
    var sni by remember(profileId) { mutableStateOf(existing?.sni ?: "") }
    var obfs by remember(profileId) { mutableStateOf(existing?.obfsPassword ?: "") }
    var insecure by remember(profileId) { mutableStateOf(existing?.insecure ?: false) }
    var brutal by remember(profileId) { mutableStateOf(existing?.brutal ?: false) }
    var tx by remember(profileId) { mutableStateOf(existing?.txMbps?.takeIf { it > 0 }?.toString() ?: "") }
    var rx by remember(profileId) { mutableStateOf(existing?.rxMbps?.takeIf { it > 0 }?.toString() ?: "") }
    var fastOpen by remember(profileId) { mutableStateOf(existing?.fastOpen ?: true) }
    var errorKey by remember { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(if (existing == null) s["edit_title_add"] else s["edit_title_edit"], onDone)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(6.dp))
            EditField(s["field_name"], name, { name = it })
            EditField(s["field_server"], server, { server = it; errorKey = null })
            EditField(s["field_port"], port, { port = it.filter { ch -> ch.isDigit() }; errorKey = null })
            EditField(s["field_auth"], auth, { auth = it }, password = true)
            EditField(s["field_sni"], sni, { sni = it })
            EditField(s["field_obfs"], obfs, { obfs = it }, password = true)

            errorKey?.let { key ->
                Text(s[key], color = colors.error, fontSize = 12.5.sp, modifier = Modifier.padding(bottom = 8.dp))
            }

            Group {
                SwitchRow(s["field_insecure"], null, insecure, { insecure = it })
                RowDivider()
                SwitchRow(s["field_brutal"], null, brutal, { brutal = it })
                RowDivider()
                SwitchRow(s["field_fast_open"], s["field_fast_open_summary"], fastOpen, { fastOpen = it })
            }
            if (insecure) {
                Text(
                    s["field_insecure_warning"],
                    color = colors.error,
                    fontSize = 11.5.sp,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp),
                )
            }
            if (brutal) {
                Spacer(Modifier.height(10.dp))
                EditField(s["field_tx"], tx, { tx = it.filter { ch -> ch.isDigit() } })
                EditField(s["field_rx"], rx, { rx = it.filter { ch -> ch.isDigit() } })
                Text(
                    s["bandwidth_hint"],
                    fontSize = 11.5.sp,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = {
                    val portNum = port.toIntOrNull()
                    when {
                        server.isBlank() -> errorKey = "field_server_required"
                        portNum == null || portNum !in 1..65535 -> errorKey = "field_port_invalid"
                        else -> {
                            val host = Profile.normalizeServer(server)
                            vm.saveProfile(
                                Profile(
                                    id = existing?.id ?: UUID.randomUUID().toString(),
                                    name = name.trim().ifBlank { host },
                                    server = host,
                                    port = portNum,
                                    auth = auth,
                                    sni = sni.trim(),
                                    obfsPassword = obfs,
                                    insecure = insecure,
                                    brutal = brutal,
                                    txMbps = tx.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                                    rxMbps = rx.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                                    fastOpen = fastOpen,
                                ),
                            )
                            onDone()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(s["save"]) }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun DiagnosticsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s = LocalStrings.current
    val logs by vm.coreLog.collectAsState()
    val problem by vm.problem.collectAsState()
    val colors = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(s["diagnostics_title"], onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        ) {
            Text(
                s["diagnostics_explanation"],
                fontSize = 12.5.sp,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
            if (problem != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surface,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Text(
                        s[problemHintKey(problem!!)],
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                OutlinedButton(onClick = { vm.exportLogs() }) { Text(s["export_logs"]) }
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = colors.surface,
            ) {
                if (logs.isEmpty()) {
                    Text(
                        s["diagnostics_empty"],
                        fontSize = 12.5.sp,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    SelectionContainer {
                        Text(
                            logs.joinToString("\n"),
                            fontFamily = Hy2DeskFonts.mono,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit, onLicenses: () -> Unit) {
    val s = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(s["about_title"], onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        ) {
            Text(
                s.t("about_version", AppInfo.VERSION),
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )
            Spacer(Modifier.height(14.dp))
            Text(s["about_text"], fontSize = 14.sp, lineHeight = 22.sp, modifier = Modifier.padding(horizontal = 4.dp))
            Spacer(Modifier.height(8.dp))
            Text(
                s["about_storage_note"],
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(18.dp))
            Group {
                NavRow(s["about_source"], AppInfo.SOURCE_URL, onClick = {
                    quiet { uriHandler.openUri(AppInfo.SOURCE_URL) }
                })
                RowDivider()
                NavRow(s["about_releases"], AppInfo.RELEASES_URL, onClick = {
                    quiet { uriHandler.openUri(AppInfo.RELEASES_URL) }
                })
                RowDivider()
                NavRow(s["about_third_party"], null, onClick = onLicenses)
                RowDivider()
                Text(
                    s["about_license"],
                    fontSize = 13.sp,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val s = LocalStrings.current
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(s["licenses_title"], onBack)
        SelectionContainer {
            Text(
                s["licenses_text"],
                fontSize = 13.sp,
                lineHeight = 21.sp,
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 10.dp),
            )
        }
    }
}
