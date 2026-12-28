package person.lancelotgaronne.gstickers.data

import android.util.Log
import io.github.yuroyami.imagekodec.ColorTarget
import io.github.yuroyami.imagekodec.GifEncodeOptions
import io.github.yuroyami.imagekodec.ImageDecodeException
import io.github.yuroyami.imagekodec.ImageKodec
import io.github.yuroyami.imagekodec.KiteBitmap
import io.github.yuroyami.imagekodec.UnsupportedImageException
import io.github.yuroyami.imagekodec.WebpEncodeOptions
import io.github.yuroyami.imagekodec.scaled
import java.io.File

/**
 * ImageKodec 适配层：所有图片解码、预览 WebP 编码和分享 GIF 编码集中在这里。
 *
 * ImageKodec 的入口都接收完整 ByteArray，因此这里先按文件大小、声明尺寸、
 * 帧数与总像素做预算检查，避免坏文件或超大图片把内存撑爆。
 */
object StickerImageCodec {

    const val THUMB_MAX_PX = 320
    const val WEBP_QUALITY = 82

    /** 单个输入文件上限；同时防止把超大文件整个读入内存。 */
    private const val MAX_INPUT_BYTES = 64L * 1024 * 1024

    /** 预览转换允许的最大源图像素（静态图或动画单帧）。 */
    private const val MAX_PREVIEW_PIXELS = 16_000_000L

    /** 分享转换允许的最大总像素（动画为所有帧之和）。 */
    private const val MAX_SHARE_PIXELS = 8_000_000L

    private const val MAX_ANIMATION_FRAMES = 120
    private const val TAG = "StickerImageCodec"

    /**
     * 生成静态预览 WebP 字节。
     *
     * 动图只取第一帧；图片始终保持比例，最长边不超过 [THUMB_MAX_PX]。
     * 失败返回 null，由缓存层回退到占位图。
     */
    fun generatePreview(source: File): ByteArray? {
        val bytes = readSource(source) ?: return null
        return try {
            val info = ImageKodec.probe(bytes)
            if (!info.isDecodable || info.width <= 0 || info.height <= 0) return null
            val pixels = info.width.toLong() * info.height.toLong()
            if (pixels > MAX_PREVIEW_PIXELS) return null

            val bitmap = if (info.frameCount > 1) {
                val animation = ImageKodec.decodeAnimation(
                    data = bytes,
                    applyOrientation = true,
                    maxFrames = 1,
                    colorTarget = ColorTarget.Srgb(),
                )
                animation.frames.firstOrNull()?.bitmap
                    ?.scaled(THUMB_MAX_PX, THUMB_MAX_PX)
                    ?: return null
            } else {
                ImageKodec.decodeScaled(
                    data = bytes,
                    maxWidth = THUMB_MAX_PX,
                    maxHeight = THUMB_MAX_PX,
                    applyOrientation = true,
                    colorTarget = ColorTarget.Srgb(),
                )
            }

            ImageKodec.encodeWebp(
                bitmap,
                WebpEncodeOptions {
                    quality = WEBP_QUALITY
                    effort = 2
                },
            ).takeIf { isWebpHeader(it) }
        } catch (e: UnsupportedImageException) {
            Log.w(TAG, "预览格式不受支持", e)
            null
        } catch (e: ImageDecodeException) {
            Log.w(TAG, "预览解码失败", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "预览转换内存不足", e)
            null
        } catch (e: Exception) {
            Log.w(TAG, "预览转换失败", e)
            null
        }
    }

