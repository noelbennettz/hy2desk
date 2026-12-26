package us.leaf3stones.hy2desk.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale
import kotlinx.serialization.json.Json

/** Tiny resource-backed string catalog. Base strings are English. */
object Strings {
    /** Language set aligned with Hy2droid (plus the system default choice). */
    val LANGUAGES: List<String> = listOf("en", "zh-TW", "zh-CN", "fr", "es", "ar", "ru")

    private val json = Json { ignoreUnknownKeys = true }
    private val catalogs = HashMap<String, Map<String, String>>()

    @Synchronized
    private fun catalog(language: String): Map<String, String> = catalogs.getOrPut(language) {
        val stream = Strings::class.java.getResourceAsStream("/i18n/$language.json")
            ?: return@getOrPut emptyMap()
        try {
            json.decodeFromString<Map<String, String>>(stream.use { it.readBytes().decodeToString() })
        } catch (_: Exception) {
            emptyMap()
        }
    }

    val english: Map<String, String> get() = catalog("en")

    fun systemLanguage(): String {
        val locale = Locale.getDefault()
        val lang = locale.language.lowercase()
        val country = locale.country.uppercase()
        return when (lang) {
            "zh" -> when {
                country in setOf("TW", "HK", "MO") || locale.script == "Hant" -> "zh-TW"
                else -> "zh-CN"
            }
            "fr" -> "fr"
            "es" -> "es"
            "ar" -> "ar"
            "ru" -> "ru"
            "en" -> "en"
            else -> "en"
        }
    }

    fun resolve(setting: String): String {
        if (setting == "system") return systemLanguage()
        return if (setting in LANGUAGES) setting else "en"
    }

    fun displayName(language: String): String = when (language) {
        "system" -> ""
        "en" -> "English"
        "zh-TW" -> "繁體中文"
        "zh-CN" -> "简体中文"
        "fr" -> "Français"
        "es" -> "Español"
        "ar" -> "العربية"
        "ru" -> "Русский"
        else -> language
    }
}

class Translator(val language: String) {
    private val map: Map<String, String> = run {
        val stream = Strings::class.java.getResourceAsStream("/i18n/$language.json")
        if (stream == null) emptyMap() else try {
            Json { ignoreUnknownKeys = true }
                .decodeFromString<Map<String, String>>(stream.use { it.readBytes().decodeToString() })
        } catch (_: Exception) {
            emptyMap()
        }
    }
    private val fallback: Map<String, String> = Strings.english

    operator fun get(key: String): String = map[key] ?: fallback[key] ?: key

    fun t(key: String, vararg args: Any?): String {
        val pattern = get(key)
        if (args.isEmpty()) return pattern
        return try {
            String.format(Locale.ROOT, pattern, *args)
        } catch (_: Exception) {
            pattern
        }
    }
}

val LocalStrings = staticCompositionLocalOf { Translator("en") }
