package us.leaf3stones.hy2desk.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import java.awt.GraphicsEnvironment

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

/**
 * The design draft's font stack: Noto Sans TC → Noto Sans CJK TC → PingFang TC
 * → Microsoft JhengHei → Segoe UI → Noto Sans → DejaVu Sans; monospace matches
 * the same idea. Pick the first family installed on this OS.
 */
object Hy2DeskFonts {
    private val available: Set<String> by lazy {
        try {
            GraphicsEnvironment.getLocalGraphicsEnvironment()
                .availableFontFamilyNames
                .toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    private val uiStack = listOf(
        "Noto Sans TC",
        "Noto Sans CJK TC",
        "PingFang TC",
        "Microsoft JhengHei",
        "Segoe UI",
        "Noto Sans",
        "DejaVu Sans",
    )
    private val monoStack = listOf(
        "Noto Sans Mono",
        "SF Mono",
        "Menlo",
        "Consolas",
        "DejaVu Sans Mono",
    )

    @OptIn(ExperimentalTextApi::class)
    private fun pick(stack: List<String>, fallback: FontFamily): FontFamily {
        val name = stack.firstOrNull { it in available } ?: return fallback
        return try {
            FontFamily(name)
        } catch (_: Exception) {
            fallback
        }
    }

    val ui: FontFamily by lazy { pick(uiStack, FontFamily.SansSerif) }
    val mono: FontFamily by lazy { pick(monoStack, FontFamily.Monospace) }
}

private val AppTypography: Typography by lazy {
    val base = Typography()
    val family = Hy2DeskFonts.ui
    Typography(
        displayLarge = base.displayLarge.copy(fontFamily = family),
        displayMedium = base.displayMedium.copy(fontFamily = family),
        displaySmall = base.displaySmall.copy(fontFamily = family),
        headlineLarge = base.headlineLarge.copy(fontFamily = family),
        headlineMedium = base.headlineMedium.copy(fontFamily = family),
        headlineSmall = base.headlineSmall.copy(fontFamily = family),
        titleLarge = base.titleLarge.copy(fontFamily = family),
        titleMedium = base.titleMedium.copy(fontFamily = family),
        titleSmall = base.titleSmall.copy(fontFamily = family),
        bodyLarge = base.bodyLarge.copy(fontFamily = family),
        bodyMedium = base.bodyMedium.copy(fontFamily = family),
        bodySmall = base.bodySmall.copy(fontFamily = family),
        labelLarge = base.labelLarge.copy(fontFamily = family),
        labelMedium = base.labelMedium.copy(fontFamily = family),
        labelSmall = base.labelSmall.copy(fontFamily = family),
    )
}

@Composable
fun Hy2DeskTheme(themeSetting: String, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeSetting) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = AppTypography,
        content = content,
    )
}
