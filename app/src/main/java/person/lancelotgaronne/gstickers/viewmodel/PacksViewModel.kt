package person.lancelotgaronne.gstickers.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import person.lancelotgaronne.gstickers.R
import person.lancelotgaronne.gstickers.data.AddStickersResult
import person.lancelotgaronne.gstickers.data.ArchiveService
import person.lancelotgaronne.gstickers.data.PackRepository
import person.lancelotgaronne.gstickers.data.StickerPack

/** 表情包列表与全局操作的 ViewModel。 */
class PacksViewModel(
    application: Application,
    private val repository: PackRepository,
    private val archiveService: ArchiveService,
) : AndroidViewModel(application) {

    val packs: StateFlow<List<StickerPack>> = repository.packs
    val loading: StateFlow<Boolean> = repository.loading

    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private val _events = Channel<String>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    fun isNameAvailable(name: String, exceptId: String? = null): Boolean =
        repository.isNameAvailable(name, exceptId)

    fun createPack(
        name: String,
        author: String = "",
        onCreated: ((StickerPack) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            runCatching { repository.createPack(name, author) }
                .onSuccess { pack ->
                    _events.send(getApplication<Application>().getString(R.string.message_pack_created, pack.name))
                    onCreated?.invoke(pack)
                }
                .onFailure { postError(it) }
        }
    }

    fun renamePack(packId: String, newName: String) {
        viewModelScope.launch {
            runCatching { repository.renamePack(packId, newName) }
                .onSuccess { pack ->
                    _events.send(getApplication<Application>().getString(R.string.message_pack_renamed, pack.name))
                }
                .onFailure { postError(it) }
        }
    }

    fun deletePacks(packIds: Collection<String>) {
        if (packIds.isEmpty()) return
        viewModelScope.launch {
            runCatching { repository.deletePacks(packIds) }
                .onSuccess {
                    _events.send(
                        getApplication<Application>().getString(R.string.message_packs_deleted, packIds.size),
                    )
                }
                .onFailure { postError(it) }
        }
    }

    fun setCover(packId: String, coverHash: String?) {
        viewModelScope.launch {
            runCatching { repository.setCover(packId, coverHash) }
                .onFailure { postError(it) }
        }
    }

    fun setAuthor(packId: String, author: String) {
        viewModelScope.launch {
            runCatching { repository.setAuthor(packId, author) }
                .onFailure { postError(it) }
        }
    }

    fun addStickers(packId: String?, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _busy.value = getApplication<Application>().getString(R.string.busy_adding)
            try {
                val result = repository.addStickers(packId, uris)
                _events.send(buildAddMessage(result))
            } catch (e: Exception) {
                postError(e)
            } finally {
                _busy.value = null
            }
        }
    }

    fun importArchive(uri: Uri) {
        viewModelScope.launch {
            _busy.value = getApplication<Application>().getString(R.string.busy_importing)
            try {
                val summary = archiveService.importArchive(uri)
                val app = getApplication<Application>()
                _events.send(
                    if (summary.duplicates > 0) {
                        app.getString(
                            R.string.message_imported_dupes,
                            summary.packs,
                            summary.stickers,
                            summary.duplicates,
                        )
                    } else {
                        app.getString(R.string.message_imported, summary.packs, summary.stickers)
                    },
                )
            } catch (e: Exception) {
                postError(e)
            } finally {
                _busy.value = null
            }
        }
    }

    fun exportPacks(packIds: Collection<String>, target: Uri) {
        if (packIds.isEmpty()) return
        viewModelScope.launch {
            _busy.value = getApplication<Application>().getString(R.string.busy_exporting)
            try {
                val count = archiveService.exportPacks(packIds, target)
                _events.send(getApplication<Application>().getString(R.string.message_exported, count))
            } catch (e: Exception) {
                postError(e)
            } finally {
                _busy.value = null
            }
        }
    }

    private fun buildAddMessage(result: AddStickersResult): String {
        val app = getApplication<Application>()
        return when {
            result.added == 0 -> app.getString(R.string.message_no_stickers_added)
            result.duplicates > 0 && result.unsupported > 0 -> app.getString(
                R.string.message_stickers_added_all,
                result.added,
                result.duplicates,
                result.unsupported,
            )

            result.duplicates > 0 -> app.getString(
                R.string.message_stickers_added_skipped,
                result.added,
                result.duplicates,
            )

            result.unsupported > 0 -> app.getString(
                R.string.message_stickers_added_unsupported,
                result.added,
                result.unsupported,
            )

            else -> app.getString(R.string.message_stickers_added, result.added)
        }
    }

    private fun postError(error: Throwable) {
        val app = getApplication<Application>()
        val detail = error.message ?: error.javaClass.simpleName
        _events.trySend(app.getString(R.string.error_generic, detail))
    }
}
