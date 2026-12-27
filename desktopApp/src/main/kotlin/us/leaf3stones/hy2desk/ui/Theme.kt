package us.leaf3stones.hy2desk.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import us.leaf3stones.hy2desk.AppPaths
import java.awt.Font
import java.awt.GraphicsEnvironment
import java.util.concurrent.ConcurrentHashMap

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
 * → Microsoft JhengHei → Segoe UI → Noto Sans → DejaVu Sans.
 *
 * At runtime we verify that the chosen family can actually draw the current
 * language (Arabic, Simplified/Traditional Chinese, Cyrillic, accents), then
 * fall through locale-specific families (Noto Sans Arabic, Microsoft YaHei,
 * WenQuanYi, …) and finally any installed family whose font reports coverage.
 * That keeps the look of the draft without leaving tofu boxes on machines with
 * a different set of fonts.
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

    private val coverageCache = ConcurrentHashMap<String, Boolean>()
    private val uiCache = ConcurrentHashMap<String, FontFamily>()

    private val designStack = listOf(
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
        "Liberation Mono",
        "Courier New",
    )

    private fun sampleFor(language: String): String = when (language) {
        "zh-TW" -> "連線設定檔離開關於"
        "zh-CN" -> "连接设置关闭关于"
        "ar" -> "الاتصال إعدادات"
        "ru" -> "Подключение настройки"
        "fr" -> "Connexion réglages"
        "es" -> "Conexión ajustes"
        else -> "Connected settings"
    }

    private fun uiCandidates(language: String): List<String> = when (language) {
        "zh-TW" -> listOf("Noto Sans TC", "Noto Sans CJK TC", "PingFang TC", "Microsoft JhengHei") +
            listOf("WenQuanYi Zen Hei", "WenQuanYi Micro Hei", "AR PL UMing TW", "Droid Sans Fallback") +
            designStack
        "zh-CN" -> listOf("Noto Sans CJK SC", "Microsoft YaHei", "PingFang SC", "WenQuanYi Micro Hei", "SimSun") +
            designStack
        "ar" -> listOf("Noto Sans Arabic", "Noto Naskh Arabic", "Segoe UI", "Tahoma", "Arial Unicode MS") +
            designStack
        else -> designStack + listOf("Liberation Sans", "Arial")
    }

    private fun covers(family: String, sample: String): Boolean =
        coverageCache.computeIfAbsent("$family\u0000$sample") {
            try {
                Font(family, Font.PLAIN, 14).canDisplayUpTo(sample) == -1
            } catch (_: Exception) {
                false
            }
        }

    /** Pure selection half (testable without AWT): first installed family with glyph coverage. */
    internal fun resolveUiFamily(
        language: String,
        installed: Set<String> = available,
        covers: (String, String) -> Boolean = ::covers,
    ): String? {
        val sample = sampleFor(language)
        uiCandidates(language)
            .firstOrNull { it in installed && covers(it, sample) }
            ?.let { return it }
        return installed.sorted().firstOrNull { covers(it, sample) }
    }

    @OptIn(ExperimentalTextApi::class)
    private fun familyFor(name: String?, fallback: FontFamily): FontFamily {
        if (name == null) return fallback
        return try {
            FontFamily(name)
        } catch (_: Exception) {
            fallback
        }
    }

    fun ui(language: String): FontFamily = uiCache.computeIfAbsent(language) { lang ->
        val name = resolveUiFamily(lang)
        AppPaths.log("ui font family: ${name ?: "system default"} (language=$lang)")
        familyFor(name, FontFamily.SansSerif)
    }

    val mono: FontFamily by lazy {
        val name = monoStack.firstOrNull { it in available }
        AppPaths.log("mono font family: ${name ?: "system default"}")
        familyFor(name, FontFamily.Monospace)
    }
}

private fun typographyWith(fontFamily: FontFamily): Typography {
    val base = Typography()
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = fontFamily),
        displayMedium = base.displayMedium.copy(fontFamily = fontFamily),
        displaySmall = base.displaySmall.copy(fontFamily = fontFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = fontFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = fontFamily),
        titleLarge = base.titleLarge.copy(fontFamily = fontFamily),
        titleMedium = base.titleMedium.copy(fontFamily = fontFamily),
        titleSmall = base.titleSmall.copy(fontFamily = fontFamily),
        bodyLarge = base.bodyLarge.copy(fontFamily = fontFamily),
        bodyMedium = base.bodyMedium.copy(fontFamily = fontFamily),
        bodySmall = base.bodySmall.copy(fontFamily = fontFamily),
        labelLarge = base.labelLarge.copy(fontFamily = fontFamily),
        labelMedium = base.labelMedium.copy(fontFamily = fontFamily),
        labelSmall = base.labelSmall.copy(fontFamily = fontFamily),
    )
}

@Composable
fun Hy2DeskTheme(themeSetting: String, language: String = "en", content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeSetting) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }
    val family = remember(language) { Hy2DeskFonts.ui(language) }
    val typography = remember(family) { typographyWith(family) }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = typography,
        content = content,
    )
}
