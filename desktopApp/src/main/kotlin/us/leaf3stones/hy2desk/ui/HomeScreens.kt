package us.leaf3stones.hy2desk.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import us.leaf3stones.hy2desk.AppViewModel
import us.leaf3stones.hy2desk.core.TunnelState
import us.leaf3stones.hy2desk.data.CoreProblem
import us.leaf3stones.hy2desk.data.Profile
import us.leaf3stones.hy2desk.data.ProfileOrdering
import us.leaf3stones.hy2desk.i18n.LocalStrings
import java.util.Locale

private val WarningColor = Color(0xFFF3B562)

fun formatRate(bytesPerSecond: Long): String = when {
    bytesPerSecond >= 1_000_000 -> String.format(Locale.ROOT, "%.1f MB/s", bytesPerSecond / 1_000_000.0)
    bytesPerSecond >= 1_000 -> String.format(Locale.ROOT, "%.1f KB/s", bytesPerSecond / 1_000.0)
    else -> "$bytesPerSecond B/s"
}

fun problemHintKey(problem: CoreProblem): String = when (problem) {
    CoreProblem.HostNotFound -> "core_hint_host"
    CoreProblem.Tls -> "core_hint_tls"
    CoreProblem.Auth -> "core_hint_auth"
    CoreProblem.Timeout -> "core_hint_timeout"
    CoreProblem.Refused -> "core_hint_refused"
    CoreProblem.Obfs -> "core_hint_obfs"
}

