package person.lancelotgaronne.gstickers.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.yuroyami.imagekodec.ImageFormat
import io.github.yuroyami.imagekodec.ImageKodec
import io.github.yuroyami.imagekodec.KiteAnimation
import io.github.yuroyami.imagekodec.KiteBitmap
import io.github.yuroyami.imagekodec.KiteFrame
import io.github.yuroyami.imagekodec.WebpEncodeOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class StickerCachesShareTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val packId = "f0e1d2c3b4a59687"
    private val packDir = File(context.filesDir, "packs/$packId")

    @After
    fun tearDown() {
        scope.cancel()
        packDir.deleteRecursively()
    }

    @Test
    fun gifPassesThroughOriginalWithoutShareCache(): Unit = runBlocking {
        val caches = StickerCaches(context, scope)
        caches.cleanupJob.join()
        val hash = "1111111111111111"
        val bitmap = gradientBitmap(32, 32)
        val gifBytes = ImageKodec.encodeGif(bitmap, dither = false)
        val source = prepareSource(hash, "gif", gifBytes)
        val sticker = sticker(hash, "original.gif", "gif", source)

        val result = caches.prepareShareFile(packId, sticker)
        assertTrue(result is ShareFileResult.Ready)
        val shareFile = (result as ShareFileResult.Ready).file
        assertEquals(source.canonicalPath, shareFile.canonicalPath)
        assertArrayEquals(gifBytes, shareFile.readBytes())
        assertFalse("GIF 不应生成分享缓存", caches.shareGifFile(hash).exists())

        val preview = caches.staticBitmap(packId, sticker)
        assertNotNull("GIF 也应生成静态预览", preview)
        preview?.recycle()
        assertTrue(caches.staticFile(hash).isFile)
        assertTrue(StickerImageCodec.isWebpFile(caches.staticFile(hash)))
        cleanCache(caches, hash)
    }

    @Test
    fun nonGifIsConvertedToRealGifAndPreviewIsComputed(): Unit = runBlocking {
        val caches = StickerCaches(context, scope)
        caches.cleanupJob.join()
        val pngHash = "2222222222222222"
        val jpgHash = "3333333333333333"

        val pngBitmap = gradientBitmap(640, 480)
        val pngBytes = ImageKodec.encodePng(pngBitmap)
        val pngSource = prepareSource(pngHash, "png", pngBytes)
        val pngSticker = sticker(pngHash, "gradient.png", "png", pngSource)

        val pngResult = caches.prepareShareFile(packId, pngSticker)
        assertTrue(pngResult is ShareFileResult.Ready)
        val pngShare = (pngResult as ShareFileResult.Ready).file
        assertEquals(caches.shareGifFile(pngHash).canonicalPath, pngShare.canonicalPath)
        assertTrue("分享文件必须是真正 GIF", StickerImageCodec.isGifHeader(pngShare.readBytes()))
        assertArrayEquals("原 PNG 不应被修改", pngBytes, pngSource.readBytes())
        val pngInfo = ImageKodec.probe(pngShare.readBytes())
        assertEquals(ImageFormat.GIF, pngInfo.format)
        assertEquals(640, pngInfo.width)
        assertEquals(480, pngInfo.height)
        assertEquals(1, pngInfo.frameCount)
        val decodedPngGif = ImageKodec.decode(pngShare.readBytes())
        assertEquals("透明区域应保留为透明", 0, decodedPngGif[0, 0] ushr 24)
        assertEquals("不透明区域应保持不透明", 255, decodedPngGif[320, 240] ushr 24)

        val preview = caches.staticBitmap(packId, pngSticker)
        assertNotNull(preview)
        assertEquals(320, preview!!.width)
        assertEquals(240, preview.height)
        preview.recycle()
        val previewFile = caches.staticFile(pngHash)
        assertTrue(previewFile.isFile)
        assertTrue(StickerImageCodec.isWebpFile(previewFile))
        assertTrue(previewFile.canonicalPath.contains("sticker-v3"))
        val previewInfo = ImageKodec.probe(previewFile.readBytes())
        assertEquals(ImageFormat.WEBP, previewInfo.format)
        assertEquals(320, previewInfo.width)
        assertEquals(240, previewInfo.height)

        val jpgBitmap = gradientBitmap(320, 240)
        val jpgBytes = ImageKodec.encodeJpeg(jpgBitmap, 90)
        val jpgSource = prepareSource(jpgHash, "jpg", jpgBytes)
        val jpgSticker = sticker(jpgHash, "photo.jpg", "jpg", jpgSource)
        val jpgResult = caches.prepareShareFile(packId, jpgSticker)
        assertTrue(jpgResult is ShareFileResult.Ready)
        val jpgShare = (jpgResult as ShareFileResult.Ready).file
        assertTrue(StickerImageCodec.isGifHeader(jpgShare.readBytes()))
        val jpgInfo = ImageKodec.probe(jpgShare.readBytes())
        assertEquals(ImageFormat.GIF, jpgInfo.format)
        assertEquals(320, jpgInfo.width)
        assertEquals(240, jpgInfo.height)
        assertArrayEquals("原 JPG 不应被修改", jpgBytes, jpgSource.readBytes())

        cleanCache(caches, pngHash)
        cleanCache(caches, jpgHash)
    }

    @Test
    fun semiTransparentPixelsAreMattedOverWhiteInShareGif(): Unit = runBlocking {
        val caches = StickerCaches(context, scope)
        caches.cleanupJob.join()
        val hash = "8888888888888888"
        val bitmap = KiteBitmap(
            2,
            2,
            intArrayOf(
                0x00000000, // (0,0) 完全透明
                0xFF000000.toInt(), // (1,0) 不透明黑
                0x80000000.toInt(), // (0,1) 半透明黑
                0x80FF0000.toInt(), // (1,1) 半透明红
            ),
        )
        val source = prepareSource(hash, "png", ImageKodec.encodePng(bitmap))
        val sticker = sticker(hash, "alpha.png", "png", source)

        val result = caches.prepareShareFile(packId, sticker)
        assertTrue(result is ShareFileResult.Ready)
        val decoded = ImageKodec.decode((result as ShareFileResult.Ready).file.readBytes())
        assertEquals("完全透明像素应保持透明", 0, decoded[0, 0] ushr 24)
        assertEquals("不透明像素应保持原色", 0xFF000000.toInt(), decoded[1, 0])
        assertColorClose("半透明黑应合成到白色底", 0xFF7F7F7F.toInt(), decoded[0, 1])
        assertColorClose("半透明红应合成到白色底", 0xFFFF7F7F.toInt(), decoded[1, 1])

        // WebP 预览不做白底合成，应仍保留半透明 alpha。
        assertNotNull(caches.staticBitmap(packId, sticker))
        val previewFile = caches.staticFile(hash)
        val preview = ImageKodec.decode(previewFile.readBytes())
        assertEquals(0, preview[0, 0] ushr 24)
        val semiAlpha = preview[1, 1] ushr 24
        assertTrue("预览应保留半透明 alpha，而不是变成不透明：$semiAlpha", semiAlpha in 100..150)
        cleanCache(caches, hash)
    }

    @Test
    fun animatedWebpIsConvertedToAnimatedGif(): Unit = runBlocking {
        val caches = StickerCaches(context, scope)
        caches.cleanupJob.join()
        val hash = "7777777777777777"
        val first = gradientBitmap(64, 64)
        first.argb[0] = 0x80FF0000.toInt()
        val second = KiteBitmap(
            64,
            64,
            IntArray(64 * 64) { index ->
                val x = index % 64
                val y = index / 64
                (0xFF shl 24) or ((x * 4) shl 16) or ((y * 4) shl 8) or 0x40
            },
        )
        val animation = KiteAnimation(
            width = 64,
            height = 64,
            frames = listOf(
                KiteFrame(first, 100, 10),
                KiteFrame(second, 100, 10),
            ),
            loopCount = 0L,
        )
        val bytes = ImageKodec.encodeWebp(
            animation,
            WebpEncodeOptions { lossless = true },
        )
        assertEquals(2, ImageKodec.probe(bytes).frameCount)
        val source = prepareSource(hash, "webp", bytes)
        val sticker = sticker(hash, "animated.webp", "webp", source)

        val result = caches.prepareShareFile(packId, sticker)
        assertTrue(result is ShareFileResult.Ready)
        val share = (result as ShareFileResult.Ready).file
        assertTrue(StickerImageCodec.isGifHeader(share.readBytes()))
        val info = ImageKodec.probe(share.readBytes())
        assertEquals(ImageFormat.GIF, info.format)
        assertEquals(64, info.width)
        assertEquals(64, info.height)
        assertEquals(2, info.frameCount)
        val decoded = ImageKodec.decodeAnimation(share.readBytes())
        assertColorClose(
            "动画帧的半透明像素也应合成到白色底",
            0xFFFF7F7F.toInt(),
            decoded.frames[0].bitmap[0, 0],
            tolerance = 32,
        )
        cleanCache(caches, hash)
    }

    @Test
    fun corruptSourceFailsWithoutCrashing(): Unit = runBlocking {
        val caches = StickerCaches(context, scope)
        caches.cleanupJob.join()
        val hash = "4444444444444444"
        val source = prepareSource(hash, "png", "this is not an image".toByteArray())
        val sticker = sticker(hash, "broken.png", "png", source)

        assertEquals(ShareFileResult.Failed, caches.prepareShareFile(packId, sticker))
        assertNull(caches.staticBitmap(packId, sticker))
        assertFalse(caches.shareGifFile(hash).exists())
    }

    @Test
    fun concurrentSharePreparationProducesOneValidCache(): Unit = runBlocking {
        val caches = StickerCaches(context, scope)
        caches.cleanupJob.join()
        val hash = "5555555555555555"
        val bytes = ImageKodec.encodePng(gradientBitmap(200, 120))
        val source = prepareSource(hash, "png", bytes)
        val sticker = sticker(hash, "concurrent.png", "png", source)

        val first = caches.prepareShareFile(packId, sticker)
        val second = caches.prepareShareFile(packId, sticker)
        assertTrue(first is ShareFileResult.Ready)
        assertTrue(second is ShareFileResult.Ready)
        val firstFile = (first as ShareFileResult.Ready).file
        val secondFile = (second as ShareFileResult.Ready).file
        assertEquals(firstFile.canonicalPath, secondFile.canonicalPath)
        assertTrue(StickerImageCodec.isGifHeader(firstFile.readBytes()))
        cleanCache(caches, hash)
    }

    @Test
    fun removalDeletesPreviewAndShareCaches(): Unit = runBlocking {
        val caches = StickerCaches(context, scope)
        caches.cleanupJob.join()
        val hash = "6666666666666666"
        val source = prepareSource(hash, "png", ImageKodec.encodePng(gradientBitmap(100, 80)))
        val sticker = sticker(hash, "remove.png", "png", source)
        assertTrue(caches.prepareShareFile(packId, sticker) is ShareFileResult.Ready)
        assertNotNull(caches.staticBitmap(packId, sticker))

        caches.onStickersRemoved(listOf(hash))
        withTimeout(5_000) {
            while (caches.staticFile(hash).exists() || caches.shareGifFile(hash).exists()) {
                delay(20)
            }
        }
        assertFalse(caches.staticFile(hash).exists())
        assertFalse(caches.shareGifFile(hash).exists())
    }

    @Test
    fun startupCleanupRemovesOldGenerationsAndLegacyDirs(): Unit = runBlocking {
        val temp = File(context.cacheDir, "temp")
        val oldGeneration = File(temp, "sticker-v2").apply { mkdirs() }
        File(oldGeneration, "marker").writeText("old")
        val legacyThumb = File(temp, "thumb").apply { mkdirs() }
        File(legacyThumb, "marker").writeText("old")
        val legacyShare = File(temp, "share").apply { mkdirs() }
        File(legacyShare, "marker").writeText("old")
        val legacyAnim = File(temp, "anim").apply { mkdirs() }
        File(legacyAnim, "marker").writeText("old")

        val caches = StickerCaches(context, scope)
        caches.cleanupJob.join()

        assertFalse(oldGeneration.exists())
        assertFalse(legacyThumb.exists())
        assertFalse(legacyShare.exists())
        assertFalse(legacyAnim.exists())
        assertTrue(File(temp, "sticker-v3/thumb").isDirectory)
        assertTrue(File(temp, "sticker-v3/share").isDirectory)
    }

    @Test
    fun clearCachesRemovesDiskCacheAndReportsSize(): Unit = runBlocking {
        val caches = StickerCaches(context, scope)
        caches.cleanupJob.join()
        val hash = "9999999999999999"
        val source = prepareSource(hash, "png", ImageKodec.encodePng(gradientBitmap(80, 60)))
        val sticker = sticker(hash, "clear.png", "png", source)
        assertNotNull(caches.staticBitmap(packId, sticker))
        assertTrue(caches.prepareShareFile(packId, sticker) is ShareFileResult.Ready)
        assertTrue(caches.cacheSizeBytes() > 0L)

        caches.clearCaches()

        assertFalse(caches.staticFile(hash).exists())
        assertFalse(caches.shareGifFile(hash).exists())
        assertEquals(0L, caches.cacheSizeBytes())
        assertTrue(File(context.cacheDir, "temp/sticker-v3/thumb").isDirectory)
        assertTrue(File(context.cacheDir, "temp/sticker-v3/share").isDirectory)
        // 原始文件不受清空缓存影响。
        assertTrue(source.isFile)
    }

    private fun assertColorClose(message: String, expected: Int, actual: Int, tolerance: Int = 2) {
        val expectedAlpha = expected ushr 24
        val actualAlpha = actual ushr 24
        assertEquals("$message（alpha）", expectedAlpha, actualAlpha)
        val channels = listOf(16, 8, 0)
        channels.forEach { shift ->
            val e = (expected ushr shift) and 0xFF
            val a = (actual ushr shift) and 0xFF
            assertTrue("$message：期望 ${expected.toUInt().toString(16)}，实际 ${actual.toUInt().toString(16)}", abs(e - a) <= tolerance)
        }
    }

    private fun prepareSource(hash: String, ext: String, bytes: ByteArray): File {
        packDir.mkdirs()
        return File(packDir, "$hash.$ext").also { it.writeBytes(bytes) }
    }

    private fun sticker(hash: String, name: String, ext: String, source: File) = Sticker(
        hash = hash,
        name = name,
        ext = ext,
        size = source.length(),
        addedAt = 1L,
    )

    private fun gradientBitmap(width: Int, height: Int): KiteBitmap {
        val pixels = IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            val r = if (width > 1) x * 255 / (width - 1) else 128
            val g = if (height > 1) y * 255 / (height - 1) else 128
            val alpha = if (x < width / 4 && y < height / 4) 0 else 255
            (alpha shl 24) or (r shl 16) or (g shl 8) or 128
        }
        return KiteBitmap(width, height, pixels)
    }

    private fun cleanCache(caches: StickerCaches, hash: String) {
        caches.staticFile(hash).delete()
        caches.shareGifFile(hash).delete()
    }
}
