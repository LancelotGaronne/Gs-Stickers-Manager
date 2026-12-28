package person.lancelotgaronne.gstickers.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import person.lancelotgaronne.gstickers.R
import person.lancelotgaronne.gstickers.data.BatchStickerOps
import person.lancelotgaronne.gstickers.data.MoveStickersResult
import person.lancelotgaronne.gstickers.data.PackRepository
import person.lancelotgaronne.gstickers.data.Sticker
import person.lancelotgaronne.gstickers.data.StickerPack

/** 表情包详情页的交互模式。 */
enum class DetailMode {
    BROWSE,
    SELECT,
    BATCH_SORT,
    BATCH_RENAME,
}

/** 单个表情包的管理页 ViewModel，维护未保存的排序与批量操作状态。 */
class PackDetailViewModel(
    application: Application,
    private val repository: PackRepository,
    private val packId: String,
) : AndroidViewModel(application) {

    private val _pack = MutableStateFlow(repository.packById(packId))
    val pack: StateFlow<StickerPack?> = _pack.asStateFlow()

    val packs: StateFlow<List<StickerPack>> = repository.packs

    private val _working = MutableStateFlow(repository.packById(packId)?.stickers.orEmpty())
    val working: StateFlow<List<Sticker>> = _working.asStateFlow()

    private val _dirty = MutableStateFlow(false)
    val dirty: StateFlow<Boolean> = _dirty.asStateFlow()

    private val _mode = MutableStateFlow(DetailMode.BROWSE)
    val mode: StateFlow<DetailMode> = _mode.asStateFlow()

    private val _selected = MutableStateFlow<Set<String>>(emptySet())
    val selected: StateFlow<Set<String>> = _selected.asStateFlow()

    /** 批量排序：按用户点击顺序记录的 hash 列表。 */
    private val _sortOrder = MutableStateFlow<List<String>>(emptyList())
    val sortOrder: StateFlow<List<String>> = _sortOrder.asStateFlow()

    /** 批量改名：hash -> 输入框当前内容。 */
    private val _renameDrafts = MutableStateFlow<Map<String, String>>(emptyMap())
    val renameDrafts: StateFlow<Map<String, String>> = _renameDrafts.asStateFlow()

    /** 批量排序确认后递增，界面据此把列表滚回顶部展示新顺序。 */
    private val _orderRevision = MutableStateFlow(0)
    val orderRevision: StateFlow<Int> = _orderRevision.asStateFlow()

    private val _events = Channel<String>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var savedOrder: List<String> = repository.packById(packId)?.stickers?.map { it.hash }.orEmpty()
    private var packDeleted = false

    init {
        viewModelScope.launch {
            repository.packs.collect { list ->
                val updated = list.firstOrNull { it.id == packId }
                _pack.value = updated
                if (updated == null) {
                    if (!packDeleted && _mode.value != DetailMode.BROWSE) resetModeInternal()
                    return@collect
                }
                if (!_dirty.value) {
                    _working.value = updated.stickers
                    savedOrder = updated.stickers.map { it.hash }
                } else {
                    val valid = updated.stickers.mapTo(HashSet()) { it.hash }
                    val filtered = _working.value.filter { it.hash in valid }
                    if (filtered.size != _working.value.size) _working.value = filtered
                    _sortOrder.value = _sortOrder.value.filter { it in valid }
                    _renameDrafts.value = _renameDrafts.value.filterKeys { it in valid }
                }
            }
        }
    }

    fun isNameAvailable(name: String): Boolean = repository.isNameAvailable(name, exceptId = packId)

    fun isNewPackNameAvailable(name: String): Boolean =
        repository.isNameAvailable(name, exceptId = null)

    fun createPack(
        name: String,
        author: String = "",
        onCreated: (StickerPack) -> Unit = {},
    ) {
        viewModelScope.launch {
            runCatching { repository.createPack(name, author) }
                .onSuccess { pack ->
                    onCreated(pack)
                    _events.trySend(
                        getApplication<Application>().getString(
                            R.string.message_pack_created,
                            pack.name,
                        ),
                    )
                }
                .onFailure { postError(it) }
        }
    }

    fun moveSticker(fromIndex: Int, toIndex: Int) {
        if (_mode.value != DetailMode.BROWSE) return
        val current = _working.value
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val reordered = current.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        _working.value = reordered
        recomputeDirty()
    }

    fun save(onSaved: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.saveStickerOrder(packId, _working.value.map { it.hash }) }
                .onSuccess { saved ->
                    savedOrder = saved.stickers.map { it.hash }
                    _working.value = saved.stickers
                    _dirty.value = false
                    onSaved?.invoke()
                }
                .onFailure { postError(it) }
        }
    }

    fun discardChanges() {
        _working.value = _pack.value?.stickers.orEmpty()
        _dirty.value = false
    }

    // ---- 普通多选（删除 / 移动） ----

    fun enterSelection(hash: String) {
        if (_mode.value == DetailMode.BATCH_SORT || _mode.value == DetailMode.BATCH_RENAME) {
            resetModeInternal()
        }
        _mode.value = DetailMode.SELECT
        _selected.value = setOf(hash)
    }

    fun toggleSelection(hash: String) {
        if (_mode.value != DetailMode.SELECT) {
            enterSelection(hash)
            return
        }
        val next = _selected.value.toMutableSet().apply {
            if (!add(hash)) remove(hash)
        }
        _selected.value = next
        if (next.isEmpty()) exitSelectionInternal()
    }

    fun selectAll() {
        if (_working.value.isEmpty()) return
        if (_mode.value == DetailMode.BATCH_SORT || _mode.value == DetailMode.BATCH_RENAME) {
            resetModeInternal()
        }
        _mode.value = DetailMode.SELECT
        _selected.value = _working.value.mapTo(mutableSetOf()) { it.hash }
    }

    fun exitSelection() = exitSelectionInternal()

    fun deleteSelected() {
        val hashes = _selected.value
        if (hashes.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                flushOrder()
                repository.deleteStickers(packId, hashes)
            }.onSuccess { count ->
                exitSelectionInternal()
                _events.send(getApplication<Application>().getString(R.string.message_stickers_deleted, count))
            }.onFailure { postError(it) }
        }
    }

    fun moveSelected(targetPackId: String) {
        val hashes = _selected.value
        if (hashes.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                flushOrder()
                repository.moveStickers(packId, targetPackId, hashes)
            }.onSuccess { result ->
                exitSelectionInternal()
                _events.send(buildMoveMessage(result))
            }.onFailure { postError(it) }
        }
    }

    // ---- 批量排序 ----

    fun enterBatchSort() {
        if (_working.value.isEmpty()) return
        _selected.value = emptySet()
        _renameDrafts.value = emptyMap()
        _sortOrder.value = emptyList()
        _mode.value = DetailMode.BATCH_SORT
    }

    /** 点击表情 / 复选框：已编号则取消并让后续编号前移，未编号则追加到末尾。 */
    fun toggleSortSelection(hash: String) {
        if (_mode.value != DetailMode.BATCH_SORT) return
        val current = _sortOrder.value
        if (hash in current) {
            _sortOrder.value = current.filterNot { it == hash }
        } else if (_working.value.any { it.hash == hash }) {
            _sortOrder.value = current + hash
        }
    }

    fun cancelBatchSort() {
        if (_mode.value != DetailMode.BATCH_SORT) return
        _mode.value = DetailMode.BROWSE
        _sortOrder.value = emptyList()
    }

    /** 按编号顺序排列并保存；未选中的表情按原顺序排在后面。 */
    fun confirmBatchSort() {
        if (_mode.value != DetailMode.BATCH_SORT) return
        val current = _working.value
        val reordered = BatchStickerOps.reorder(current, _sortOrder.value)
        val changed = reordered.map { it.hash } != current.map { it.hash }
        _mode.value = DetailMode.BROWSE
        _sortOrder.value = emptyList()
        if (!changed) return

        _working.value = reordered
        recomputeDirty()
        _orderRevision.value += 1
        val app = getApplication<Application>()
        save {
            _events.trySend(app.getString(R.string.message_batch_sorted))
        }
    }

    // ---- 批量改名 ----

    fun enterBatchRename() {
        if (_working.value.isEmpty()) return
        _selected.value = emptySet()
        _sortOrder.value = emptyList()
        // 输入框默认为空，原名只作为 placeholder 显示；留空的项确认时跳过改名。
        _renameDrafts.value = emptyMap()
        _mode.value = DetailMode.BATCH_RENAME
    }

    fun updateRenameDraft(hash: String, value: String) {
        if (_mode.value != DetailMode.BATCH_RENAME) return
        val drafts = _renameDrafts.value
        if (drafts[hash] == value) return
        _renameDrafts.value = drafts + (hash to value)
    }

    fun cancelBatchRename() {
        if (_mode.value != DetailMode.BATCH_RENAME) return
        _mode.value = DetailMode.BROWSE
        _renameDrafts.value = emptyMap()
    }

    fun confirmBatchRename() {
        if (_mode.value != DetailMode.BATCH_RENAME) return
        val changes = BatchStickerOps.changedNames(_working.value, _renameDrafts.value)
        if (changes.isEmpty()) {
            cancelBatchRename()
            return
        }
        viewModelScope.launch {
            runCatching { repository.renameStickers(packId, changes) }
                .onSuccess { updated ->
                    val byHash = updated.stickers.associateBy { it.hash }
                    _working.value = _working.value.map { sticker ->
                        byHash[sticker.hash] ?: sticker
                    }
                    _pack.value = updated
                    _renameDrafts.value = emptyMap()
                    _mode.value = DetailMode.BROWSE
                    recomputeDirty()
                    _events.trySend(
                        getApplication<Application>().getString(
                            R.string.message_batch_renamed,
                            changes.size,
                        ),
                    )
                }
                .onFailure { postError(it) }
        }
    }

    // ---- 单包操作 ----

    fun setCover(coverHash: String?) {
        viewModelScope.launch {
            runCatching { repository.setCover(packId, coverHash) }
                .onFailure { postError(it) }
        }
    }

    fun setAuthor(author: String, onSaved: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.setAuthor(packId, author) }
                .onSuccess { onSaved?.invoke() }
                .onFailure { postError(it) }
        }
    }

    fun rename(newName: String, onRenamed: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.renamePack(packId, newName) }
                .onSuccess { pack ->
                    onRenamed?.invoke()
                    _events.send(
                        getApplication<Application>().getString(R.string.message_pack_renamed, pack.name),
                    )
                }
                .onFailure { postError(it) }
        }
    }

    fun deletePack(onDeleted: () -> Unit) {
        viewModelScope.launch {
            runCatching { repository.deletePack(packId) }
                .onSuccess {
                    packDeleted = true
                    onDeleted()
                }
                .onFailure { postError(it) }
        }
    }

    // ---- 内部实现 ----

    private suspend fun flushOrder() {
        if (!_dirty.value) return
        val saved = repository.saveStickerOrder(packId, _working.value.map { it.hash })
        savedOrder = saved.stickers.map { it.hash }
        _working.value = saved.stickers
        _dirty.value = false
    }

    private fun recomputeDirty() {
        _dirty.value = _working.value.map { it.hash } != savedOrder
    }

    private fun exitSelectionInternal() {
        if (_mode.value == DetailMode.SELECT) _mode.value = DetailMode.BROWSE
        _selected.value = emptySet()
    }

    private fun resetModeInternal() {
        _mode.value = DetailMode.BROWSE
        _selected.value = emptySet()
        _sortOrder.value = emptyList()
        _renameDrafts.value = emptyMap()
    }

    private fun buildMoveMessage(result: MoveStickersResult): String {
        val app = getApplication<Application>()
        return if (result.duplicates > 0) {
            app.getString(R.string.message_moved_dupes, result.moved, result.duplicates)
        } else {
            app.getString(R.string.message_stickers_moved, result.moved)
        }
    }

    private fun postError(error: Throwable) {
        val app = getApplication<Application>()
        val detail = error.message ?: error.javaClass.simpleName
        _events.trySend(app.getString(R.string.error_generic, detail))
    }
}
