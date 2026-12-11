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
import person.lancelotgaronne.gstickers.data.MoveStickersResult
import person.lancelotgaronne.gstickers.data.PackRepository
import person.lancelotgaronne.gstickers.data.Sticker
import person.lancelotgaronne.gstickers.data.StickerPack

/** 单个表情包的管理页 ViewModel，维护未保存的排序与批量选择状态。 */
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

    private val _selectionMode = MutableStateFlow(false)
    val selectionMode: StateFlow<Boolean> = _selectionMode.asStateFlow()

    private val _selected = MutableStateFlow<Set<String>>(emptySet())
    val selected: StateFlow<Set<String>> = _selected.asStateFlow()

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
                    if (!packDeleted && _selectionMode.value) exitSelectionInternal()
                    return@collect
                }
                if (!_dirty.value) {
                    _working.value = updated.stickers
                    savedOrder = updated.stickers.map { it.hash }
                } else {
                    val valid = updated.stickers.mapTo(HashSet()) { it.hash }
                    val filtered = _working.value.filter { it.hash in valid }
                    if (filtered.size != _working.value.size) _working.value = filtered
                }
            }
        }
    }

    fun isNameAvailable(name: String): Boolean = repository.isNameAvailable(name, exceptId = packId)

    fun moveSticker(fromIndex: Int, toIndex: Int) {        val current = _working.value
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val reordered = current.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        _working.value = reordered
        recomputeDirty()
    }

    fun save(onSaved: (() -> Unit)? = null) {        viewModelScope.launch {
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

    fun enterSelection(hash: String) {        _selectionMode.value = true
        _selected.value = setOf(hash)
    }

    fun toggleSelection(hash: String) {
        if (!_selectionMode.value) {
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
        _selectionMode.value = true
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
        _selectionMode.value = false
        _selected.value = emptySet()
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
