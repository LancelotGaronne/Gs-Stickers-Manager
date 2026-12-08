package person.lancelotgaronne.gstickers.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Movie
import android.os.Build
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class CacheProgress(
    val total: Int = 0,
    val done: Int = 0,
) {
    val isComplete: Boolean get() = total == 0 || done >= total
}

/** 分享文件的准备结果。 */
sealed interface ShareFileResult {
    data class Ready(val file: File) : ShareFileResult
    data object Missing : ShareFileResult
    data object UnsupportedAnimation : ShareFileResult
    data object Failed : ShareFileResult
}

/**
 * 预览缓存。
 *
 * 静图缓存为 webp（最长边 320px）；动画缓存为低质量 gif（M4 生成）。
 * 缓存放在 cache/temp 下，系统清理后下次访问会自动重建。
 */
class StickerCaches(
    private val context: Context,
    private val scope: CoroutineScope,
) : StickerCacheInvalidator {

    private val staticDir = File(context.cacheDir, "temp/thumb/v1").apply { mkdirs() }
    private val animatedDir = File(context.cacheDir, "temp/anim/v1").apply { mkdirs() }
    private val shareDir = File(context.cacheDir, "temp/share/v1").apply { mkdirs() }

    private val memoryCache = object : LruCache<String, Bitmap>(MEMORY_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val decodeGate = Semaphore(2)
    private val animatedGate = Semaphore(1)

    private val _progress = MutableStateFlow(CacheProgress())
    val progress: StateFlow<CacheProgress> = _progress.asStateFlow()

    fun sourceFile(packId: String, sticker: Sticker): File =
        File(context.filesDir, "packs/$packId/${sticker.hash}.${sticker.ext}")

    fun staticFile(hash: String): File = File(staticDir, "$hash.webp")

    fun animatedFile(hash: String): File = File(animatedDir, "$hash.gif")

    fun shareGifFile(hash: String): File = File(shareDir, "$hash.gif")

    /**
     * 取静态预览。优先内存缓存，其次磁盘 webp，最后从原始文件生成并落盘。
     * 任意环节失败返回 null，由界面显示占位。
     */
    suspend fun staticBitmap(
        packId: String,
        sticker: Sticker,
        maxPx: Int = THUMB_MAX_PX,
    ): Bitmap? = withContext(Dispatchers.IO) {
        memoryCache.get(sticker.hash)?.let { return@withContext it }

        decodeGate.withPermit {
            memoryCache.get(sticker.hash)?.let { return@withPermit it }

            val target = staticFile(sticker.hash)
            val bitmap = if (target.isFile && target.length() > 0L) {
                decodeSampled(target, maxPx) ?: generateStatic(packId, sticker, target, maxPx)
            } else {
                generateStatic(packId, sticker, target, maxPx)
            }
            bitmap?.also { memoryCache.put(sticker.hash, it) }
        }
    }

    /** 启动或导入后预生成静图缓存；串行执行，避免抢占解码资源。 */
    suspend fun warmUp(packs: List<StickerPack>) {
        val items = packs.flatMap { pack -> pack.stickers.map { pack.id to it } }
        if (items.isEmpty()) {
            _progress.value = CacheProgress()
            return
        }
        _progress.value = CacheProgress(items.size, 0)
        items.forEachIndexed { index, (packId, sticker) ->
            staticBitmap(packId, sticker)
            _progress.value = CacheProgress(items.size, index + 1)
        }

        // 动画缓存生成较慢，静图完成后在后台低优先级补齐。
        items.filter { it.second.ext == "gif" }.forEach { (packId, sticker) ->
            animatedPreview(packId, sticker)
        }
    }

    override fun onStickersAdded(packId: String, stickers: Collection<Sticker>) {
        scope.launch {
            stickers.forEach { sticker -> staticBitmap(packId, sticker) }
            stickers.filter { it.ext == "gif" }.forEach { sticker ->
                animatedPreview(packId, sticker)
            }
        }
    }

    override fun onStickersRemoved(hashes: Collection<String>) {
        scope.launch(Dispatchers.IO) {
            hashes.forEach { hash ->
                memoryCache.remove(hash)
                staticFile(hash).delete()
                animatedFile(hash).delete()
                shareGifFile(hash).delete()
            }
        }
    }

    /** 生成悬浮窗使用的低质量动画预览；非 GIF 或失败时返回 null。 */
    suspend fun animatedPreview(packId: String, sticker: Sticker): File? =
        withContext(Dispatchers.IO) {
            if (sticker.ext != "gif") return@withContext null
            val target = animatedFile(sticker.hash)
            if (target.isFile && target.length() > 0L) return@withContext target

            val source = sourceFile(packId, sticker)
            if (!source.isFile) return@withContext null

            animatedGate.withPermit {
                if (target.isFile && target.length() > 0L) return@withPermit target

                val decoded = decodeGifFrames(source, ANIM_MAX_PX, ANIM_MAX_FRAMES)
                val bytes = decoded?.let {
                    runCatching {
                        Gif89aEncoder.encode(it.frames, it.delaysCs, loop = true)
                    }.getOrNull()
                }

                if (bytes == null) {
                    // 解码失败时回退为原 GIF，保证悬浮窗仍能显示。
                    runCatching {
                        source.copyTo(target, overwrite = true)
                        target
                    }.getOrNull()
                } else {
                    if (writeBytes(target, bytes)) target else null
                }
            }
        }

    /**
     * 准备用于系统分享的文件：GIF 原样返回，静态图转成单帧 GIF，
     * 动画 WebP / APNG 返回 UnsupportedAnimation。
     */
    suspend fun prepareShareFile(packId: String, sticker: Sticker): ShareFileResult =
        withContext(Dispatchers.IO) {
            val source = sourceFile(packId, sticker)
            if (!source.isFile) return@withContext ShareFileResult.Missing
            if (sticker.ext == "gif") return@withContext ShareFileResult.Ready(source)
            if (isAnimatedNonGif(source, sticker.ext)) {
                return@withContext ShareFileResult.UnsupportedAnimation
            }

            val target = shareGifFile(sticker.hash)
            if (target.isFile && target.length() > 0L) {
                return@withContext ShareFileResult.Ready(target)
            }

            val bitmap = decodeSampled(source, SHARE_MAX_PX)
                ?: return@withContext ShareFileResult.Failed
            val bytes = runCatching { Gif89aEncoder.encodeSingleFrame(bitmap) }.getOrNull()
                ?: return@withContext ShareFileResult.Failed
            if (!writeBytes(target, bytes)) return@withContext ShareFileResult.Failed
            ShareFileResult.Ready(target)
        }

    fun isAnimatedNonGif(file: File, ext: String): Boolean = when (ext.lowercase()) {
        "webp" -> isAnimatedWebp(file)
        "png" -> isApng(file)
        else -> false
    }

    // ---- 内部实现 ----

    private fun generateStatic(
        packId: String,
        sticker: Sticker,
        target: File,
        maxPx: Int,
    ): Bitmap? {
        val source = sourceFile(packId, sticker)
        if (!source.isFile) return null

        val bitmap = decodeSampled(source, maxPx) ?: return null
        saveWebp(bitmap, target)
        return bitmap
    }

    private fun decodeSampled(file: File, maxPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) {
            sample *= 2
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null

        val longest = max(decoded.width, decoded.height)
        if (longest <= maxPx) return decoded

        val scale = maxPx.toFloat() / longest
        val scaledWidth = (decoded.width * scale).toInt().coerceAtLeast(1)
        val scaledHeight = (decoded.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(decoded, scaledWidth, scaledHeight, true)
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    private fun saveWebp(bitmap: Bitmap, target: File) {
        val temp = File(target.parentFile, "${target.name}.tmp")
        try {
            target.parentFile?.mkdirs()
            FileOutputStream(temp).use { output ->
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    Bitmap.CompressFormat.WEBP
                }
                bitmap.compress(format, WEBP_QUALITY, output)
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        } catch (e: Exception) {
            temp.delete()
        }
    }

    private data class GifFrames(
        val frames: List<Bitmap>,
        val delaysCs: List<Int>,
    )

    @Suppress("DEPRECATION")
    private fun decodeGifFrames(file: File, maxPx: Int, maxFrames: Int): GifFrames? {
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        val movie = runCatching { Movie.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
            ?: return null
        val sourceWidth = movie.width()
        val sourceHeight = movie.height()
        if (sourceWidth <= 0 || sourceHeight <= 0) return null

        val scale = min(1f, maxPx.toFloat() / max(sourceWidth, sourceHeight))
        val width = max(1, (sourceWidth * scale).roundToInt())
        val height = max(1, (sourceHeight * scale).roundToInt())
        val duration = movie.duration().coerceAtLeast(0)

        val steps = if (duration <= 0) {
            1
        } else {
            ((duration + ANIM_FRAME_INTERVAL_MS - 1) / ANIM_FRAME_INTERVAL_MS)
                .coerceIn(1, maxFrames)
        }
        val stepMs = if (steps <= 1) 0 else (duration / steps).coerceAtLeast(ANIM_FRAME_INTERVAL_MS)

        val frames = ArrayList<Bitmap>(steps)
        val delays = ArrayList<Int>(steps)
        var time = 0
        repeat(steps) {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(bitmap)
            canvas.scale(width.toFloat() / sourceWidth, height.toFloat() / sourceHeight)
            movie.setTime(time)
            movie.draw(canvas, 0f, 0f)
            frames += bitmap
            delays += ((if (stepMs == 0) 100 else stepMs) / 10).coerceAtLeast(2)
            time += stepMs
        }
        return if (frames.isEmpty()) null else GifFrames(frames, delays)
    }

    private fun writeBytes(target: File, bytes: ByteArray): Boolean {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.tmp")
        return try {
            temp.writeBytes(bytes)
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            target.isFile && target.length() > 0L
        } catch (e: Exception) {
            temp.delete()
            false
        }
    }

    private fun isApng(file: File): Boolean {
        val head = readHead(file, 64 * 1024)
        val actl = indexOf(head, "acTL".toByteArray(Charsets.US_ASCII))
        if (actl < 0) return false
        val idat = indexOf(head, "IDAT".toByteArray(Charsets.US_ASCII))
        return idat < 0 || actl < idat
    }

    private fun isAnimatedWebp(file: File): Boolean {
        val head = readHead(file, 64 * 1024)
        if (head.size < 12) return false
        if (!startsWith(head, 0, "RIFF") || !startsWith(head, 8, "WEBP")) return false

        var offset = 12
        while (offset + 8 <= head.size) {
            val id = String(head, offset, 4, Charsets.US_ASCII)
            val size = readLe32(head, offset + 4).toLong() and 0xFFFFFFFFL
            if (id == "VP8X" && offset + 9 <= head.size) {
                val flags = head[offset + 8].toInt() and 0xFF
                if (flags and 0x02 != 0) return true
            }
            if (id == "ANIM" || id == "ANMF") return true

            val advance = 8L + size + (size and 1L)
            val next = offset + advance
            if (next <= offset || next > Int.MAX_VALUE) return false
            offset = next.toInt()
        }
        return false
    }

    private fun readHead(file: File, limit: Int): ByteArray {
        return try {
            FileInputStream(file).use { input ->
                val buffer = ByteArray(limit)
                var total = 0
                while (total < limit) {
                    val read = input.read(buffer, total, limit - total)
                    if (read < 0) break
                    total += read
                }
                buffer.copyOf(total)
            }
        } catch (e: Exception) {
            ByteArray(0)
        }
    }

    private fun indexOf(data: ByteArray, needle: ByteArray, from: Int = 0): Int {
        if (needle.isEmpty() || data.size < needle.size) return -1
        val last = data.size - needle.size
        for (i in from..last) {
            var match = true
            for (j in needle.indices) {
                if (data[i + j] != needle[j]) {
                    match = false
                    break
                }
            }
            if (match) return i
        }
        return -1
    }

    private fun startsWith(data: ByteArray, offset: Int, text: String): Boolean {
        val bytes = text.toByteArray(Charsets.US_ASCII)
        if (offset + bytes.size > data.size) return false
        for (i in bytes.indices) {
            if (data[offset + i] != bytes[i]) return false
        }
        return true
    }

    private fun readLe32(data: ByteArray, offset: Int): Int {
        if (offset + 4 > data.size) return 0
        return (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)
    }

    companion object {
        private const val THUMB_MAX_PX = 320
        private const val ANIM_MAX_PX = 240
        private const val ANIM_MAX_FRAMES = 40
        private const val ANIM_FRAME_INTERVAL_MS = 80
        private const val SHARE_MAX_PX = 1024
        private const val WEBP_QUALITY = 82
        private const val MEMORY_CACHE_BYTES = 24 * 1024 * 1024
    }
}
