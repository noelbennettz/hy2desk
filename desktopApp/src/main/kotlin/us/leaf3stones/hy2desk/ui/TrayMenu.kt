package us.leaf3stones.hy2desk.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import us.leaf3stones.hy2desk.core.TunnelState
import us.leaf3stones.hy2desk.data.Profile
import us.leaf3stones.hy2desk.i18n.Translator

private val BusyColor = Color(0xFFF3B562)

/**
 * The tray popup drawn with Compose, following the original mockup: a small
 * dark rounded card with a status header, a highlighted disconnect/connect row,
 * a profile submenu and the usual window actions. It replaces the AWT popup
 * menu, which looked like a light system menu that clashed with the app.
 */
@Composable
fun TrayMenuContent(
    state: TunnelState,
    activeName: String,
    profiles: List<Profile>,
    selectedId: String?,
    submenu: Boolean,
    onSubmenu: (Boolean) -> Unit,
    s: Translator,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onSelectProfile: (String) -> Unit,
    onOpen: () -> Unit,
    onSettings: () -> Unit,
    onQuit: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val dotColor = when (state) {
        is TunnelState.Connected -> colors.tertiary
        is TunnelState.Connecting, is TunnelState.Disconnecting -> BusyColor
        is TunnelState.Error -> colors.error
        else -> colors.onSurfaceVariant.copy(alpha = 0.55f)
    }
    val header = when (state) {
        is TunnelState.Connected -> s.t("tray_connected", activeName)
        is TunnelState.Connecting -> s["tray_connecting"]
        is TunnelState.Error -> s["tray_error"]
        else -> s["status_idle"]
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.8f)),
        shadowElevation = 10.dp,
    ) {
        Column(Modifier.fillMaxSize().padding(6.dp)) {
            if (submenu) {
                TrayItem(text = "‹  " + s["tray_switch_profile"], onClick = { onSubmenu(false) }, bold = true)
                TrayDivider()
                if (profiles.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp)) {
                        Text(s["empty_profiles"], fontSize = 12.sp, color = colors.onSurfaceVariant)
                    }
                } else {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        profiles.forEach { profile ->
                            TrayItem(
                                text = (if (profile.id == selectedId) "✓  " else "     ") + profile.name,
                                onClick = { onSelectProfile(profile.id) },
                            )
                        }
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        header,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                TrayDivider()
                val busy = state is TunnelState.Connected ||
                    state is TunnelState.Connecting || state is TunnelState.Disconnecting
                if (busy) {
                    TrayItem(text = s["tray_disconnect"], onClick = onDisconnect, highlighted = true)
                } else {
                    TrayItem(
                        text = s["tray_connect"],
                        onClick = onConnect,
                        enabled = profiles.isNotEmpty(),
                    )
                }
                TrayItem(
                    text = s["tray_switch_profile"],
                    trailing = "›",
                    onClick = { onSubmenu(true) },
                    enabled = profiles.isNotEmpty(),
                )
                TrayDivider()
                TrayItem(text = s["tray_open"], onClick = onOpen)
                TrayItem(text = s["tray_settings"], onClick = onSettings)
                TrayDivider()
                TrayItem(text = s["tray_quit"], onClick = onQuit, danger = true)
            }
        }
    }
}

@Composable
private fun TrayDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrayItem(
    text: String,
    onClick: () -> Unit,
    trailing: String? = null,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    danger: Boolean = false,
    bold: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background = when {
        highlighted -> colors.primaryContainer
        hovered && enabled -> colors.onSurface.copy(alpha = 0.08f)
        else -> Color.Transparent
    }
    val foreground = when {
        !enabled -> colors.onSurfaceVariant.copy(alpha = 0.45f)
        highlighted -> colors.onPrimaryContainer
        danger -> colors.error
        else -> colors.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .hoverable(interaction, enabled)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = foreground,
            fontWeight = if (bold || highlighted) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(trailing, fontSize = 14.sp, color = foreground)
        }
    }
}
