package app.keepsake.gallery.ui.component.encrypted

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.R
import app.keepsake.gallery.data.encrypted.EncryptedFolderAccess
import app.keepsake.gallery.data.encrypted.EncryptedFolderLockedException
import app.keepsake.gallery.data.encrypted.EncryptedFolderSession
import app.keepsake.gallery.data.encrypted.EncryptedItem
import app.keepsake.gallery.data.encrypted.EncryptedMediaUri
import app.keepsake.gallery.data.repository.EncryptedBatchProgress
import app.keepsake.gallery.data.repository.EncryptedBatchResult
import app.keepsake.gallery.data.repository.EncryptedItemRepository
import app.keepsake.gallery.data.repository.InvalidNameException
import app.keepsake.gallery.data.repository.LeftoverOriginal
import app.keepsake.gallery.data.repository.LibraryBusyException
import app.keepsake.gallery.data.repository.NotMoved
import app.keepsake.gallery.data.repository.ReservedNameException
import app.keepsake.gallery.ui.component.viewer.ViewerItem
import app.keepsake.gallery.ui.component.viewer.ViewerMediaList
import app.keepsake.gallery.utils.AppStrings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Project: Keepsake
 * File: EncryptedFoldersViewModel
 *
 * The Encrypted folders screen while it is open: the folder in view, what is selected, and the
 * moves in and out. The files themselves belong to [EncryptedItemRepository], whose moves run on
 * when this screen is left. The folder path and the selection live only in memory and are
 * forgotten when the folders lock.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@HiltViewModel
