package app.keepsake.gallery.ui.base

import app.keepsake.gallery.R
import app.keepsake.gallery.data.encrypted.EncryptedFolderLockedException
import app.keepsake.gallery.data.repository.EncryptedDeleteFailedException
import app.keepsake.gallery.data.repository.LibraryBusyException
import app.keepsake.gallery.data.repository.LibraryFiles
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
import app.keepsake.gallery.data.repository.FileNameTakenException
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.HoldsEncryptedFilesException
import app.keepsake.gallery.data.repository.InvalidNameException
import app.keepsake.gallery.data.repository.ReservedNameException
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.data.repository.requireValidEntryName
import app.keepsake.gallery.data.repository.move.ConflictChoice
import app.keepsake.gallery.data.repository.move.DestinationEntry
import app.keepsake.gallery.data.repository.move.MoveCandidate
import app.keepsake.gallery.data.repository.move.MoveConflictPlanner
import app.keepsake.gallery.data.repository.move.MovePlan
import app.keepsake.gallery.data.repository.move.MoveStep
import app.keepsake.gallery.utils.AppLog as Log
import app.keepsake.gallery.utils.FilePathUtils
import app.keepsake.gallery.utils.isEncrypted
import app.keepsake.gallery.utils.listId
import app.keepsake.gallery.utils.plainFiles
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val logTag = "BaseFileSelectionVM"

