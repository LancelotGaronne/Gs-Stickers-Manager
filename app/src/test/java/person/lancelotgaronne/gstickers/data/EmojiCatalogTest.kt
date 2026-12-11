package person.lancelotgaronne.gstickers.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiCatalogTest {

    @Test
    fun `parse separated and adjacent emoji`() {
        val parsed = EmojiCatalog.parseInput("😀 😎,🐶")
        assertEquals(listOf("😀", "😎", "🐶"), parsed)
        assertEquals(listOf("😀", "😎"), EmojiCatalog.parseInput("😀😎"))
    }

    @Test
    fun `parse keeps zwj sequences as one cluster`() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        val parsed = EmojiCatalog.parseInput(family)
        assertEquals(listOf(family), parsed)
    }

    @Test
    fun `empty input falls back to all emoji`() {
        assertEquals(EmojiCatalog.DEFAULT, EmojiCatalog.resolve(EmojiRotationMode.WHITELIST, ""))
        assertEquals(EmojiCatalog.DEFAULT, EmojiCatalog.resolve(EmojiRotationMode.BLACKLIST, " "))
        assertEquals(EmojiCatalog.DEFAULT, EmojiCatalog.resolve(EmojiRotationMode.ALL, "🔥"))
    }

    @Test
    fun `whitelist uses only custom emoji`() {
        val result = EmojiCatalog.resolve(EmojiRotationMode.WHITELIST, "🔥 ✨")
        assertEquals(listOf("🔥", "✨"), result)
    }

    @Test
    fun `blacklist removes custom emoji`() {
        val result = EmojiCatalog.resolve(EmojiRotationMode.BLACKLIST, "😀")
        assertFalse(result.contains("😀"))
        assertTrue(result.isNotEmpty())
        assertTrue(result.contains("😎"))
    }
}
