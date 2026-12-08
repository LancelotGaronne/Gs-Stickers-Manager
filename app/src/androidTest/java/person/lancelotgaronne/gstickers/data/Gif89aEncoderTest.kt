package person.lancelotgaronne.gstickers.data

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer

@RunWith(AndroidJUnit4::class)
class Gif89aEncoderTest {

    @Test
    fun singleFrameRoundTripKeepsSizeAndTransparency() {
        val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        for (y in 0 until 16) {
            for (x in 0 until 16) {
                bitmap.setPixel(x, y, Color.TRANSPARENT)
            }
        }

        val bytes = Gif89aEncoder.encodeSingleFrame(bitmap)
        assertTrue("GIF 数据过短", bytes.size > 32)
        assertEquals('G'.code.toByte(), bytes[0])

        val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
            decoder.setTargetSize(64, 48)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        assertEquals(64, decoded.width)
        assertEquals(48, decoded.height)
        assertEquals(0, Color.alpha(decoded.getPixel(4, 4)))
        assertTrue(Color.red(decoded.getPixel(32, 24)) > 200)
    }

    @Test
    fun animatedFramesDecodeAsAnimatedDrawable() {
        val frames = (0 until 3).map { index ->
            Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
                eraseColor(
                    when (index) {
                        0 -> Color.RED
                        1 -> Color.GREEN
                        else -> Color.BLUE
                    },
                )
            }
        }

        val bytes = Gif89aEncoder.encode(frames, listOf(10, 10, 10), loop = true)
        val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
        val drawable = ImageDecoder.decodeDrawable(source)
        assertTrue("应解码为动画 GIF", drawable is AnimatedImageDrawable)
        assertEquals(32, drawable.intrinsicWidth)
        assertEquals(32, drawable.intrinsicHeight)
    }

    /** 大面积随机噪声会快速填满 LZW 码表，覆盖 clear 重置分支。 */
    @Test
    fun largeNoisyImageExercisesDictionaryReset() {
        val width = 400
        val height = 400
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val random = kotlin.random.Random(42)
        for (y in 0 until height) {
            for (x in 0 until width) {
                bitmap.setPixel(
                    x,
                    y,
                    Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256)),
                )
            }
        }

        val bytes = Gif89aEncoder.encodeSingleFrame(bitmap)
        assertTrue("大图 GIF 数据过短", bytes.size > 10_000)

        val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
            decoder.setTargetSize(width, height)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        assertEquals(width, decoded.width)
        assertEquals(height, decoded.height)
        assertEquals(255, Color.alpha(decoded.getPixel(10, 10)))
    }
}
