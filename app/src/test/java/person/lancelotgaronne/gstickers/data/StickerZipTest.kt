package person.lancelotgaronne.gstickers.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StickerZipTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val packId = "0123456789abcdef"
    private val stickerHash = "aaaaaaaaaaaaaaaa"

    @Test
    fun `export and import round trip`() {
        val packDir = temp.newFolder(packId)
        val content = byteArrayOf(1, 2, 3, 4, 5)
        val stickerHash = StickerNaming.hash16(
            java.security.MessageDigest.getInstance("SHA-256").digest(content),
        )
        val sticker = Sticker(
            hash = stickerHash,
            name = "原始名字.gif",
            ext = "gif",
            size = content.size.toLong(),
            addedAt = 1L,
        )
        File(packDir, "$stickerHash.gif").writeBytes(content)
        File(packDir, PackManifestCodec.FILE_NAME)
            .writeText(PackManifestCodec.encode(samplePack(sticker)))

        val zipBytes = ByteArrayOutputStream().also { output ->
            StickerZip.write(listOf(packDir), output)
        }.toByteArray()
        assertTrue(zipBytes.isNotEmpty())

        val zipFile = temp.newFile("export.zip").apply { writeBytes(zipBytes) }
        val workDir = temp.newFolder("extract")
        val parsed = StickerZip.extract(zipFile, workDir, "fallback")

        assertEquals(1, parsed.packs.size)
        val pack = parsed.packs.single()
        assertEquals("测试包", pack.name)
        assertEquals(1, pack.stickers.size)
        assertEquals("原始名字.gif", pack.stickers.single().name)
        assertEquals(5, pack.stickers.single().size)

        val extracted = parsed.packs.single().stickers.single().file
        assertTrue(extracted.isFile)
        assertEquals(listOf<Byte>(1, 2, 3, 4, 5), extracted.readBytes().toList())
    }

    @Test
    fun `plain image zip becomes one pack named by root folder`() {
        val zipFile = temp.newFile("plain.zip")
        ZipOutputStream(zipFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("杏子/one.png"))
            zip.write(byteArrayOf(9, 9, 9))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("杏子/two.jpg"))
            zip.write(byteArrayOf(8, 8))
            zip.closeEntry()
        }

        val parsed = StickerZip.extract(zipFile, temp.newFolder("plain"), "fallback")
        assertEquals(1, parsed.packs.size)
        assertEquals("杏子", parsed.packs.single().name)
        assertEquals(2, parsed.packs.single().stickers.size)
    }

    @Test
    fun `zip slip entries are rejected`() {
        assertNull(StickerZip.sanitizeEntryName("../evil.gif"))
        assertNull(StickerZip.sanitizeEntryName("/absolute.gif"))
        assertNull(StickerZip.sanitizeEntryName("C:/windows/evil.gif"))
        assertNull(StickerZip.sanitizeEntryName("a/../../evil.gif"))
        assertEquals("a/b.gif", StickerZip.sanitizeEntryName("a\\b.gif"))

        val zipFile = temp.newFile("slip.zip")
        ZipOutputStream(zipFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("../evil.gif"))
            zip.write(byteArrayOf(1))
            zip.closeEntry()
        }
        val workDir = temp.newFolder("slip")
        val parsed = StickerZip.extract(zipFile, workDir, "fallback")
        assertTrue(parsed.packs.isEmpty())
        assertFalse(File(workDir.parentFile, "evil.gif").exists())
    }

    @Test
    fun `manifest hash mismatch drops the sticker`() {
        val packDir = temp.newFolder("badpack")
        File(packDir, "$stickerHash.gif").writeBytes(byteArrayOf(7, 7, 7))
        File(packDir, PackManifestCodec.FILE_NAME)
            .writeText(
                PackManifestCodec.encode(
                    samplePack(
                        Sticker(
                            hash = "bbbbbbbbbbbbbbbb",
                            name = "wrong.gif",
                            ext = "gif",
                            size = 3,
                            addedAt = 1L,
                        ),
                    ),
                ),
            )
        // 文件仍按 manifest 中的 hash 命名，但内容哈希对不上。
        File(packDir, "bbbbbbbbbbbbbbbb.gif").writeBytes(byteArrayOf(7, 7, 7))

        val zipBytes = ByteArrayOutputStream().also { output ->
            StickerZip.write(listOf(packDir), output)
        }.toByteArray()
        val zipFile = temp.newFile("bad.zip").apply { writeBytes(zipBytes) }
        val parsed = StickerZip.extract(zipFile, temp.newFolder("bad"), "fallback")

        assertEquals(1, parsed.packs.size)
        assertTrue(parsed.packs.single().stickers.isEmpty())
    }

    private fun samplePack(sticker: Sticker) = StickerPack(
        id = packId,
        name = "测试包",
        author = "",
        coverHash = null,
        createdAt = 1L,
        updatedAt = 2L,
        stickers = listOf(sticker),
    )
}
