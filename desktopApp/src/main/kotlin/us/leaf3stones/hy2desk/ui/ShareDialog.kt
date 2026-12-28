package us.leaf3stones.hy2desk.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.common.BitMatrix
import us.leaf3stones.hy2desk.data.HysteriaUri
import us.leaf3stones.hy2desk.data.Profile
import us.leaf3stones.hy2desk.i18n.LocalStrings

/**
 * Desktop counterpart of Hy2droid's share dialog: the profile's hysteria2 link
 * as a scannable QR plus selectable text and a copy button. The QR and link
 * carry the profile password.
 */
@Composable
fun ShareProfileDialog(
    profile: Profile,
    onCopyLink: () -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val link = remember(profile) { HysteriaUri.build(profile) }
    val matrix = remember(link) { runCatching { QrCode.matrix(link) }.getOrNull() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s["share_title"]) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (matrix != null) {
                    QrMatrixView(matrix)
                    Spacer(Modifier.height(14.dp))
                }
                SelectionContainer {
                    Text(
                        text = link,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        fontFamily = Hy2DeskFonts.mono,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 300.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onCopyLink()
                    onDismiss()
                },
            ) {
                Text(s["copy"], fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s["close"]) }
        },
    )
}

@Composable
private fun QrMatrixView(matrix: BitMatrix) {
    Canvas(
        Modifier
            .size(240.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White)
            .padding(8.dp),
    ) {
        drawRect(Color.White, size = size)
        val modules = matrix.width
        val cell = size.minDimension / modules
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix.get(x, y)) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(x * cell, y * cell),
                        size = Size(cell, cell),
                    )
                }
            }
        }
    }
}