/**
 * Base ViewModel consolidating file/directory selection, tag operations, rename,
 * delete, and move logic shared by FoldersViewModel,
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
@OptIn(kotlinx.coroutines.FlowPreview::class)
abstract class BaseFileSelectionViewModel(
    protected val fileRepository: FileRepository,
    protected val directoryRepository: DirectoryRepository,
    protected val tagRepository: TagRepository,
    protected val libraryFiles: LibraryFiles,
    private val appStrings: AppStrings,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BaseViewModel(ioDispatcher) {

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
            runCatching { libraryFiles.getFilesWithTagsInDirectory(uri) }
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

    /** Shows a message that is not an error in the same snackbar; it can carry names, so it is not logged. */
    protected open fun showNotice(message: String) { _errorMessage.value = message }

    /** Tells the user that deleted files are still in the library through another identical copy. */
    protected fun reportRemainingCopies(copies: List<FileEntity>) {
        if (copies.isEmpty()) return
        showNotice(
            if (copies.size == 1) appStrings.get(R.string.copy_remains, File(copies.single().parentUri).name)
            else appStrings.getQuantity(R.plurals.copies_remain, copies.size, copies.size)
        )
    }

    protected fun reportDeleteFailure(e: Exception) =
        emitError(encryptedFolderMessage(e) ?: e.message ?: appStrings.get(R.string.error_delete))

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

    suspend fun getFileWithTags(file: FileEntity): FileWithTags? = libraryFiles.getFileWithTags(file)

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
            .flatMap { getFileWithTags(it)?.tags.orEmpty() }
            .distinctBy { it.tagId }
            .sortedBy { it.tagName }

    open fun removeTagFromSelectedFiles(tag: TagEntity) {
        val fileIds = selectedFiles.value.map { it.fileId }
        viewModelScope.launch {
            runCatching { tagRepository.removeTagFromFiles(fileIds, tag.tagId) }.onSuccess {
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
        val files = selectedFiles.value
        val fileIds = files.map { it.fileId }
        viewModelScope.launch {
            runCatching { tagRepository.addTagsToFiles(fileIds, tagNames) }.onSuccess {
                clearSelection()
                onAfterTagOperation()
                files.firstOrNull()?.let { onFilesTagged(it.listId) }
            }.onFailure { e -> emitError(appStrings.get(R.string.error_add_tags, e.message.orEmpty())) }
        }
    }

    open fun addTagToSingleFile(file: FileEntity, tagNames: List<String>) {
        viewModelScope.launch {
            runCatching { tagRepository.addTagsToFiles(listOf(file.fileId), tagNames) }
                .onSuccess {
                    onAfterTagOperation()
                    onFilesTagged(file.listId)
                }
                .onFailure { e -> emitError(appStrings.get(R.string.error_add_tags, e.message.orEmpty())) }
        }
    }

    /**
     * Applies each tag to every file within the selected directories — including files in all
     * nested subdirectories, recursively, not just each directory's own immediate files — and to
     * the files selected next to them.
     */
    open fun addTagToSelectedDirectories(tagNames: List<String>) {
        val directories = _selectedDirectories.value
        val filesSelectedToo = selectedFiles.value
        if (directories.isEmpty() || tagNames.isEmpty()) return
        launchDataLoad(
            execution = {
                val allDirectories = directoryRepository.getAllDirectories()
                val subtreeUris = directories
                    .flatMap { collectDirectorySubtreeUris(it.uri, allDirectories) }
                    .distinct()
                val files = (filesSelectedToo + libraryFiles.encryptedFilesIn(subtreeUris) +
                    subtreeUris.flatMap { uri -> directoryRepository.getFilesInDirectory(uri) })
                    .distinctBy { it.fileId }
                tagRepository.addTagsToFiles(files.map { it.fileId }, tagNames)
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
            execution = { libraryFiles.deleteFiles(selectedFiles.value) },
            onSuccess = { remainingCopies ->
                clearSelection()
                onAfterFileOperation()
                reportRemainingCopies(remainingCopies)
            },
            onFailure = { e ->
                reportDeleteFailure(e)
                onAfterFileOperation() // some files may have been deleted before the failure
            }
        )
    }

    /**
     * Moves the selected files into [destinationUri]. A name already taken there is asked about
     * first through [moveConflict] (keep both, replace, skip, or cancel the whole move); nothing
     * moves until every clash has an answer.
     */
    open fun moveSelectedFiles(destinationUri: String) {
        val files = selectedFiles.value.plainFiles()
        startMove(
            destinationUri,
            files.map { MoveCandidate(it.uri, it.name, it.parentUri, isDirectory = false) },
            files = files.associateBy { it.uri }
        )
    }

    // ====== Directory operations ======
    // Each directory is attempted on its own so one failure does not strand the rest half-done;
    // failures, those of files selected with them included, are reported together afterwards.

    /** Deletes everything selected, files and folders. */
    fun deleteSelection() {
        val (files, directories) = topLevelSelection()
        if (directories.isEmpty()) return deleteSelectedFiles()
        // by fileId: a later folder can delete the copy an earlier step left a row at, and leave another
        val remainingCopies = mutableMapOf<String, FileEntity>()
        fun remember(copies: List<FileEntity>) = copies.forEach { remainingCopies[it.fileId] = it }
        launchDataLoad(
            execution = {
                val filesFailure = if (files.isEmpty()) null
                else failureMessageOf(R.string.error_delete) { remember(libraryFiles.deleteFiles(files)) }
                runForEachDirectory(directories, filesFailure) { directory ->
                    remember(libraryFiles.keepingEncryptedTags { directoryRepository.deleteDirectory(directory) })
                }
            },
            onSuccess = { result ->
                result.succeeded.forEach { forgetExpandedDirectories(it.uri) }
                finishDirectoryOperation(result)
                if (result.failureMessages.isEmpty()) {
                    reportRemainingCopies(remainingCopies.values.filterNot { isInsideAny(it.uri, directories) })
                }
            },
            onFailure = { e -> emitError(e.message ?: appStrings.get(R.string.error_delete_folders)) }
        )
    }

    /**
     * Moves everything selected, files and folders, into [destinationUri], asking about name
     * clashes like [moveSelectedFiles]; every clash of both kinds is answered before anything moves.
     */
    fun moveSelection(destinationUri: String) {
        val (files, directories) = topLevelSelection()
        if (directories.isEmpty()) return moveSelectedFiles(destinationUri)
        val plainFiles = files.plainFiles()
        startMove(
            destinationUri,
            plainFiles.map { MoveCandidate(it.uri, it.name, it.parentUri, isDirectory = false) } +
                directories.map { MoveCandidate(it.uri, File(it.uri).name, it.parentUri, isDirectory = true) },
            files = plainFiles.associateBy { it.uri },
            directories = directories.associateBy { it.uri }
        )
    }

    /** Adds the tags to every selected file and to every file inside the selected folders. */
    fun addTagToSelection(tagNames: List<String>) {
        if (_selectedDirectories.value.isEmpty()) addTagToSelectedFiles(tagNames)
        else addTagToSelectedDirectories(tagNames)
    }

    /**
     * The selection without what lies inside another selected folder: that goes wherever its
     * folder goes, and handling it again would fail on a path that is no longer there.
     */
    private fun topLevelSelection(): Pair<List<FileEntity>, List<DirectoryEntity>> {
        val directories = _selectedDirectories.value
        return selectedFiles.value.filterNot { isInsideAny(it.uri, directories) } to
            directories.filterNot { isInsideAny(it.uri, directories) }
    }

    private fun isInsideAny(uri: String, directories: List<DirectoryEntity>): Boolean =
        directories.any { uri.startsWith(it.uri + File.separator) }

    // ====== Move name clashes ======

    private val _moveConflict = MutableStateFlow<MoveConflictPrompt?>(null)

    /** The clash the user is asked about now, or null. Answer with [resolveMoveConflict] or [cancelMove]. */
    val moveConflict: StateFlow<MoveConflictPrompt?> = _moveConflict.asStateFlow()

    private var pendingMove: PendingMove? = null

    private class PendingMove(
        val destinationUri: String,
        val candidates: List<MoveCandidate>,
        val destination: List<DestinationEntry>,
        val files: Map<String, FileEntity>,
        val directories: Map<String, DirectoryEntity>
    ) {
        val decisions = mutableMapOf<String, ConflictChoice>()
        var defaultChoice: ConflictChoice? = null
    }

    private fun startMove(
        destinationUri: String,
        candidates: List<MoveCandidate>,
        files: Map<String, FileEntity> = emptyMap(),
        directories: Map<String, DirectoryEntity> = emptyMap()
    ) {
        if (candidates.isEmpty()) return
        launchDataLoad(
            execution = { directoryRepository.getDestinationEntries(destinationUri) },
            onSuccess = { destination ->
                pendingMove = PendingMove(destinationUri, candidates, destination, files, directories)
                continueMove()
            },
            onFailure = { e ->
                emitError(e.message ?: appStrings.get(if (files.isEmpty()) R.string.error_move_folders else R.string.error_move))
            }
        )
    }

    /** Answers the current clash; with [applyToAll] the same answer goes to every later clash that allows it. */
    fun resolveMoveConflict(choice: ConflictChoice, applyToAll: Boolean) {
        val move = pendingMove ?: return
        val prompt = _moveConflict.value ?: return
        move.decisions[prompt.clash.candidate.key] = choice
        if (applyToAll) move.defaultChoice = choice
        _moveConflict.value = null
        continueMove()
    }

    /** Cancels the whole move. It is asked before anything moved, so nothing has changed. */
    fun cancelMove() {
        pendingMove = null
        _moveConflict.value = null
    }

    private fun continueMove() {
        val move = pendingMove ?: return
        val plan = MoveConflictPlanner.plan(
            move.candidates, File(move.destinationUri).absolutePath, move.destination, move.decisions, move.defaultChoice
        )
        when (plan) {
            is MovePlan.NeedsDecision -> viewModelScope.launch {
                val clash = plan.clash
                val incoming = move.files[clash.candidate.key]
                val tagsLost = if (clash.allowsReplace && incoming != null) {
                    runCatching {
                        fileRepository.countTagsLostByReplacing(incoming, move.destinationUri, clash.existingName)
                    }.getOrDefault(0)
                } else 0
                if (pendingMove !== move) return@launch
                _moveConflict.value = MoveConflictPrompt(
                    clash = clash,
                    destinationName = File(move.destinationUri).name,
                    clashesLeft = plan.clashesLeft,
                    replaceableLeft = plan.replaceableLeft,
                    tagsLostByReplacing = tagsLost
                )
            }
            is MovePlan.Ready -> {
                pendingMove = null
                if (move.directories.isEmpty()) executeFileMove(move, plan.steps)
                else executeDirectoryMove(move, plan.steps)
            }
        }
    }

    private fun plannedFileMoves(move: PendingMove, steps: List<MoveStep>): List<Pair<FileEntity, MoveStep>> =
        steps.mapNotNull { step -> move.files[step.key]?.let { it to step } }

    private fun executeFileMove(move: PendingMove, steps: List<MoveStep>) {
        val planned = plannedFileMoves(move, steps)
        launchDataLoad(
            execution = { libraryFiles.keepingEncryptedTags { fileRepository.moveFiles(planned, move.destinationUri) } },
            onSuccess = {
                clearSelection()
                _expandedStateMap[move.destinationUri] = true // show where the files went
                onAfterFileOperation()
            },
            onFailure = { e ->
                emitError(e.message ?: appStrings.get(R.string.error_move))
                onAfterFileOperation() // some files may have been moved before the failure
            }
        )
    }

    /** Moves the folders, after the files selected with them, if any. */
    private fun executeDirectoryMove(move: PendingMove, steps: List<MoveStep>) {
        val plannedFiles = plannedFileMoves(move, steps)
        val targetNames = steps.filterIsInstance<MoveStep.Move>().associate { it.key to it.targetName }
        // skipped folders, and folders already in the destination, are left out
        val directories = move.directories.values.filter { it.uri in targetNames }
        launchDataLoad(
            execution = {
                val filesFailure = if (plannedFiles.isEmpty()) null
                else failureMessageOf(R.string.error_move) {
                    libraryFiles.keepingEncryptedTags { fileRepository.moveFiles(plannedFiles, move.destinationUri) }
                }
                runForEachDirectory(directories, filesFailure) {
                    directoryRepository.moveDirectory(it, move.destinationUri, targetNames.getValue(it.uri))
                }
            },
            onSuccess = { result ->
                result.succeeded.forEach {
                    remapExpandedDirectories(it.uri, File(move.destinationUri, targetNames.getValue(it.uri)).absolutePath)
                }
                _expandedStateMap[move.destinationUri] = true // show where the folders went
                finishDirectoryOperation(result)
            },
            onFailure = { e -> emitError(e.message ?: appStrings.get(R.string.error_move_folders)) }
        )
    }

    private class DirectoryBatchResult(
        val succeeded: List<DirectoryEntity>,
        val failureMessages: List<String>
    )

    /** Runs the file half of a mixed operation; its failure must not keep the folders from being handled. */
    private suspend fun failureMessageOf(fallbackMessage: Int, operation: suspend () -> Unit): String? =
        try {
            operation()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            encryptedFolderMessage(e) ?: e.message ?: appStrings.get(fallbackMessage)
        }

    private suspend fun runForEachDirectory(
        directories: List<DirectoryEntity>,
        filesFailure: String?,
        operation: suspend (DirectoryEntity) -> Unit
    ): DirectoryBatchResult {
        val succeeded = mutableListOf<DirectoryEntity>()
        val failureMessages = listOfNotNull(filesFailure).toMutableList()
        directories.forEach { directory ->
            try {
                operation(directory)
                succeeded += directory
            } catch (e: Exception) {
                failureMessages += "${directory.name}: ${encryptedFolderMessage(e) ?: e.message}"
            }
        }
        return DirectoryBatchResult(succeeded, failureMessages)
    }

    /** The text for a refusal or failure that has to do with the encrypted folder, or null for any other. */
    private fun encryptedFolderMessage(e: Exception): String? = when (e) {
        is HoldsEncryptedFilesException -> appStrings.get(R.string.error_folder_holds_encrypted_files)
        is ReservedNameException -> appStrings.get(R.string.error_reserved_name, e.reservedName)
        is EncryptedDeleteFailedException -> appStrings.getQuantity(R.plurals.encrypted_delete_failed, e.count, e.count)
        is LibraryBusyException -> appStrings.get(R.string.encrypted_busy)
        is EncryptedFolderLockedException -> appStrings.get(R.string.encrypted_locked_meanwhile)
        else -> null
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
        val files = selectedFiles.value.plainFiles()
        if (files.isEmpty()) return
        if (files.size == 1) renameSingleFile(files.first(), baseNewName)
        else renameMultipleFiles(files, baseNewName)
    }

    fun renameDirectoryWithChecks(directory: DirectoryEntity, newName: String) {
        launchDataLoad(
            execution = {
                requireValidEntryName(newName)
                val parentUri = directory.parentUri
                    ?: throw IllegalArgumentException("Parent URI cannot be null.")
                // a change of case only is the folder's own name, not a clash (the repository allows it)
                val isOwnName = newName.equals(File(directory.uri).name, ignoreCase = true)
                if (!isOwnName && fileRepository.isFileNameExists(newName, parentUri)) {
                    throw FileNameTakenException(newName)
                }
                directoryRepository.renameDirectory(directory.uri, newName)
            },
            onSuccess = {
                val renamedUri = File(directory.parentUri.orEmpty(), newName).absolutePath
                remapExpandedDirectories(directory.uri, renamedUri)
                onAfterDirOperation()
            },
            onFailure = { e ->
                emitError(
                    when (e) {
                        is FileNameTakenException -> appStrings.get(R.string.error_folder_name_taken, e.fileName)
                        is InvalidNameException -> appStrings.get(R.string.error_invalid_name)
                        else -> encryptedFolderMessage(e) ?: e.message ?: appStrings.get(R.string.error_rename_folder)
                    }
                )
            }
        )
    }

    private fun renameSingleFile(file: FileEntity, baseNewName: String) {
        launchDataLoad(
            execution = {
                requireValidEntryName(baseNewName)
                val fileExtension = baseNewName.substringAfterLast('.', "")
                val actualBaseName = if (fileExtension.isNotEmpty()) baseNewName.substringBeforeLast('.') else baseNewName
                var newName = if (fileExtension.isNotEmpty()) "$actualBaseName.$fileExtension" else actualBaseName

                // a change of case only is the file's own name, not a clash (the repository allows it)
                val isOwnName = newName.equals(file.name, ignoreCase = true)
                if (!isOwnName && fileRepository.isFileNameExists(newName, file.parentUri)) {
                    val nextSuffix = FilePathUtils.getHighestExistingSuffix(
                        actualBaseName, file.parentUri, directoryRepository
                    ) + 1
                    newName = if (fileExtension.isNotEmpty()) "${actualBaseName}_$nextSuffix.$fileExtension"
                              else "${actualBaseName}_$nextSuffix"
                }
                fileRepository.renameFile(file, newName)
            },
            onSuccess = { onAfterFileOperation() },
            onFailure = { e -> emitError(renameErrorMessage(e)) }
        )
    }

    private fun renameErrorMessage(e: Exception): String = when (e) {
        is FileNameTakenException -> appStrings.get(R.string.error_file_name_taken, e.fileName)
        is InvalidNameException -> appStrings.get(R.string.error_invalid_name)
        else -> encryptedFolderMessage(e) ?: e.message ?: appStrings.get(R.string.error_rename)
    }

    private fun renameMultipleFiles(files: List<FileEntity>, baseNewName: String) {
        launchDataLoad(
            execution = {
                requireValidEntryName(baseNewName)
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
                emitError(renameErrorMessage(e))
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

    /**
     * Reloads this screen after files moved in or out of the encrypted folders, which happens on
     * another screen, and after those were unlocked, locked or switched off for the lists.
     */
    protected fun reloadAfterEncryptedMoves() {
        viewModelScope.launch {
            fileRepository.encryptedMoves.drop(1).collect { onAfterFileOperation() }
        }
        viewModelScope.launch {
            // a batch changes the list once per file; a lock is not to wait
            libraryFiles.encryptedFiles.drop(1).debounce { if (it.isEmpty()) 0L else ENCRYPTED_RELOAD_DELAY_MS }
                .collect { onAfterFileOperation() }
        }
    }

    init {
        viewModelScope.launch {
            libraryFiles.encryptedFiles.drop(1).collect { listed ->
                val uris = listed.mapTo(HashSet()) { it.uri }
                removeFromView { it.isEncrypted && it.uri !in uris }
            }
        }
    }

    /**
     * Takes files that were locked or are gone out of everything held here at once, without waiting
     * for a reload. Screens with a list of their own add it.
     */
    protected open fun removeFromView(isGone: (FileEntity) -> Boolean) {
        if (_selectedFiles.value.any(isGone)) _selectedFiles.value = _selectedFiles.value.filterNot(isGone)
        selectionBeforeRangeGesture = selectionBeforeRangeGesture?.filterNot(isGone)
        _directoryFilesMap.toMap().forEach { (uri, files) ->
            if (files.any { isGone(it.file) }) _directoryFilesMap[uri] = files.filterNot { isGone(it.file) }
        }
    }

    // ====== Encrypted files ======

    /** Makes the selected encrypted files ordinary ones again, where they came from. */
    fun moveSelectionBackToLibrary() {
        val files = selectedFiles.value.filter { it.isEncrypted }
        if (files.isEmpty()) return
        clearSelection()
        viewModelScope.launch {
            // a long video takes a while, and nothing else on the screen says that it is under way
            val slowNotice = launch {
                delay(SLOW_MOVE_NOTICE_MS)
                showNotice(appStrings.get(R.string.encrypted_moving_back))
            }
            try {
                val result = libraryFiles.moveBackToLibrary(files)
                slowNotice.cancel()
                val notMoved = result.skipped.size + result.failed.size
                showNotice(
                    if (notMoved == 0) appStrings.getQuantity(R.plurals.decrypted_done, result.done.size, result.done.size)
                    else appStrings.getQuantity(R.plurals.encrypted_not_moved_back, notMoved, notMoved)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                slowNotice.cancel()
                emitError(encryptedFolderMessage(e) ?: appStrings.get(R.string.encrypted_change_failed))
            }
        }
    }

    protected companion object {
        private const val ENCRYPTED_RELOAD_DELAY_MS = 300L
        private const val SLOW_MOVE_NOTICE_MS = 1_500L
    }

    protected open fun onAfterFileOperation() {}
    protected open fun onAfterDirOperation() {}
    protected open fun onAfterTagOperation() {}

    /** After tags were added, with the listId of the (first) tagged file; the file lists scroll back to it. */
    protected open fun onFilesTagged(firstFileId: String) {}
}
