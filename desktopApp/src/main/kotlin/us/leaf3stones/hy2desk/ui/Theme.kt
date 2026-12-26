package us.leaf3stones.hy2desk.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA9C7FB),
    onPrimary = Color(0xFF0E1A26),
    primaryContainer = Color(0xFF4D6F8E),
    onPrimaryContainer = Color(0xFFEAF2FB),
    secondary = Color(0xFFA9C7FB),
    onSecondary = Color(0xFF0E1A26),
    secondaryContainer = Color(0xFF263845),
    onSecondaryContainer = Color(0xFFDDE6EF),
    tertiary = Color(0xFF7DDFB0),
    onTertiary = Color(0xFF0B2418),
    background = Color(0xFF0D1216),
    onBackground = Color(0xFFDDE6EF),
    surface = Color(0xFF1A232C),
    onSurface = Color(0xFFDDE6EF),
    surfaceVariant = Color(0xFF263845),
    onSurfaceVariant = Color(0xFF9BAEBD),
    outline = Color(0xFF56697A),
    outlineVariant = Color(0xFF2A3946),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF3A0B0B),
    errorContainer = Color(0xFF5B2222),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceContainer = Color(0xFF151E26),
    surfaceContainerHigh = Color(0xFF1E2933),
    surfaceContainerHighest = Color(0xFF263340),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF33587F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF4D6F8E),
    onPrimaryContainer = Color(0xFFF2F7FD),
    secondary = Color(0xFF3A5A78),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD5E2F1),
    onSecondaryContainer = Color(0xFF1B2A38),
    tertiary = Color(0xFF1E6B4C),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF6F8FA),
    onBackground = Color(0xFF17212B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF17212B),
    surfaceVariant = Color(0xFFE2E9EF),
    onSurfaceVariant = Color(0xFF5A6A79),
    outline = Color(0xFF8A99A8),
    outlineVariant = Color(0xFFD3DCE4),
    error = Color(0xFFA33A34),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surfaceContainer = Color(0xFFEFF3F6),
    surfaceContainerHigh = Color(0xFFE7EDF2),
    surfaceContainerHighest = Color(0xFFDEE6ED),
)

@Composable
fun Hy2DeskTheme(themeSetting: String, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeSetting) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}
