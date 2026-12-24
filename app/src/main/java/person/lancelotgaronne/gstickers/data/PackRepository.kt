package person.lancelotgaronne.gstickers.data

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale

/** 添加表情的结果。 */
data class AddStickersResult(
    val pack: StickerPack,
    val added: Int,
    val duplicates: Int,
    val unsupported: Int,
)

/** 批量移动的结果。 */
data class MoveStickersResult(
    val moved: Int,
    val duplicates: Int,
)

/** 导入 zip 后的统计。 */
data class ImportSummary(
    val packs: Int,
    val stickers: Int,
    val duplicates: Int,
)

/** 由压缩包解析出的待导入表情包。 */
data class ImportedPackData(
    val name: String,
    val author: String,
    val stickers: List<PendingImport>,
    val coverHash: String? = null,
)

/** 缓存层监听器，由 StickerCaches 实现。 */
interface StickerCacheInvalidator {
    fun onStickersAdded(packId: String, stickers: Collection<Sticker>)
    fun onStickersRemoved(hashes: Collection<String>)
}

/**
 * 表情包数据的唯一入口。
 *
 * 所有写操作串行执行；磁盘 manifest 是事实来源，数据库只保存索引副本。
 */
class PackRepository(context: Context) {

    private val appContext = context.applicationContext
    private val store = StickerStore(appContext)
    private val database = PackDatabase(appContext)
    private val mutex = Mutex()

    private val _packs = MutableStateFlow<List<StickerPack>>(emptyList())
    val packs: StateFlow<List<StickerPack>> = _packs.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    var cacheInvalidator: StickerCacheInvalidator? = null

    val packsDir: java.io.File get() = store.packsDir

    fun packDir(packId: String): java.io.File = store.packDir(packId)

    fun stickerFile(packId: String, sticker: Sticker): java.io.File =
        store.stickerFile(packId, sticker)

    fun packById(id: String?): StickerPack? = _packs.value.firstOrNull { it.id == id }

    fun isNameAvailable(name: String, exceptId: String? = null): Boolean {
        val normalized = name.trim()
        return normalized.isNotEmpty() && _packs.value.none {
            it.id != exceptId && it.name.equals(normalized, ignoreCase = false)
        }
    }