@Composable
fun HomeScreen(
    vm: AppViewModel,
    onSettings: () -> Unit,
    onAddProfile: () -> Unit,
    onEditProfile: (String) -> Unit,
) {
    val s = LocalStrings.current
    val profiles by vm.profiles.collectAsState()
    val settings by vm.settings.collectAsState()
    val selectedId by vm.selectedId.collectAsState()
    val state by vm.tunnelState.collectAsState()
    val activeId by vm.activeProfileId.collectAsState()
    val problem by vm.problem.collectAsState()
    val latency by vm.latency.collectAsState()
    val latencyTesting by vm.latencyTesting.collectAsState()
    val stats by vm.stats.collectAsState()
    val proxyApplied by vm.proxyApplied.collectAsState()
    val proxyNotice by vm.systemProxyNotice.collectAsState()

    val ordered = remember(profiles, latency, settings.autoTestLatency) {
        if (settings.autoTestLatency) ProfileOrdering.byLatency(profiles, latency) else profiles
    }
    val activeProfile = profiles.firstOrNull { it.id == activeId }
    val selectedProfile = profiles.firstOrNull { it.id == selectedId }
    val activeName = activeProfile?.let { it.name.ifBlank { it.authority } }.orEmpty()
    val activeLatency = activeProfile?.let { latency[it.id] }
    val activeLatencyKnown = activeProfile != null && latency.containsKey(activeProfile.id)
    val showProxyState = settings.showAddress || settings.liveTraffic || activeLatencyKnown
    val colors = MaterialTheme.colorScheme
    var shareProfile by remember { mutableStateOf<Profile?>(null) }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onSettings) {
                Icon(HyIcons.Settings, contentDescription = s["settings_title"], tint = colors.onSurfaceVariant)
            }
        }

        // ---- status card -------------------------------------------------
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
        ) {
            Column(Modifier.padding(horizontal = 22.dp, vertical = 20.dp)) {
                val dotColor = when (state) {
                    is TunnelState.Connected -> colors.primary
                    is TunnelState.Connecting, is TunnelState.Disconnecting -> WarningColor
                    is TunnelState.Error -> colors.error
                    else -> colors.onSurfaceVariant.copy(alpha = 0.6f)
                }
                val statusText = when (state) {
                    is TunnelState.Connected -> s["status_connected"]
                    is TunnelState.Connecting -> s["status_connecting"]
                    is TunnelState.Disconnecting -> s["status_disconnecting"]
                    is TunnelState.Error -> s["status_error"]
                    else -> s["status_idle"]
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(11.dp).clip(CircleShape).background(dotColor))
                    Spacer(Modifier.width(10.dp))
                    Text(statusText, fontSize = 26.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.2).sp)
                }
                Spacer(Modifier.height(8.dp))

                when (val st = state) {
                    is TunnelState.Connected -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                activeName,
                                color = colors.onSurfaceVariant,
                                fontSize = 14.sp,
                            )
                            if (showProxyState) {
                                Spacer(Modifier.width(8.dp))
                                ProxyPill(
                                    text = if (proxyApplied) s["system_proxy_set"] else s["system_proxy_not_set"],
                                    good = proxyApplied,
                                )
                            }
                        }
                        if (activeProfile != null &&
                            (settings.showAddress || settings.liveTraffic || activeLatencyKnown)
                        ) {
                            Spacer(Modifier.height(12.dp))
                            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                            Spacer(Modifier.height(10.dp))
                            if (settings.showAddress) {
                                Text(
                                    activeProfile.authority,
                                    color = colors.onSurfaceVariant,
                                    fontSize = 12.5.sp,
                                    fontFamily = Hy2DeskFonts.mono,
                                )
                            }
                            if (settings.showAddress && (settings.liveTraffic || activeLatencyKnown)) {
                                Spacer(Modifier.height(10.dp))
                            }
                            if (settings.liveTraffic || activeLatencyKnown) {
                                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                    if (activeLatencyKnown) {
                                        val ms = activeLatency
                                        Metric(
                                            s["latency_label"],
                                            if (ms != null) "$ms ms" else s["latency_failed"],
                                        )
                                    }
                                    if (settings.liveTraffic) {
                                        Metric(
                                            s["live_traffic"],
                                            "↑ ${formatRate(stats.txRate)} · ↓ ${formatRate(stats.rxRate)}",
                                        )
                                    }
                                }
                            }
                        }
                    }
                    is TunnelState.Connecting, is TunnelState.Disconnecting -> {
                        Text(
                            selectedProfile?.let { it.name.ifBlank { it.authority } }.orEmpty(),
                            color = colors.onSurfaceVariant,
                            fontSize = 14.sp,
                        )
                    }
                    is TunnelState.Error -> {
                        Text(st.message, color = colors.onSurfaceVariant, fontSize = 14.sp)
                    }
                    else -> {
                        Text(s["home_hint_idle"], color = colors.onSurfaceVariant, fontSize = 14.sp)
                    }
                }
            }
        }

        // ---- non-blocking hints ------------------------------------------
        if (state is TunnelState.Connected && activeProfile?.insecure == true) {
            HintRow(text = s["field_insecure_warning"], color = WarningColor)
        }
        if (state is TunnelState.Connected && problem != null) {
            HintRow(text = s[problemHintKey(problem!!)], color = WarningColor)
        }
        if (proxyNotice != null) {
            HintRow(text = proxyNotice!!, color = WarningColor)
        }

        // ---- profiles ----------------------------------------------------
        Text(
            s["profiles_title"],
            modifier = Modifier.padding(start = 4.dp, top = 22.dp, bottom = 10.dp),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        if (ordered.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    s["empty_profiles"],
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                items(ordered, key = { it.id }) { profile ->
                    ProfileRow(
                        profile = profile,
                        selected = profile.id == selectedId,
                        inUse = vm.isProfileInUse(profile.id),
                        showAddress = settings.showAddress,
                        latencyMs = latency[profile.id],
                        latencyKnown = latency.containsKey(profile.id),
                        latencyTesting = profile.id in latencyTesting,
                        onSelect = { vm.chooseProfile(profile.id) },
                        onTestLatency = { vm.testLatency(profile.id) },
                        onEdit = { onEditProfile(profile.id) },
                        onShare = { shareProfile = profile },
                        onDelete = { vm.deleteProfile(profile.id) },
                    )
                }
            }
        }

        // ---- bottom actions ----------------------------------------------
        val connected = state is TunnelState.Connected ||
            state is TunnelState.Connecting || state is TunnelState.Disconnecting
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 18.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = { vm.toggleConnection() },
                enabled = profiles.isNotEmpty(),
                shape = RoundedCornerShape(20.dp),
                color = if (connected) colors.primaryContainer else colors.surfaceVariant,
                contentColor = if (connected) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        HyIcons.Power,
                        contentDescription = if (connected) s["action_disconnect"] else s["action_connect"],
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Surface(
                onClick = onAddProfile,
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceVariant,
                contentColor = colors.onSurface,
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(HyIcons.Plus, contentDescription = s["action_add_profile"], modifier = Modifier.size(28.dp))
                }
            }
        }
    }

    shareProfile?.let { profile ->
        ShareProfileDialog(
            profile = profile,
            onCopyLink = { vm.shareProfile(profile) },
            onDismiss = { shareProfile = null },
        )
    }
}

@Composable
private fun ProxyPill(text: String, good: Boolean) {
    val colors = MaterialTheme.colorScheme
    val fg = if (good) colors.tertiary else WarningColor
    Surface(
        shape = RoundedCornerShape(50),
        color = fg.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.28f)),
    ) {
        Text(text, color = fg, fontSize = 11.5.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp))
    }
}