class EncryptedFoldersViewModel @Inject constructor(
    private val repository: EncryptedItemRepository,
    private val session: EncryptedFolderSession,
    private val access: EncryptedFolderAccess,
    private val requestHolder: EncryptRequestHolder,
    private val strings: AppStrings
) : ViewModel() {

    /** What the screen shows of one folder. [folderPath] is empty at the top. */
    data class View(val folderPath: String, val contents: EncryptedFolderContents<EncryptedItem>)

    /** The outcome of a move that needs more room than a snackbar. */
    data class Report(val summary: String, val notMoved: List<NotMoved>, val readableCopies: Int)

    // this screen's own request, so leaving it can't drop a newer one
    private val requestAtStart = requestHolder.request.value

    private val requestedPath = MutableStateFlow("")

    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedIds: StateFlow<Set<String>> = _selectedIds.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _report = MutableStateFlow<Report?>(null)
    val report: StateFlow<Report?> = _report.asStateFlow()

    val progress: StateFlow<EncryptedBatchProgress?> = repository.progress
    val unreadableCount: StateFlow<Int> = repository.unreadableCount
    val leftoverOriginals: StateFlow<List<LeftoverOriginal>> = repository.leftoverOriginals
    val encryptRequest: StateFlow<EncryptRequest?> = requestHolder.request

    /** Null until the first folder view is worked out. */
    val view: StateFlow<View?> = combine(repository.items, requestedPath) { items, requested ->
        val path = EncryptedFolderContents.nearestExisting(requested, items.map { it.metadata.folder })
        View(
            path,
            EncryptedFolderContents.of(
                items, path,
                folderOf = { it.metadata.folder },
                timeOf = { it.metadata.modifiedTime },
                nameOf = { it.metadata.name }
            )
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Every folder there is, for choosing one. */
    val folderPaths: StateFlow<List<String>> = repository.items.map { items ->
        EncryptedFolderContents.allFolders(items.map { it.metadata.folder })
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            session.isOpen.collect { isOpen ->
                if (!isOpen) {
                    requestedPath.value = ""
                    _selectedIds.value = emptySet()
                    // it names files
                    _report.value = null
                }
            }
        }
        viewModelScope.launch {
            repository.items.collect { items ->
                val ids = items.mapTo(HashSet()) { it.id }
                _selectedIds.update { selected -> if (ids.containsAll(selected)) selected else selected intersect ids }
            }
        }
    }

    override fun onCleared() {
        requestHolder.clear(requestAtStart)
    }

    // ====== folders and selection ======

    fun openFolder(path: String) {
        requestedPath.value = path
        clearSelection()
    }

    /** False at the top, where back leaves the screen. */
    fun openParentFolder(): Boolean {
        val path = view.value?.folderPath.orEmpty()
        if (path.isEmpty()) return false
        openFolder(EncryptedFolderContents.parentOf(path))
        return true
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    fun setSelected(ids: Collection<String>, isSelected: Boolean) {
        _selectedIds.update { if (isSelected) it + ids else it - ids.toSet() }
    }

    fun replaceSelection(ids: Set<String>) {
        _selectedIds.value = ids
    }

    fun selectAllInView() {
        view.value?.let { setSelected(idsInFolder(it.folderPath), isSelected = true) }
    }

    /** A folder is selected by the files in it, so whatever acts on files needs no folder case. */
    fun idsInFolder(path: String): List<String> = repository.items.value
        .filter { EncryptedFolderContents.isInFolder(it.metadata.folder, path) }
        .map { it.id }

    /** The photos and videos around [item], or null, with a message, for a kind of file nothing here can show. */
    fun viewerListFor(item: EncryptedItem): ViewerMediaList? {
        if (!item.isViewable) {
            _message.value = strings.get(R.string.encrypted_no_viewer)
            return null
        }
        val files = view.value?.contents?.files.orEmpty().filter { it.isViewable }
        return ViewerMediaList(files.map { it.toViewerItem() }, files.indexOfFirst { it.id == item.id }.coerceAtLeast(0))
    }

    // ====== moves ======

    fun confirmEncryptRequest(folder: String) {
        val request = requestHolder.take()?.withoutOverlaps() ?: return
        runMove(R.plurals.encrypted_done) {
            val results = buildList {
                if (request.files.isNotEmpty()) add(repository.moveIn(request.files, folder))
                request.directories.forEach { add(repository.moveInDirectory(it, folder)) }
            }
            EncryptedBatchResult.of(results)
        }
    }

    /** The request that was given up, or null when there was none. */
    fun cancelEncryptRequest(): EncryptRequest? = requestHolder.take()

    fun moveSelectionBackToLibrary() {
        val ids = takeSelection()
        runMove(R.plurals.decrypted_done) { repository.moveOut(ids) }
    }

    fun deleteSelection() {
        val ids = takeSelection()
        runMove(R.plurals.encrypted_deleted) { repository.delete(ids) }
    }

    fun moveSelectionToFolder(folder: String) {
        val ids = takeSelection()
        runChange { repository.moveToFolder(ids, folder) }
    }

    /** Keeps the extension, which tells the library what the file is once it is back. */
    fun rename(item: EncryptedItem, newBaseName: String) {
        clearSelection()
        val extension = item.metadata.name.substringAfterLast('.', "")
        val newName = newBaseName.trim() + if (extension.isEmpty()) "" else ".$extension"
        runChange {
            if (newBaseName.isBlank()) throw InvalidNameException()
            repository.rename(item.id, newName)
        }
    }

    fun deleteLeftoverOriginals() {
        val ids = leftoverOriginals.value.map { it.item.id }
        runMove(R.plurals.encrypted_originals_deleted) { repository.finishLeftovers(ids) }
    }

    /** A move that is running goes on with the key it started with. */
    fun lockNow() = access.lockNow()

    fun clearMessage() {
        _message.value = null
    }

    fun clearReport() {
        _report.value = null
    }

    private fun takeSelection(): List<String> = _selectedIds.value.toList().also { clearSelection() }

    private fun runMove(doneText: Int, move: suspend () -> EncryptedBatchResult) = runChange {
        val result = move()
        val summary = strings.getQuantity(doneText, result.done.size, result.done.size)
        val notMoved = result.failed + result.skipped
        when {
            notMoved.isEmpty() && result.readableCopies.isEmpty() -> _message.value = summary
            // names stay behind the lock: the report waits until the folders are open again
            else -> {
                session.isOpen.first { it }
                _report.value = Report(summary, notMoved, result.readableCopies.size)
            }
        }
    }

    private fun runChange(change: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                change()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = strings.get(
                    when (e) {
                        is LibraryBusyException -> R.string.encrypted_busy
                        is EncryptedFolderLockedException -> R.string.encrypted_locked_meanwhile
                        is InvalidNameException, is ReservedNameException -> R.string.encrypted_invalid_name
                        else -> R.string.encrypted_change_failed
                    }
                )
            }
        }
    }

    private fun EncryptedItem.toViewerItem() = ViewerItem(
        fileId = viewerIdOf(id),
        uri = EncryptedMediaUri.of(id),
        name = metadata.name,
        modifiedTime = metadata.modifiedTime,
        isVideo = isVideo,
        aspectRatio = metadata.width?.let { width -> metadata.height?.let { height -> width.toFloat() / height } },
        contentId = metadata.fileId
    )
}

/** Not the item's fileId, which a plain file on another screen can share. */
internal fun viewerIdOf(id: String): String = "enc:$id"

internal val EncryptedItem.isVideo: Boolean get() = metadata.mimeType.startsWith("video")

private val EncryptedItem.isPhoto: Boolean get() = metadata.mimeType.startsWith("image")
internal val EncryptedItem.isAudio: Boolean get() = metadata.mimeType.startsWith("audio")

/** False for sound, documents, archives and the rest: they are only kept here. */
internal val EncryptedItem.isViewable: Boolean get() = isPhoto || isVideo
