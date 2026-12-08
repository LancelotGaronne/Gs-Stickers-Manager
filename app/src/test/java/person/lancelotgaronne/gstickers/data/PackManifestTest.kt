package person.lancelotgaronne.gstickers.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackManifestTest {

    private fun pack(stickers: List<Sticker> = listOf(sampleGif)) = StickerPack(
        id = "0123456789abcdef",
        name = "测试包",
        author = "作者",
        coverHash = sampleGif.hash,
        createdAt = 1_700_000_000_000L,
        updatedAt = 1_700_000_100_000L,
        stickers = stickers,
    )

    @Test
    fun `encode and decode keeps all fields`() {
        val decoded = PackManifestCodec.decode(PackManifestCodec.encode(pack()))
        assertNotNull(decoded)
        requireNotNull(decoded)
        assertEquals("0123456789abcdef", decoded.id)
        assertEquals("测试包", decoded.name)
        assertEquals("作者", decoded.author)
        assertEquals(sampleGif.hash, decoded.coverHash)
        assertEquals(listOf(sampleGif), decoded.stickers)
    }

    @Test
    fun `decode tolerates missing optional fields`() {
        val json = """
            {"id":"0123456789abcdef","name":"仅有必填项"}
        """.trimIndent()
        val decoded = PackManifestCodec.decode(json)
        assertNotNull(decoded)
        requireNotNull(decoded)
        assertEquals("", decoded.author)
        assertNull(decoded.coverHash)
        assertTrue(decoded.stickers.isEmpty())
    }

    @Test
    fun `decode rejects invalid id or blank name`() {
        assertNull(PackManifestCodec.decode("""{"id":"bad","name":"x"}"""))
        assertNull(PackManifestCodec.decode("""{"id":"0123456789abcdef","name":"  "}"""))
    }

    @Test
    fun `decode drops invalid stickers and cover not in pack`() {
        val json = """
            {
              "id":"0123456789abcdef",
              "name":"x",
              "cover":"ffffffffffffffff",
              "stickers":[
                {"hash":"aaaaaaaaaaaaaaaa","name":"a.gif","ext":"gif"},
                {"hash":"not-a-hash","name":"b.gif","ext":"gif"},
                {"hash":"bbbbbbbbbbbbbbbb","name":"c.exe","ext":"exe"},
                {"hash":"aaaaaaaaaaaaaaaa","name":"dup.gif","ext":"gif"}
              ]
            }
        """.trimIndent()
        val decoded = PackManifestCodec.decode(json)
        requireNotNull(decoded)
        assertEquals(1, decoded.stickers.size)
        assertEquals("aaaaaaaaaaaaaaaa", decoded.stickers.first().hash)
        assertNull(decoded.coverHash)
    }

    @Test
    fun `decode fails on malformed json`() {
        assertNull(PackManifestCodec.decode("{not json"))
    }

    private companion object {
        val sampleGif = Sticker(
            hash = "0123456789abcdef",
            name = "原文件名.gif",
            ext = "gif",
            size = 1234L,
            addedAt = 1_700_000_000_000L,
        )
    }
}
