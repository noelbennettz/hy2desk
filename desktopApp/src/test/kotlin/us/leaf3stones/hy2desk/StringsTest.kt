package us.leaf3stones.hy2desk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import us.leaf3stones.hy2desk.i18n.Strings
import us.leaf3stones.hy2desk.i18n.Translator

/** Every shipped locale must carry the complete key set with no empty strings. */
class StringsTest {
    @Test
    fun `every locale has the same keys as english and none are blank`() {
        val english = Strings.catalog("en")
        assertTrue(english.size > 100)
        for (language in Strings.LANGUAGES) {
            val catalog = Strings.catalog(language)
            assertEquals("locale $language key set", english.keys.sorted(), catalog.keys.sorted())
            val blank = catalog.filterValues { it.isBlank() }.keys
            assertTrue("locale $language has blank values: $blank", blank.isEmpty())
        }
    }

    @Test
    fun `brand is capitalised and compact-mode copy is present`() {
        for (language in Strings.LANGUAGES) {
            val catalog = Strings.catalog(language)
            assertEquals("Hy2desk", catalog["app_name"])
            assertFalse(catalog.getValue("settings_proxy_footnote").contains("Quiet by default"))
        }
        assertTrue(Strings.catalog("en").getValue("settings_proxy_footnote").startsWith("Compact mode by default"))
        assertTrue(Strings.catalog("zh-TW").getValue("settings_proxy_footnote").startsWith("預設為精簡模式"))
    }

    @Test
    fun `translator formats arguments and falls back to the key name`() {
        val translator = Translator("en")
        assertEquals("42 ms", translator.t("latency_ms", 42))
        assertEquals("missing-key-name", translator["missing-key-name"])
    }
}
