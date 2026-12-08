package person.lancelotgaronne.gstickers.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class StickerNamingTest {

    @Test
    fun `extension comes from file name first`() {
        assertEquals("gif", StickerNaming.resolveExtension("表情.GIF", "image/png"))
        assertEquals("webp", StickerNaming.resolveExtension("a.webp", null))
    }

    @Test
    fun `extension falls back to mime type`() {
        assertEquals("jpg", StickerNaming.resolveExtension("无扩展名", "image/jpeg"))
        assertEquals("png", StickerNaming.resolveExtension(null, "image/png"))
        assertNull(StickerNaming.resolveExtension("a.exe", "application/octet-stream"))
        assertNull(StickerNaming.resolveExtension(null, null))
    }

    @Test
    fun `invalid names are rejected`() {
        assertFalse(StickerNaming.isValidHash("abc"))
        assertFalse(StickerNaming.isValidHash("../0123456789ab"))
        assertFalse(StickerNaming.isValidHash("0123456789ABCDEF"))
        assertTrue(StickerNaming.isValidHash("0123456789abcdef"))
    }

    @Test
    fun `hash16 uses first eight bytes`() {
        val bytes = ByteArray(32) { it.toByte() }
        assertEquals("0001020304050607", StickerNaming.hash16(bytes))
    }

    @Test
    fun `pack id is 16 lowercase hex chars`() {
        repeat(20) {
            val id = StickerNaming.newPackId(SecureRandom())
            assertEquals(16, id.length)
            assertTrue(StickerNaming.isValidHash(id))
        }
    }
}
