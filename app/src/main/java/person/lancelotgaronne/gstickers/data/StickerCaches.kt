package person.lancelotgaronne.gstickers.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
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
 * 所有缓存放在一个可整体失效的代际根目录下：
 * - 预览：`sticker-v3/thumb/<hash>.webp`（最长边 320px、质量 82），仅用于列表/悬浮窗；
 * - 分享：`sticker-v3/share/<hash>.gif`，非 GIF 原图经 ImageKodec 转成真正 GIF 后的缓存；
 * - 真实 GIF 原文件直接发送，不生成分享缓存。
 *
 * 启动时清理其他 `sticker-v*` 代际目录；旧版的 temp/thumb、temp/share、temp/anim
 * 仅做临时兼容清理，后续版本可以删除该段代码。
 */
class StickerCaches(
    private val context: Context,
    private val scope: CoroutineScope,
) : StickerCacheInvalidator {

    private val tempDir = File(context.cacheDir, "temp")
    private val cacheRoot = File(tempDir, CACHE_GENERATION)
    private val staticDir = File(cacheRoot, "thumb").apply { mkdirs() }
    private val shareDir = File(cacheRoot, "share").apply { mkdirs() }

    private val memoryCache = object : LruCache<String, Bitmap>(MEMORY_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val decodeGate = Semaphore(2)
    private val shareGate = Semaphore(1)
    private val hashLocks = Array(HASH_LOCK_COUNT) { Mutex() }

    private val _progress = MutableStateFlow(CacheProgress())
    val progress: StateFlow<CacheProgress> = _progress.asStateFlow()

    /** 启动清理任务；测试可 join 等待完成。 */
    internal val cleanupJob: Job = scope.launch(Dispatchers.IO) { cleanupOldCaches() }

    fun sourceFile(packId: String, sticker: Sticker): File =
        File(context.filesDir, "packs/$packId/${sticker.hash}.${sticker.ext}")

    /** 当前应用缓存目录占用的总字节数（含预览 / 分享缓存与导入临时文件）。 */
    fun cacheSizeBytes(): Long = runCatching {
        context.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }.getOrDefault(0L)

    /** 清空磁盘缓存与内存预览缓存；原始表情文件不受影响。 */
    suspend fun clearCaches() = withContext(Dispatchers.IO) {
        memoryCache.evictAll()
        context.cacheDir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
        staticDir.mkdirs()
        shareDir.mkdirs()
    }

    fun staticFile(hash: String): File = File(staticDir, "$hash.webp")

    /** 非 GIF 表情转换后的真实 GIF 分享缓存。 */
    fun shareGifFile(hash: String): File = File(shareDir, "$hash.gif")

    /**
     * 取静态预览。优先内存缓存，其次磁盘 webp，最后从原始文件生成并落盘。
     * 任意环节失败返回 null，由界面显示占位。
     */
    suspend fun staticBitmap(
        packId: String,
        sticker: Sticker,
        maxPx: Int = StickerImageCodec.THUMB_MAX_PX,
    ): Bitmap? = withContext(Dispatchers.IO) {
        memoryCache.get(sticker.hash)?.let { return@withContext it }

        val target = staticFile(sticker.hash)
        decodeCachedStatic(target, maxPx)?.let {
            memoryCache.put(sticker.hash, it)
            return@withContext it
        }

        lockFor(sticker.hash).withLock {
            memoryCache.get(sticker.hash)?.let { return@withLock it }
            decodeCachedStatic(target, maxPx)?.let {
                memoryCache.put(sticker.hash, it)
                return@withLock it
            }
            decodeGate.withPermit {
                val generated = generateStatic(packId, sticker, target, maxPx)
                if (generated != null) memoryCache.put(sticker.hash, generated)
                generated
            }
        }
    }

    /** 启动时补齐预览缓存；非 GIF 分享缓存随后在后台补齐，分享时仍会按需兜底。 */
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
        scope.launch {
            items.forEach { (packId, sticker) ->
                if (!sticker.ext.equals("gif", ignoreCase = true)) {
                    prepareShareFile(packId, sticker)
                }
            }
        }
    }

    override fun onStickersAdded(packId: String, stickers: Collection<Sticker>) {
        scope.launch {
            // 先保证界面预览可用，再生成可能较慢的分享 GIF 缓存。
            stickers.forEach { sticker -> staticBitmap(packId, sticker) }
            stickers.forEach { sticker ->
                if (!sticker.ext.equals("gif", ignoreCase = true)) {
                    prepareShareFile(packId, sticker)
                }
            }
        }
    }

    override fun onStickersRemoved(hashes: Collection<String>) {
        scope.launch(Dispatchers.IO) {
            hashes.forEach { hash ->
                lockFor(hash).withLock {
                    memoryCache.remove(hash)
                    staticFile(hash).delete()
                    shareGifFile(hash).delete()
                }
            }
        }
    }

    /**
     * 准备用于系统分享的文件：
     * - 真实 GIF 原文件直接返回；
     * - 非 GIF 返回 ImageKodec 转成的真实 GIF 缓存；
     * - 缓存缺失时生成一次，之后复用。
     */
    suspend fun prepareShareFile(packId: String, sticker: Sticker): ShareFileResult =
        withContext(Dispatchers.IO) {
            val source = sourceFile(packId, sticker)
            if (!source.isFile) return@withContext ShareFileResult.Missing
            if (StickerImageCodec.isGifFile(source)) {
                return@withContext ShareFileResult.Ready(source)
            }

            val target = shareGifFile(sticker.hash)
            if (isValidGifCache(target)) return@withContext ShareFileResult.Ready(target)

            lockFor(sticker.hash).withLock {
                if (!source.isFile) return@withLock ShareFileResult.Missing
                if (StickerImageCodec.isGifFile(source)) {
                    return@withLock ShareFileResult.Ready(source)
                }
                if (isValidGifCache(target)) return@withLock ShareFileResult.Ready(target)

                val bytes = shareGate.withPermit {
                    StickerImageCodec.convertToGif(source)
                } ?: return@withLock ShareFileResult.Failed

                if (writeAtomically(target, bytes) && isValidGifCache(target)) {
                    ShareFileResult.Ready(target)
                } else {
                    ShareFileResult.Failed
                }
            }
        }

    // ---- 内部实现 ----

    private fun cleanupOldCaches() {
        runCatching {
            // 清理其他代际目录；以后升级缓存结构只需改 CACHE_GENERATION。
            tempDir.listFiles()?.forEach { child ->
                if (child.isDirectory &&
                    child.name.startsWith(CACHE_PREFIX) &&
                    child.name != CACHE_GENERATION
                ) {
                    child.deleteRecursively()
                }
            }
            // 临时兼容清理：0.0.5.2 及更早版本的缓存目录，后续版本可移除。
            LEGACY_CACHE_DIRS.forEach { File(tempDir, it).deleteRecursively() }
        }.onFailure { Log.w(TAG, "清理旧缓存失败", it) }
    }

    private fun lockFor(hash: String): Mutex =
        hashLocks[(hash.hashCode() and Int.MAX_VALUE) % hashLocks.size]

    private fun generateStatic(
        packId: String,
        sticker: Sticker,
        target: File,
        maxPx: Int,
    ): Bitmap? {
        val source = sourceFile(packId, sticker)
        if (!source.isFile) return null
        val bytes = StickerImageCodec.generatePreview(source) ?: return null
        writeAtomically(target, bytes)
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        return scaleDown(decoded, maxPx)
    }

    private fun decodeCachedStatic(file: File, maxPx: Int): Bitmap? {
        if (!StickerImageCodec.isWebpFile(file)) return null
        return decodeSampled(file, maxPx)
    }

    private fun isValidGifCache(file: File): Boolean =
        file.isFile && file.length() > 6L && StickerImageCodec.isGifFile(file)

    private fun writeAtomically(target: File, bytes: ByteArray): Boolean {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.tmp")
        return try {
            temp.delete()
            FileOutputStream(temp).use { output -> output.write(bytes) }
            if (temp.length() <= 0L) {
                temp.delete()
                return false
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            target.isFile && target.length() == bytes.size.toLong()
        } catch (e: Exception) {
            temp.delete()
            Log.w(TAG, "写入缓存失败：${target.name}", e)
            false
        }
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
        return scaleDown(decoded, maxPx)
    }

    private fun scaleDown(bitmap: Bitmap, maxPx: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxPx) return bitmap
        val scale = maxPx.toFloat() / longest
        val scaledWidth = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val scaledHeight = (bitmap.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, scaledWidth, scaledHeight, true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    companion object {
        private const val TAG = "StickerCaches"
        private const val CACHE_PREFIX = "sticker-v"
        private const val CACHE_GENERATION = "sticker-v3"
        private const val HASH_LOCK_COUNT = 32
        private const val MEMORY_CACHE_BYTES = 24 * 1024 * 1024

        /** 旧版目录，保留一两个版本后可从代码中删除。 */
        private val LEGACY_CACHE_DIRS = listOf("thumb", "share", "anim")
    }
}
