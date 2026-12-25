package person.lancelotgaronne.gstickers.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import java.io.FileOutputStream
import kotlin.math.max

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
    data object Failed : ShareFileResult
}

/**
 * 缓存管理。
 *
 * - 预览缓存：webp（最长边 320px，质量 82），仅用于列表 / 悬浮窗缩略图；
 * - 分享缓存：`cache/temp/share/v2/<hash>.gif`，内容是非 GIF 原始文件的完整拷贝，
 *   仅扩展名改为 `.gif` 供 QQ / TIM / 微信识别；原始文件保持原格式不变；
 * - GIF 表情分享时直接发送原文件，不经过任何缓存。
 *
 * 缓存放在 cache/temp 下，系统清理后下次访问会自动重建。
 */
class StickerCaches(
    private val context: Context,
    private val scope: CoroutineScope,
) : StickerCacheInvalidator {

    private val staticDir = File(context.cacheDir, "temp/thumb/v1").apply { mkdirs() }
    private val shareDir = File(context.cacheDir, "temp/share/v2").apply { mkdirs() }

    private val memoryCache = object : LruCache<String, Bitmap>(MEMORY_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val decodeGate = Semaphore(2)

    private val _progress = MutableStateFlow(CacheProgress())
    val progress: StateFlow<CacheProgress> = _progress.asStateFlow()

    init {
        // 清理已废弃的动画预览缓存与旧版转码分享缓存，避免占用空间或被误用。
        File(context.cacheDir, "temp/anim").deleteRecursively()
        File(context.cacheDir, "temp/share/v1").deleteRecursively()
    }

    fun sourceFile(packId: String, sticker: Sticker): File =
        File(context.filesDir, "packs/$packId/${sticker.hash}.${sticker.ext}")

    fun staticFile(hash: String): File = File(staticDir, "$hash.webp")

    /** 非 GIF 表情分享用副本：内容为原文件字节，仅扩展名改为 .gif。 */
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
    }

    override fun onStickersAdded(packId: String, stickers: Collection<Sticker>) {
        scope.launch {
            stickers.forEach { sticker -> staticBitmap(packId, sticker) }
        }
    }

    override fun onStickersRemoved(hashes: Collection<String>) {
        scope.launch(Dispatchers.IO) {
            hashes.forEach { hash ->
                memoryCache.remove(hash)
                staticFile(hash).delete()
                shareGifFile(hash).delete()
            }
        }
    }

    /**
     * 准备用于系统分享的文件：
     * - GIF 原文件直接返回；
     * - 非 GIF 返回扩展名为 `.gif` 的原文件副本（字节内容不变）。
     */
    suspend fun prepareShareFile(packId: String, sticker: Sticker): ShareFileResult =
        withContext(Dispatchers.IO) {
            val source = sourceFile(packId, sticker)
            if (!source.isFile) return@withContext ShareFileResult.Missing
            if (sticker.ext.equals("gif", ignoreCase = true)) {
                return@withContext ShareFileResult.Ready(source)
            }

            val target = shareGifFile(sticker.hash)
            if (target.isFile && target.length() > 0L && target.length() == source.length()) {
                return@withContext ShareFileResult.Ready(target)
            }

            if (copyAsGif(source, target)) ShareFileResult.Ready(target) else ShareFileResult.Failed
        }

    // ---- 内部实现 ----

    private fun copyAsGif(source: File, target: File): Boolean {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.tmp")
        return try {
            temp.delete()
            source.inputStream().use { input ->
                FileOutputStream(temp).use { output -> input.copyTo(output) }
            }
            if (temp.length() <= 0L) {
                temp.delete()
                return false
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            target.isFile && target.length() == source.length()
        } catch (e: Exception) {
            temp.delete()
            false
        }
    }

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

    companion object {
        private const val THUMB_MAX_PX = 320
        private const val WEBP_QUALITY = 82
        private const val MEMORY_CACHE_BYTES = 24 * 1024 * 1024
    }
}