    /** 重新扫描磁盘并刷新索引，启动与异常恢复时调用。 */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                reloadLocked()
            } finally {
                _loading.value = false
            }
        }
    }

    suspend fun createPack(name: String, author: String = LOCAL_AUTHOR): StickerPack =
        withContext(Dispatchers.IO) {
            mutex.withLock { createPackLocked(name, author) }
        }

    suspend fun renamePack(packId: String, newName: String): StickerPack =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val pack = requirePackLocked(packId)
                val normalized = newName.trim()
                require(normalized.isNotEmpty()) { "表情包名称不能为空" }
                require(isNameAvailableLocked(normalized, exceptId = packId)) { "表情包名称已存在" }
                if (normalized == pack.name) return@withLock pack

                val updated = pack.copy(name = normalized, updatedAt = System.currentTimeMillis())
                persistLocked(updated)
                reloadLocked()
                updated
            }
        }

    /** 修改作者名；空字符串表示未填写。 */
    suspend fun setAuthor(packId: String, author: String): StickerPack =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val pack = requirePackLocked(packId)
                val normalized = author.trim()
                if (pack.author == normalized) return@withLock pack

                val updated = pack.copy(author = normalized, updatedAt = System.currentTimeMillis())
                persistLocked(updated)
                reloadLocked()
                updated
            }
        }

    /** coverHash 为 null 时恢复默认字母头像。 */
    suspend fun setCover(packId: String, coverHash: String?): StickerPack =        withContext(Dispatchers.IO) {
            mutex.withLock {
                val pack = requirePackLocked(packId)
                val validated = coverHash?.takeIf { hash -> pack.stickers.any { it.hash == hash } }
                if (validated == pack.coverHash) return@withLock pack

                val updated = pack.copy(coverHash = validated, updatedAt = System.currentTimeMillis())
                persistLocked(updated)
                reloadLocked()
                updated
            }
        }

    suspend fun deletePack(packId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            deletePacksLocked(listOf(packId))
        }
    }

    suspend fun deletePacks(packIds: Collection<String>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            deletePacksLocked(packIds)
        }
    }

    /** 添加若干 SAF Uri；packId 为 null 时自动放入「未分类」。 */
    suspend fun addStickers(packId: String?, uris: List<Uri>): AddStickersResult =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val target = packId?.let { requirePackLocked(it) } ?: ensureUncategorizedLocked()
                val resolver = appContext.contentResolver
                val installed = mutableListOf<Sticker>()
                var duplicates = 0
                var unsupported = 0

                val existingHashes = target.stickers.mapTo(mutableSetOf()) { it.hash }
                uris.forEach { uri ->
                    val pending = try {
                        store.pendingFromUri(resolver, uri)
                    } catch (e: Exception) {
                        Log.w(TAG, "读取 $uri 失败", e)
                        null
                    }
                    when {
                        pending == null -> unsupported++
                        pending.hash in existingHashes -> {
                            duplicates++
                            store.discard(pending)
                        }

                        else -> {
                            val sticker = store.install(target.id, pending)
                            installed += sticker
                            existingHashes += sticker.hash
                        }
                    }
                }

                if (installed.isEmpty()) {
                    return@withLock AddStickersResult(target, 0, duplicates, unsupported)
                }

                val updated = target.copy(
                    stickers = target.stickers + installed,
                    updatedAt = System.currentTimeMillis(),
                )
                persistLocked(updated)
                reloadLocked()
                cacheInvalidator?.onStickersAdded(target.id, installed)
                AddStickersResult(updated, installed.size, duplicates, unsupported)
            }
        }

    suspend fun deleteStickers(packId: String, hashes: Set<String>): Int =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val pack = requirePackLocked(packId)
                val removed = pack.stickers.filter { it.hash in hashes }
                if (removed.isEmpty()) return@withLock 0

                removed.forEach { store.deleteStickerFile(packId, it) }
                val remaining = pack.stickers - removed.toSet()
                val cover = pack.coverHash?.takeUnless { hash -> removed.any { it.hash == hash } }
                val updated = pack.copy(
                    stickers = remaining,
                    coverHash = cover,
                    updatedAt = System.currentTimeMillis(),
                )
                persistLocked(updated)
                reloadLocked()
                cacheInvalidator?.onStickersRemoved(removed.map { it.hash })
                removed.size
            }
        }

    /** 把表情移动到另一个包；目标包已有同内容表情时视为重复并删除源文件。 */
    suspend fun moveStickers(fromPackId: String, toPackId: String, hashes: Set<String>): MoveStickersResult =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                require(fromPackId != toPackId) { "不能移动到当前表情包" }
                val from = requirePackLocked(fromPackId)
                val to = requirePackLocked(toPackId)
                val moving = from.stickers.filter { it.hash in hashes }
                if (moving.isEmpty()) return@withLock MoveStickersResult(0, 0)

                val targetHashes = to.stickers.mapTo(mutableSetOf()) { it.hash }
                val addedToTarget = mutableListOf<Sticker>()
                val removedFromSource = mutableListOf<Sticker>()
                var duplicates = 0

                moving.forEach { sticker ->
                    if (sticker.hash in targetHashes) {
                        store.deleteStickerFile(fromPackId, sticker)
                        removedFromSource += sticker
                        duplicates++
                        return@forEach
                    }

                    val source = store.stickerFile(fromPackId, sticker)
                    val destination = java.io.File(store.packDir(toPackId), "${sticker.hash}.${sticker.ext}")
                    if (!source.renameTo(destination)) {
                        source.copyTo(destination, overwrite = true)
                        source.delete()
                    }
                    targetHashes += sticker.hash
                    addedToTarget += sticker
                    removedFromSource += sticker
                }

                val now = System.currentTimeMillis()
                val updatedTo = to.copy(stickers = to.stickers + addedToTarget, updatedAt = now)
                val updatedFrom = from.copy(
                    stickers = from.stickers - removedFromSource.toSet(),
                    coverHash = from.coverHash?.takeUnless { hash -> removedFromSource.any { it.hash == hash } },
                    updatedAt = now,
                )
                persistLocked(updatedFrom)
                persistLocked(updatedTo)
                reloadLocked()
                MoveStickersResult(addedToTarget.size, duplicates)
            }
        }

    /** 批量修改表情名称；空名称会被忽略，保持原名。 */
    suspend fun renameStickers(packId: String, names: Map<String, String>): StickerPack =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val pack = requirePackLocked(packId)
                if (names.isEmpty()) return@withLock pack
                var changed = false
                val updatedStickers = pack.stickers.map { sticker ->
                    val raw = names[sticker.hash] ?: return@map sticker
                    val normalized = raw.trim()
                    if (normalized.isEmpty() || normalized == sticker.name) {
                        sticker
                    } else {
                        changed = true
                        sticker.copy(name = normalized)
                    }
                }
                if (!changed) return@withLock pack

                val updated = pack.copy(
                    stickers = updatedStickers,
                    updatedAt = System.currentTimeMillis(),
                )
                persistLocked(updated)
                reloadLocked()
                updated
            }
        }

    /** 保存包内表情顺序（拖拽排序后调用）。 */
    suspend fun saveStickerOrder(packId: String, orderedHashes: List<String>): StickerPack =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val pack = requirePackLocked(packId)
                val byHash = pack.stickers.associateBy { it.hash }
                val ordered = orderedHashes.mapNotNull { byHash[it] }
                val missing = pack.stickers.filter { it.hash !in orderedHashes }
                val updated = pack.copy(
                    stickers = ordered + missing,
                    updatedAt = System.currentTimeMillis(),
                )
                persistLocked(updated)
                reloadLocked()
                updated
            }
        }

    /**
     * 导入压缩包解析出的表情包。名称冲突时自动追加序号，已存在的表情按内容去重。
     */
    suspend fun importPacks(parsed: List<ImportedPackData>): ImportSummary = withContext(Dispatchers.IO) {
        mutex.withLock {
            var packCount = 0
            var stickerCount = 0
            var duplicates = 0

            parsed.forEach { data ->
                if (data.stickers.isEmpty()) return@forEach

                val id = StickerNaming.newPackId()
                val now = System.currentTimeMillis()
                val name = nextAvailableNameLocked(data.name.ifBlank { "导入的表情包" })
                var pack = StickerPack(
                    id = id,
                    name = name,
                    author = data.author.trim(),
                    coverHash = null,
                    createdAt = now,
                    updatedAt = now,
                )
                store.createPackDir(id)

                data.stickers.forEach { pending ->
                    if (pack.stickers.any { it.hash == pending.hash }) {
                        duplicates++
                        store.discard(pending)
                        return@forEach
                    }
                    val sticker = store.install(id, pending)
                    pack = pack.copy(stickers = pack.stickers + sticker)
                }

                if (pack.stickers.isEmpty()) {
                    store.deletePackDir(id)
                    return@forEach
                }

                pack = pack.copy(
                    coverHash = data.coverHash?.takeIf { hash -> pack.stickers.any { it.hash == hash } },
                )
                persistLocked(pack)
                packCount++
                stickerCount += pack.stickers.size
                cacheInvalidator?.onStickersAdded(id, pack.stickers)
            }

            reloadLocked()
            ImportSummary(packCount, stickerCount, duplicates)
        }
    }

    // ---- 内部实现 ----

    private suspend fun createPackLocked(name: String, author: String): StickerPack {
        val normalized = name.trim()
        require(normalized.isNotEmpty()) { "表情包名称不能为空" }
        require(isNameAvailableLocked(normalized, exceptId = null)) { "表情包名称已存在" }

        val now = System.currentTimeMillis()
        val pack = StickerPack(
            id = StickerNaming.newPackId(),
            name = normalized,
            author = author.trim().ifBlank { LOCAL_AUTHOR },
            createdAt = now,
            updatedAt = now,
        )
        store.createPackDir(pack.id)
        persistLocked(pack)
        reloadLocked()
        return pack
    }

    private suspend fun ensureUncategorizedLocked(): StickerPack {
        _packs.value.firstOrNull { it.name == UNCATEGORIZED_NAME }?.let { return it }
        return createPackLocked(UNCATEGORIZED_NAME, LOCAL_AUTHOR)
    }

    private fun deletePacksLocked(packIds: Collection<String>) {
        val removedHashes = mutableListOf<String>()
        packIds.forEach { packId ->
            val pack = _packs.value.firstOrNull { it.id == packId } ?: return@forEach
            removedHashes += pack.stickers.map { it.hash }
            store.deletePackDir(packId)
            database.delete(packId)
        }
        reloadLocked()
        if (removedHashes.isNotEmpty()) cacheInvalidator?.onStickersRemoved(removedHashes)
    }

    private fun persistLocked(pack: StickerPack) {
        store.writeManifest(pack)
        database.upsert(pack.toRecord())
    }

    private fun reloadLocked() {
        val packs = store.readPacks()
            .sortedWith(compareBy({ it.createdAt }, { it.name.lowercase(Locale.ROOT) }))
        database.replaceAll(packs.map { it.toRecord() })
        _packs.value = packs
    }

    private fun isNameAvailableLocked(name: String, exceptId: String?): Boolean =
        _packs.value.none { it.id != exceptId && it.name.equals(name, ignoreCase = false) }

    private fun nextAvailableNameLocked(base: String): String {
        if (isNameAvailableLocked(base, null)) return base
        var index = 2
        while (true) {
            val candidate = "$base（$index）"
            if (isNameAvailableLocked(candidate, null)) return candidate
            index++
        }
    }

    private fun requirePackLocked(packId: String): StickerPack =
        _packs.value.firstOrNull { it.id == packId }
            ?: throw IllegalStateException("表情包不存在：$packId")

    private fun StickerPack.toRecord(): PackRecord = PackRecord(
        id = id,
        name = name,
        author = author,
        coverHash = coverHash,
        stickerCount = stickers.size,
        sortIndex = 0,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    companion object {
        const val UNCATEGORIZED_NAME = "未分类"
        const val LOCAL_AUTHOR = "本地"
        private const val TAG = "PackRepository"
    }
}