@Composable
private fun Metric(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = colors.onSurfaceVariant, fontSize = 12.5.sp)
        Spacer(Modifier.width(5.dp))
        Text(value, color = colors.onSurface, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun HintRow(text: String, color: Color) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(HyIcons.Warning, contentDescription = null, tint = color, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(9.dp))
            Text(text, color = colors.onSurface, fontSize = 12.5.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileRow(
    profile: Profile,
    selected: Boolean,
    inUse: Boolean,
    showAddress: Boolean,
    latencyMs: Int?,
    latencyKnown: Boolean,
    latencyTesting: Boolean,
    onSelect: () -> Unit,
    onTestLatency: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val s = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var inUseDialog by remember { mutableStateOf(false) }
    var selectedDialog by remember { mutableStateOf(false) }

    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) colors.secondaryContainer else colors.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 20.dp, end = 8.dp, top = 13.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        profile.name.ifBlank { profile.authority },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (inUse) {
                        Spacer(Modifier.width(8.dp))
                        Text(s["profile_in_use"], color = colors.primary, fontSize = 12.sp)
                    }
                }
                if (showAddress) {
                    Text(
                        profile.authority,
                        color = colors.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        fontFamily = Hy2DeskFonts.mono,
                    )
                }
            }
            when {
                latencyTesting -> Text(s["latency_testing"], color = colors.onSurfaceVariant, fontSize = 12.sp)
                latencyKnown -> {
                    val ms = latencyMs
                    Text(
                        if (ms != null) s.t("latency_ms", ms) else s["latency_failed"],
                        color = if (ms != null) colors.primary else colors.error,
                        fontSize = 12.sp,
                    )
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        HyIcons.MoreVert,
                        contentDescription = s["action_more"],
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(s["action_test_latency"]) },
                        onClick = {
                            menuOpen = false
                            onTestLatency()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(s["edit"]) },
                        onClick = {
                            menuOpen = false
                            onEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(s["share"]) },
                        onClick = {
                            menuOpen = false
                            onShare()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(s["delete"], color = colors.error) },
                        onClick = {
                            menuOpen = false
                            when {
                                inUse -> inUseDialog = true
                                selected -> selectedDialog = true
                                else -> confirmDelete = true
                            }
                        },
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(s["delete_profile_title"]) },
            text = { Text(s.t("delete_profile_message", profile.name)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text(s["delete"], color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(s["cancel"]) } },
        )
    }
    if (inUseDialog) {
        AlertDialog(
            onDismissRequest = { inUseDialog = false },
            title = { Text(s["delete_profile_in_use_title"]) },
            text = { Text(s.t("delete_profile_in_use_message", profile.name)) },
            confirmButton = { TextButton(onClick = { inUseDialog = false }) { Text(s["ok"]) } },
        )
    }
    if (selectedDialog) {
        AlertDialog(
            onDismissRequest = { selectedDialog = false },
            title = { Text(s["delete_profile_selected_title"]) },
            text = { Text(s.t("delete_profile_selected_message", profile.name)) },
            confirmButton = { TextButton(onClick = { selectedDialog = false }) { Text(s["ok"]) } },
        )
    }
}

/** The "Add a server" dialog: paste a link, read the clipboard, or type fields. */
@Suppress("DEPRECATION")
@Composable
fun AddProfileDialog(
    prefill: String,
    onDismiss: () -> Unit,
    onImport: (String) -> Boolean,
    onManual: () -> Unit,
) {
    val s = LocalStrings.current
    val clipboard = LocalClipboardManager.current
    var text by remember(prefill) { mutableStateOf(prefill) }
    var errorKey by remember { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme
    val fieldTextStyle = TextStyle(
        fontFamily = Hy2DeskFonts.mono,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    LaunchedEffect(Unit) {
        if (text.isBlank()) {
            val fromClip = clipboard.getText()?.text
            us.leaf3stones.hy2desk.data.HysteriaUri.extractLink(fromClip)?.let { text = it }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.width(420.dp),
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerHigh,
            shadowElevation = 12.dp,
        ) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 22.dp)) {
                Text(s["add_title"], fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(
                    s["add_from_link_summary"],
                    color = colors.onSurfaceVariant,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        errorKey = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            s["link_hint"],
                            style = fieldTextStyle.copy(color = colors.onSurfaceVariant.copy(alpha = 0.65f)),
                        )
                    },
                    isError = errorKey != null,
                    singleLine = false,
                    minLines = 2,
                    textStyle = fieldTextStyle,
                )
                errorKey?.let { key ->
                    Spacer(Modifier.height(6.dp))
                    Text(s[key], color = colors.error, fontSize = 12.5.sp)
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        val fromClip = clipboard.getText()?.text
                        val link = us.leaf3stones.hy2desk.data.HysteriaUri.extractLink(fromClip)
                        if (link != null) {
                            text = link
                            errorKey = null
                        } else {
                            errorKey = "clipboard_no_link"
                        }
                    }) { Text(s["paste_clipboard"], fontSize = 13.sp) }
                    TextButton(onClick = onManual) { Text(s["manual_input"], fontSize = 13.sp) }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) { Text(s["cancel"]) }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        if (onImport(text)) onDismiss() else errorKey = "import_invalid"
                    }) { Text(s["import"]) }
                }
            }
        }
    }
}
