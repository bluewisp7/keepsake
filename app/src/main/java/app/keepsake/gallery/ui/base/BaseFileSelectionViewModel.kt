package app.keepsake.gallery.ui.base

import app.keepsake.gallery.R
import app.keepsake.gallery.utils.AppStrings
import app.keepsake.gallery.ui.component.viewer.ViewerController
import app.keepsake.gallery.ui.component.viewer.ViewerFileChange
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.utils.AppLog as Log
import app.keepsake.gallery.utils.FilePathUtils
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val logTag = "BaseFileSelectionVM"

/**
 * Base ViewModel consolidating file/directory selection, tag operations, rename,
 * delete, and move logic shared by DirectoriesGridViewModel, DirectoriesTreeViewModel,
 * TagsSearchScreenViewModel, and FileListViewModel.
 *
 * Subclasses hook into post-operation refresh via:
 *   onAfterFileOperation() — called after delete/move/rename on files
 *   onAfterDirOperation()  — called after delete/move/rename on directories
 *   onAfterTagOperation()  — called after tag add/remove/delete
 *
 * Error messages from failed operations are exposed via [errorMessage]. Screens can
 * observe this and show a Snackbar, then call [clearErrorMessage] to reset.
 */
abstract class BaseFileSelectionViewModel(
    protected val fileRepository: FileRepository,
    protected val directoryRepository: DirectoryRepository,
    protected val tagRepository: TagRepository,
    private val appStrings: AppStrings,
) : BaseViewModel() {

    // ====== File selection ======

    private val _selectedFiles = MutableStateFlow<List<FileEntity>>(emptyList())
    val selectedFiles: StateFlow<List<FileEntity>> = _selectedFiles.asStateFlow()

    // ====== Directory selection ======

    private val _selectedDirectories = MutableStateFlow<List<DirectoryEntity>>(emptyList())
    val selectedDirectories: StateFlow<List<DirectoryEntity>> = _selectedDirectories.asStateFlow()

    // ====== Directory list ======

    private val _directoryList = MutableStateFlow<List<DirectoryEntity>>(emptyList())
    val directoryList: StateFlow<List<DirectoryEntity>> = _directoryList.asStateFlow()

    // ====== Expanded directories and their files (directory screens) ======
    // Lives here, not in the screens, so the opened folders and their contents survive refreshes
    // and recompositions: after any tag/move/delete the folders that were open stay open and reload.

    private val _expandedStateMap = mutableStateMapOf<String, Boolean>()
    val expandedStateMap: Map<String, Boolean> = _expandedStateMap

    private val _directoryFilesMap = mutableStateMapOf<String, List<FileWithTags>>()

    /** Files per directory uri; a directory that was never loaded has no entry (unlike an empty one). */
    val directoryFilesMap: Map<String, List<FileWithTags>> = _directoryFilesMap

    fun isDirectoryExpanded(uri: String): Boolean = _expandedStateMap[uri] ?: false

    fun toggleDirectoryExpanded(uri: String) = setDirectoryExpanded(uri, !isDirectoryExpanded(uri))

    fun setDirectoryExpanded(uri: String, isExpanded: Boolean) {
        _expandedStateMap[uri] = isExpanded
        if (isExpanded) loadDirectoryFiles(uri)
    }

    fun getFilesWithTagsForDirectory(uri: String): List<FileWithTags> = _directoryFilesMap[uri].orEmpty()

    private fun loadDirectoryFiles(uri: String) {
        viewModelScope.launch {
            runCatching { fileRepository.getFilesWithTagsByDirectoryUri(uri) }
                .onSuccess { files -> if (isDirectoryExpanded(uri)) _directoryFilesMap[uri] = files }
                .onFailure { e -> Log.e(logTag, "Failed to load directory files: ${e.message}") }
        }
    }

    /** Reloads the directory list and the files of every folder that is currently open. */
    protected fun refreshDirectoryViews() {
        fetchDirectories()
        _expandedStateMap.filterValues { it }.keys.toList().forEach(::loadDirectoryFiles)
    }

    // keeps a moved/renamed folder (and any open folder beneath it) open at its new uri
    private fun remapExpandedDirectories(oldUri: String, newUri: String) {
        val oldUriWithSeparator = oldUri + File.separator
        fun remapped(key: String) =
            if (key == oldUri || key.startsWith(oldUriWithSeparator)) newUri + key.removePrefix(oldUri) else key

        val expanded = _expandedStateMap.toMap()
        _expandedStateMap.clear()
        expanded.forEach { (key, value) -> _expandedStateMap[remapped(key)] = value }

        val files = _directoryFilesMap.toMap()
        _directoryFilesMap.clear()
        files.forEach { (key, value) -> _directoryFilesMap[remapped(key)] = value }
    }

    private fun forgetExpandedDirectories(uri: String) {
        val uriWithSeparator = uri + File.separator
        _expandedStateMap.keys.removeAll { it == uri || it.startsWith(uriWithSeparator) }
        _directoryFilesMap.keys.removeAll { it == uri || it.startsWith(uriWithSeparator) }
    }

    // ====== Scroll-to anchor ======

    private val _scrollToFileId = MutableStateFlow<String?>(null)
    val scrollToFileId: StateFlow<String?> = _scrollToFileId

    fun clearScrollToFileId() { _scrollToFileId.value = null }
    protected fun setScrollToFileId(fileId: String?) { _scrollToFileId.value = fileId }

    // ====== Scroll positions (survive recomposition) ======

    var scrollIndex: Int = 0
    var scrollOffset: Int = 0
    var gridScrollIndex: Int = 0
    var gridScrollOffset: Int = 0

    // ====== Error message (one-shot, observe then clear) ======

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun clearErrorMessage() { _errorMessage.value = null }

    private fun emitError(message: String) {
        // the message can carry file and folder names, which never go to the log
        Log.e(logTag, "File operation failed")
        _errorMessage.value = message
    }

    // ====== Selection operations ======

    fun toggleFileSelection(file: FileEntity, isSelected: Boolean) {
        val current = _selectedFiles.value.toMutableList()
        if (isSelected && !current.contains(file)) current.add(file)
        else if (!isSelected) current.remove(file)
        _selectedFiles.value = current
    }

    fun toggleDirectorySelection(directory: DirectoryEntity, isSelected: Boolean) {
        val current = _selectedDirectories.value.toMutableList()
        if (isSelected && !current.contains(directory)) current.add(directory)
        else if (!isSelected) current.remove(directory)
        _selectedDirectories.value = current
    }

    open fun clearSelection() {
        _selectedFiles.value = emptyList()
        _selectedDirectories.value = emptyList()
    }

    fun selectAllFiles(files: Collection<FileEntity>) {
        _selectedFiles.value = files.toList()
    }

    // ====== Range selection (drag-to-select) ======

    private var selectionBeforeRangeGesture: List<FileEntity>? = null
    private var isRangeGestureSelecting = true

    /**
     * Starts a drag-to-select gesture at [anchor], toggling it like a long press does. The
     * range then selects, or deselects when [anchor] was already selected.
     */
    fun startRangeSelection(anchor: FileEntity) {
        val selectionBefore = _selectedFiles.value
        selectionBeforeRangeGesture = selectionBefore
        isRangeGestureSelecting = anchor !in selectionBefore
        updateRangeSelection(listOf(anchor))
    }

    /** [rangeFiles] are the files from the anchor to the item under the finger, inclusive. */
    fun updateRangeSelection(rangeFiles: List<FileEntity>) {
        val selectionBefore = selectionBeforeRangeGesture ?: return
        _selectedFiles.value = applyRangeSelection(selectionBefore, rangeFiles, isRangeGestureSelecting)
    }

    fun endRangeSelection() {
        selectionBeforeRangeGesture = null
    }

    // ====== Directory loading ======

    suspend fun loadDirectories() {
        _directoryList.value = directoryRepository.getAllDirectories()
    }

    protected fun fetchDirectories() {
        launchDataLoad(
            execution = { directoryRepository.getAllDirectories() },
            onSuccess = { _directoryList.value = it },
            onFailure = { e -> emitError(appStrings.get(R.string.error_load_folders, e.message.orEmpty())) }
        )
    }

    // ====== Shared query ======

    suspend fun getFileWithTagsByFileName(fileId: String): FileWithTags? =
        tagRepository.getFileWithTagsById(fileId)

    // ====== Tag operations ======

    open fun removeTagFromFile(file: FileEntity, tag: TagEntity) {
        viewModelScope.launch {
            runCatching { tagRepository.removeTagFromFile(file.fileId, tag.tagId) }
                .onSuccess { onAfterTagOperation() }
                .onFailure { e -> emitError(appStrings.get(R.string.error_remove_tag, e.message.orEmpty())) }
        }
    }

    /** Every tag carried by at least one selected file, by name: what a bulk remove can offer. */
    suspend fun tagsOfSelectedFiles(): List<TagEntity> =
        selectedFiles.value
            .flatMap { tagRepository.getFileWithTagsById(it.fileId)?.tags.orEmpty() }
            .distinctBy { it.tagId }
            .sortedBy { it.tagName }

    open fun removeTagFromSelectedFiles(tag: TagEntity) {
        viewModelScope.launch {
            runCatching {
                selectedFiles.value.forEach { file -> tagRepository.removeTagFromFile(file.fileId, tag.tagId) }
            }.onSuccess {
                clearSelection()
                onAfterTagOperation()
            }.onFailure { e -> emitError(appStrings.get(R.string.error_remove_tag, e.message.orEmpty())) }
        }
    }

    open fun deleteTagEntirely(tag: TagEntity) {
        viewModelScope.launch {
            runCatching { tagRepository.deleteTagEntirely(tag) }
                .onSuccess { onAfterTagOperation() }
                .onFailure { e -> emitError(appStrings.get(R.string.error_delete_tag, e.message.orEmpty())) }
        }
    }

    open fun addTagToSelectedFiles(tagNames: List<String>) {
        viewModelScope.launch {
            runCatching {
                tagNames.forEach { tag ->
                    selectedFiles.value.forEach { file -> tagRepository.addTagToFile(file.fileId, tag) }
                }
            }.onSuccess {
                clearSelection()
                onAfterTagOperation()
            }.onFailure { e -> emitError(appStrings.get(R.string.error_add_tags, e.message.orEmpty())) }
        }
    }

    open fun addTagToSingleFile(file: FileEntity, tagNames: List<String>) {
        viewModelScope.launch {
            runCatching { tagNames.forEach { tagRepository.addTagToFile(file.fileId, it) } }
                .onSuccess { onAfterTagOperation() }
                .onFailure { e -> emitError(appStrings.get(R.string.error_add_tags, e.message.orEmpty())) }
        }
    }

    /**
     * Applies each tag to every file within the selected directories — including files in all
     * nested subdirectories, recursively, not just each directory's own immediate files.
     */
    open fun addTagToSelectedDirectories(tagNames: List<String>) {
        val directories = _selectedDirectories.value
        if (directories.isEmpty() || tagNames.isEmpty()) return
        launchDataLoad(
            execution = {
                val allDirectories = directoryRepository.getAllDirectories()
                val subtreeUris = directories
                    .flatMap { collectDirectorySubtreeUris(it.uri, allDirectories) }
                    .distinct()
                val files = subtreeUris.flatMap { uri -> directoryRepository.getFilesInDirectory(uri) }
                files.forEach { file -> tagNames.forEach { tag -> tagRepository.addTagToFile(file.fileId, tag) } }
            },
            onSuccess = {
                clearSelection()
                onAfterTagOperation()
            },
            onFailure = { e -> emitError(e.message ?: appStrings.get(R.string.error_tag_folder)) }
        )
    }

    /** [rootUri] plus every descendant directory URI beneath it, found via [allDirectories]. */
    protected fun collectDirectorySubtreeUris(rootUri: String, allDirectories: List<DirectoryEntity>): List<String> {
        val result = mutableListOf(rootUri)
        allDirectories.filter { it.parentUri == rootUri }.forEach { child ->
            result += collectDirectorySubtreeUris(child.uri, allDirectories)
        }
        return result
    }

    // ====== File operations ======

    open fun deleteSelectedFiles() {
        launchDataLoad(
            execution = { fileRepository.deleteFiles(selectedFiles.value) },
            onSuccess = {
                clearSelection()
                onAfterFileOperation()
            },
            onFailure = { e ->
                emitError(e.message ?: appStrings.get(R.string.error_delete))
                onAfterFileOperation() // some files may have been deleted before the failure
            }
        )
    }

    open fun moveSelectedFiles(destinationUri: String) {
        launchDataLoad(
            execution = { fileRepository.moveFiles(selectedFiles.value, destinationUri) },
            onSuccess = {
                clearSelection()
                _expandedStateMap[destinationUri] = true // show where the files went
                onAfterFileOperation()
            },
            onFailure = { e ->
                emitError(e.message ?: appStrings.get(R.string.error_move))
                onAfterFileOperation() // some files may have been moved before the failure
            }
        )
    }

    // ====== Directory operations ======
    // Each directory is attempted on its own so one failure does not strand the rest half-done;
    // failures are reported together afterwards.

    fun deleteSelectedDirectories() {
        val directories = _selectedDirectories.value
        launchDataLoad(
            execution = {
                runForEachDirectory(directories) { directoryRepository.deleteDirectory(it) }
            },
            onSuccess = { result ->
                result.succeeded.forEach { forgetExpandedDirectories(it.uri) }
                finishDirectoryOperation(result)
            },
            onFailure = { e -> emitError(e.message ?: appStrings.get(R.string.error_delete_folders)) }
        )
    }

    fun moveSelectedDirectories(destinationUri: String) {
        val directories = _selectedDirectories.value
        launchDataLoad(
            execution = {
                runForEachDirectory(directories) { directoryRepository.moveDirectory(it, destinationUri) }
            },
            onSuccess = { result ->
                result.succeeded.forEach {
                    remapExpandedDirectories(it.uri, File(destinationUri, it.name).absolutePath)
                }
                _expandedStateMap[destinationUri] = true // show where the folders went
                finishDirectoryOperation(result)
            },
            onFailure = { e -> emitError(e.message ?: appStrings.get(R.string.error_move_folders)) }
        )
    }

    private class DirectoryBatchResult(
        val succeeded: List<DirectoryEntity>,
        val failureMessages: List<String>
    )

    private suspend fun runForEachDirectory(
        directories: List<DirectoryEntity>,
        operation: suspend (DirectoryEntity) -> Unit
    ): DirectoryBatchResult {
        val succeeded = mutableListOf<DirectoryEntity>()
        val failureMessages = mutableListOf<String>()
        directories.forEach { directory ->
            try {
                operation(directory)
                succeeded += directory
            } catch (e: Exception) {
                failureMessages += "${directory.name}: ${e.message}"
            }
        }
        return DirectoryBatchResult(succeeded, failureMessages)
    }

    private fun finishDirectoryOperation(result: DirectoryBatchResult) {
        clearSelection()
        onAfterDirOperation()
        if (result.failureMessages.isNotEmpty()) {
            emitError(result.failureMessages.joinToString("\n"))
        }
    }

    // ====== Rename operations ======

    fun renameFilesWithChecks(baseNewName: String) {
        if (selectedFiles.value.isEmpty()) return
        if (selectedFiles.value.size == 1) renameSingleFile(selectedFiles.value.first(), baseNewName)
        else renameMultipleFiles(selectedFiles.value, baseNewName)
    }

    fun renameDirectoryWithChecks(directory: DirectoryEntity, newName: String) {
        launchDataLoad(
            execution = {
                val parentUri = directory.parentUri
                    ?: throw IllegalArgumentException("Parent URI cannot be null.")
                if (fileRepository.isFileNameExists(newName, parentUri)) {
                    throw IllegalArgumentException(appStrings.get(R.string.error_folder_name_taken, newName))
                }
                directoryRepository.renameDirectory(directory.uri, newName)
            },
            onSuccess = {
                val renamedUri = File(directory.parentUri.orEmpty(), newName).absolutePath
                remapExpandedDirectories(directory.uri, renamedUri)
                onAfterDirOperation()
            },
            onFailure = { e -> emitError(e.message ?: appStrings.get(R.string.error_rename_folder)) }
        )
    }

    private fun renameSingleFile(file: FileEntity, baseNewName: String) {
        launchDataLoad(
            execution = {
                val fileExtension = baseNewName.substringAfterLast('.', "")
                val actualBaseName = if (fileExtension.isNotEmpty()) baseNewName.substringBeforeLast('.') else baseNewName
                var newName = if (fileExtension.isNotEmpty()) "$actualBaseName.$fileExtension" else actualBaseName

                if (fileRepository.isFileNameExists(newName, file.parentUri)) {
                    val nextSuffix = FilePathUtils.getHighestExistingSuffix(
                        actualBaseName, file.parentUri, directoryRepository
                    ) + 1
                    newName = if (fileExtension.isNotEmpty()) "${actualBaseName}_$nextSuffix.$fileExtension"
                              else "${actualBaseName}_$nextSuffix"
                }
                fileRepository.renameFile(file, newName)
            },
            onSuccess = { onAfterFileOperation() },
            onFailure = { e -> emitError(e.message ?: appStrings.get(R.string.error_rename)) }
        )
    }

    private fun renameMultipleFiles(files: List<FileEntity>, baseNewName: String) {
        launchDataLoad(
            execution = {
                val highestSuffix = FilePathUtils.getHighestExistingSuffix(
                    baseNewName, files.first().parentUri, directoryRepository
                )
                files.forEachIndexed { index, file ->
                    val suffixNumber = highestSuffix + index + 1
                    val fileExtension = file.name.substringAfterLast('.', "")
                    val newName = if (fileExtension.isNotEmpty()) "${baseNewName}_$suffixNumber.$fileExtension"
                                  else "${baseNewName}_$suffixNumber"
                    if (fileRepository.isFileNameExists(newName, file.parentUri)) {
                        throw IllegalArgumentException(appStrings.get(R.string.error_file_name_taken, newName))
                    }
                    fileRepository.renameFile(file, newName)
                }
            },
            onSuccess = { onAfterFileOperation() },
            onFailure = { e ->
                emitError(e.message ?: appStrings.get(R.string.error_rename))
                onAfterFileOperation() // earlier files in the batch may already be renamed
            }
        )
    }

    // ====== Hooks for subclasses ======

    /**
     * Reloads this screen after the in-app viewer (open on top of it) deleted or tagged a file,
     * through the same hooks as the screen's own operations.
     */
    protected fun reloadAfterViewerChanges(viewerController: ViewerController) {
        viewModelScope.launch {
            viewerController.fileChanges.collect { change ->
                when (change) {
                    ViewerFileChange.Deleted -> onAfterFileOperation()
                    ViewerFileChange.Tagged -> onAfterTagOperation()
                }
            }
        }
    }

    protected open fun onAfterFileOperation() {}
    protected open fun onAfterDirOperation() {}
    protected open fun onAfterTagOperation() {}
}