    /**
     * 把非 GIF 源文件转成真正的 GIF 字节。
     *
     * 静态图保持原始尺寸，使用 256 色中位切分 + Floyd–Steinberg 抖动；
     * 多帧图（APNG / 动态 WebP 等）保留动画帧。解码后先把半透明像素合成到纯白底，
     * 避免 GIF 丢弃 alpha 后边缘发黑。超过预算或解码失败返回 null。
     */
    fun convertToGif(source: File): ByteArray? {
        val bytes = readSource(source) ?: return null
        return try {
            val info = ImageKodec.probe(bytes)
            if (!info.isDecodable || info.width <= 0 || info.height <= 0) return null
            val frames = info.frameCount.coerceAtLeast(1)
            if (frames > MAX_ANIMATION_FRAMES) return null
            val totalPixels = info.width.toLong() * info.height.toLong() * frames.toLong()
            if (totalPixels > MAX_SHARE_PIXELS) return null

            val gif = if (frames > 1) {
                val animation = ImageKodec.decodeAnimation(
                    data = bytes,
                    applyOrientation = true,
                    maxFrames = MAX_ANIMATION_FRAMES,
                    colorTarget = ColorTarget.Srgb(),
                )
                animation.frames.forEach { frame ->
                    matteSemiTransparentOnWhite(frame.bitmap)
                }
                ImageKodec.encodeGif(
                    animation,
                    GifEncodeOptions { dither = true },
                )
            } else {
                val bitmap = ImageKodec.decode(
                    data = bytes,
                    applyOrientation = true,
                    colorTarget = ColorTarget.Srgb(),
                )
                matteSemiTransparentOnWhite(bitmap)
                ImageKodec.encodeGif(
                    bitmap,
                    GifEncodeOptions { dither = true },
                )
            }
            gif.takeIf { isGifHeader(it) }
        } catch (e: UnsupportedImageException) {
            Log.w(TAG, "分享格式不受支持", e)
            null
        } catch (e: ImageDecodeException) {
            Log.w(TAG, "分享 GIF 解码失败", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "分享 GIF 转换内存不足", e)
            null
        } catch (e: Exception) {
            Log.w(TAG, "分享 GIF 转换失败", e)
            null
        }
    }

    /** 只读文件头判断是否为真实 GIF。 */
    fun isGifFile(file: File): Boolean {
        val header = readHeader(file, 6) ?: return false
        return isGifHeader(header)
    }

    /** 只读文件头判断是否为 WebP。 */
    fun isWebpFile(file: File): Boolean {
        val header = readHeader(file, 12) ?: return false
        return isWebpHeader(header)
    }

    fun isGifHeader(bytes: ByteArray): Boolean =
        bytes.size >= 6 &&
            (bytes.copyOfRange(0, 6).contentEquals(GIF87A) ||
                bytes.copyOfRange(0, 6).contentEquals(GIF89A))

    fun isWebpHeader(bytes: ByteArray): Boolean =
        bytes.size >= 12 &&
            String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP"

    /**
     * GIF 只能保存 1-bit 透明，ImageKodec 会按 alpha 阈值丢弃半透明信息。
     * 编码前把 0 < alpha < 255 的像素与纯白底合成并设为不透明；alpha=0 仍保持透明。
     */
    private fun matteSemiTransparentOnWhite(bitmap: KiteBitmap) {
        val pixels = bitmap.argb
        for (index in pixels.indices) {
            val argb = pixels[index]
            val alpha = argb ushr 24
            if (alpha == 0 || alpha == 255) continue
            val inverse = 255 - alpha
            val r = (((argb ushr 16) and 0xFF) * alpha + 255 * inverse + 127) / 255
            val g = (((argb ushr 8) and 0xFF) * alpha + 255 * inverse + 127) / 255
            val b = ((argb and 0xFF) * alpha + 255 * inverse + 127) / 255
            pixels[index] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    private fun readSource(source: File): ByteArray? {
        if (!source.isFile) return null
        val length = source.length()
        if (length <= 0L || length > MAX_INPUT_BYTES) return null
        return try {
            source.readBytes()
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "读取图片内存不足", e)
            null
        } catch (e: Exception) {
            Log.w(TAG, "读取图片失败", e)
            null
        }
    }

    private fun readHeader(file: File, size: Int): ByteArray? {
        if (!file.isFile || file.length() < size) return null
        return try {
            file.inputStream().use { input ->
                val header = ByteArray(size)
                if (input.read(header) == size) header else null
            }
        } catch (e: Exception) {
            null
        }
    }

    private val GIF87A = "GIF87a".toByteArray(Charsets.US_ASCII)
    private val GIF89A = "GIF89a".toByteArray(Charsets.US_ASCII)
}
