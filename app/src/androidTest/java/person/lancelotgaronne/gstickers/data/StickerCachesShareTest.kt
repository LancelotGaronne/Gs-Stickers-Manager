package person.lancelotgaronne.gstickers.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.Base64

@RunWith(AndroidJUnit4::class)
class StickerCachesShareTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun gifPassesThroughOriginalAndNonGifIsCopiedWithGifExtension(): Unit = runBlocking {
        val packId = "f0e1d2c3b4a59687"
        val gifHash = "1111111111111111"
        val pngHash = "2222222222222222"
        val packDir = File(context.filesDir, "packs/$packId").apply {
            deleteRecursively()
            mkdirs()
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val caches = StickerCaches(context, scope)
        try {
            // 合法的 1x1 静态 GIF。
            val gifBytes = Base64.getDecoder().decode(
                "R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7",
            )
            val gifSource = File(packDir, "$gifHash.gif").apply { writeBytes(gifBytes) }
            val gifSticker = Sticker(
                hash = gifHash,
                name = "original.gif",
                ext = "gif",
                size = gifSource.length(),
                addedAt = 1L,
            )

            val gifResult = caches.prepareShareFile(packId, gifSticker)
            assertTrue("GIF 应返回 Ready", gifResult is ShareFileResult.Ready)
            val gifShareFile = (gifResult as ShareFileResult.Ready).file
            assertEquals(gifSource.canonicalPath, gifShareFile.canonicalPath)
            assertTrue(gifBytes.contentEquals(gifShareFile.readBytes()))
            assertFalse("GIF 不应生成分享缓存", caches.shareGifFile(gifHash).exists())

            // PNG：分享时仅复制为 .gif 扩展名的副本，字节内容与原 PNG 完全一致。
            val width = 300
            val height = 200
            val pngBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(pngBitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    width.toFloat(),
                    height.toFloat(),
                    intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW),
                    null,
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            val pngSource = File(packDir, "$pngHash.png")
            FileOutputStream(pngSource).use { out ->
                pngBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            pngBitmap.recycle()
            val originalBytes = pngSource.readBytes()
            val pngSticker = Sticker(
                hash = pngHash,
                name = "gradient.png",
                ext = "png",
                size = pngSource.length(),
                addedAt = 1L,
            )

            val pngResult = caches.prepareShareFile(packId, pngSticker)
            assertTrue("PNG 应返回 Ready", pngResult is ShareFileResult.Ready)
            val shareFile = (pngResult as ShareFileResult.Ready).file
            assertEquals(caches.shareGifFile(pngHash).canonicalPath, shareFile.canonicalPath)
            assertTrue("分享副本扩展名应为 .gif", shareFile.name.endsWith(".gif"))
            assertTrue("原 PNG 不应被修改", originalBytes.contentEquals(pngSource.readBytes()))
            assertTrue("分享副本应与原 PNG 字节完全一致", originalBytes.contentEquals(shareFile.readBytes()))
            assertEquals("分享副本不应做任何转码", 0x89.toByte(), shareFile.readBytes()[0])

            // 预览缓存仍为 webp（最长边 320px）。
            assertNotNull(caches.staticBitmap(packId, pngSticker))
            val webpFile = caches.staticFile(pngHash)
            assertTrue(webpFile.isFile)
            val head = webpFile.readBytes().take(12).toByteArray()
            assertTrue(String(head, 0, 4, Charsets.US_ASCII) == "RIFF")
            assertTrue(String(head, 8, 4, Charsets.US_ASCII) == "WEBP")
        } finally {
            scope.cancel()
            packDir.deleteRecursively()
            caches.shareGifFile(gifHash).delete()
            caches.shareGifFile(pngHash).delete()
            caches.staticFile(gifHash).delete()
            caches.staticFile(pngHash).delete()
        }
    }
}
