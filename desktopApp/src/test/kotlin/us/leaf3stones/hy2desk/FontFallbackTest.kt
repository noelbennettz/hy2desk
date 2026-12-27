package us.leaf3stones.hy2desk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import us.leaf3stones.hy2desk.ui.Hy2DeskFonts

class FontFallbackTest {
    private fun resolve(language: String, installed: Set<String>, covering: Set<String>): String? =
        Hy2DeskFonts.resolveUiFamily(language, installed) { family, _ -> family in covering }

    @Test
    fun `design stack wins when it covers the language`() {
        val installed = setOf("Noto Sans CJK TC", "DejaVu Sans", "Noto Sans")
        assertEquals("Noto Sans CJK TC", resolve("en", installed, installed))
        assertEquals("Noto Sans CJK TC", resolve("zh-TW", installed, installed))
        assertEquals("Noto Sans CJK TC", resolve("ru", installed, installed))
    }

    @Test
    fun `arabic and simplified chinese prefer their locale fallbacks`() {
        val installed = setOf("DejaVu Sans", "Noto Sans CJK SC", "Noto Sans CJK TC", "Noto Sans Arabic")
        assertEquals("Noto Sans Arabic", resolve("ar", installed, installed))
        assertEquals("Noto Sans CJK SC", resolve("zh-CN", installed, installed))
    }

    @Test
    fun `missing glyph coverage falls through to another installed family`() {
        val installed = setOf("Segoe UI", "DejaVu Sans")
        assertEquals("Segoe UI", resolve("ar", installed, setOf("Segoe UI")))
        assertEquals("DejaVu Sans", resolve("ar", installed, setOf("DejaVu Sans")))
        assertNull(resolve("zh-TW", installed, emptySet()))
    }

    @Test
    fun `no installed font covering the sample returns null for system fallback`() {
        assertNull(resolve("en", emptySet(), emptySet()))
        assertNull(resolve("zh-TW", setOf("DejaVu Sans"), emptySet()))
    }
}
