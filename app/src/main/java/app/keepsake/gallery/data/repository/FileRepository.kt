package app.keepsake.gallery.data.repository

/**
 * Project: Keepsake
 * File: FileTreeRepository
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import android.content.Context
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import app.keepsake.gallery.data.cache.CacheManager
import app.keepsake.gallery.data.cache.FileOperation
import app.keepsake.gallery.data.database.dao.DirectoryDao
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.database.dao.FileTagCrossRefDao
import app.keepsake.gallery.data.database.dao.SyncDao
import app.keepsake.gallery.data.database.dao.getFilesWithTagsPagingSource
import app.keepsake.gallery.data.database.dao.getFilesWithTagsPagingSourceExcludingHidden
import app.keepsake.gallery.data.database.dao.observeFilesExcludingHidden
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.enums.SortOrder
import app.keepsake.gallery.data.repository.move.MoveStep
import app.keepsake.gallery.data.repository.sync.DiskEntry
import app.keepsake.gallery.data.repository.sync.NewFileCounter
import app.keepsake.gallery.data.repository.sync.SyncPlanner
import app.keepsake.gallery.data.repository.sync.SyncResult
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.AppLog as Log
import app.keepsake.gallery.utils.FilePathUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.io.FileNotFoundException
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

class FileRepository @Inject constructor(
    private val fileDao: FileDao,
    private val directoryDao: DirectoryDao,
    private val syncDao: SyncDao,
    private val fileTagCrossRefDao: FileTagCrossRefDao,
    private val thumbnailRepository: ThumbnailRepository,
    private val fileHashRepository: FileHashRepository,
    private val cacheManager: CacheManager,
    private val scanFolderResolver: ScanFolderResolver,
    private val fileCopyFinder: FileCopyFinder,
    @param:ApplicationContext private val context: Context
) {

    private val logTag = "FileRepository"

    // Progress tracking
    private val _scanProgress = MutableStateFlow(0)
    val scanProgress: StateFlow<Int> = _scanProgress

    private val _totalFiles = MutableStateFlow(0)
    val totalFiles: StateFlow<Int> = _totalFiles

    // Guards against two concurrent rebuilds racing the counters above. This repository is a
    // @Singleton, but each screen that can trigger a rebuild (SettingsScreen, ScreenFileLoading)
    // gets its own FileLoadingScreenViewModel instance with its own independent isLoading — so
    // nothing stopped both from calling rebuildDatabase() around the same time, e.g. by pressing
    // "Rebuild Database" in Settings (which navigates to ScreenFileLoading, a fresh instance
    // unaware anything is already running) and then also pressing it there. Two scans walking the
    // same tree would each increment _scanProgress, pushing the displayed percentage past 100% —
    // even though the final data was always correct, since fileId is content-hash based and
    // inserts REPLACE on conflict, so the duplicate work was harmless other than to the indicator.
    private val _isRebuilding = MutableStateFlow(false)
    val isRebuilding: StateFlow<Boolean> = _isRebuilding

    // Held by whatever must not overlap: a rebuild, a sync, or files moving into or out of the
    // encrypted folder. Apart from _isRebuilding, which the screens show as a running rebuild.
    private val isLibraryBusy = AtomicBoolean(false)

    private val _isMovingEncryptedFiles = MutableStateFlow(false)
    /** While files move into or out of the encrypted folder no rebuild or sync can start. */
    val isMovingEncryptedFiles: StateFlow<Boolean> = _isMovingEncryptedFiles

    private val _encryptedMoves = MutableStateFlow(0)
    /** Goes up when a move in or out of the encrypted folders ends, so lists without a Room flow can reload. */
    val encryptedMoves: StateFlow<Int> = _encryptedMoves

    // What the running rebuild or sync is doing, for the one-line explanation on the scan screens;
    // null when idle. A label only: no scan logic reads it.
    private val _scanStep = MutableStateFlow<ScanStep?>(null)
    val scanStep: StateFlow<ScanStep?> = _scanStep

    // True only while a sync runs (a sync also holds _isRebuilding, so a rebuild can't start meanwhile).
    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing

    // files on disk a sync would add (see checkForNewFiles); 0 again after a sync or rebuild
    private val _newFilesFound = MutableStateFlow(0)
    val newFilesFound: StateFlow<Int> = _newFilesFound
    private val newFilesCheckRunning = AtomicBoolean(false)
    @Volatile private var lastNewFilesCheck = 0L

    // Reset progress counters
    private fun resetProgress() {
        _scanProgress.value = 0
        _totalFiles.value = 0
    }

    /**
     * Clears and rescans the database from [folderPath] as a single guarded operation. If a
     * rebuild is already running — from this call or a concurrent one triggered elsewhere — this
     * is a no-op rather than racing scanProgress/totalFiles with a second pass over the same tree.
     *
     * @throws LibraryBusyException while files move into or out of the encrypted folder
     */
    suspend fun rebuildDatabase(folderPath: String) = withContext(Dispatchers.IO) {
        if (!isLibraryBusy.compareAndSet(false, true)) {
            if (!_isRebuilding.value) throw LibraryBusyException()
            Log.w(logTag, "Database rebuild already in progress; ignoring duplicate request")
            return@withContext
        }
        _isRebuilding.value = true
        try {
            _scanStep.value = ScanStep.PREPARING
            thumbnailRepository.clearIfFormatOutdated()
            clearDatabase()
            scanHiddenFolder(folderPath)
            _newFilesFound.value = 0
        } finally {
            _scanStep.value = null
            _isRebuilding.value = false
            isLibraryBusy.set(false)
        }
    }

    /**
     * Runs [block] while no rebuild or sync can start, for work that moves files and rows itself.
     *
     * @throws LibraryBusyException when a rebuild, a sync or other such work is running
     */
    suspend fun <T> withoutScans(block: suspend () -> T): T {
        if (!isLibraryBusy.compareAndSet(false, true)) throw LibraryBusyException()
        _isMovingEncryptedFiles.value = true
        try {
            return block()
        } finally {
            _isMovingEncryptedFiles.value = false
            isLibraryBusy.set(false)
            _encryptedMoves.update { it + 1 }
        }
    }

    /**
     * Brings `files`/`directories` in line with [folderPath] without clearing anything: added,
     * removed, moved and changed files are picked up, and the result matches what a rebuild would
     * produce (docs/data-layer.md, "Sync new files"). Moved files keep their row, so tags and
     * thumbnails stay attached; a removed file keeps its tag links and thumbnail.
     *
     * Throws if the folder is missing or unreadable, or a rebuild or sync is already running.
     * If it would drop more than half the rows (and over 100), nothing is written and the result
     * has needsConfirmation set; call again with [confirmMassRemoval] to go ahead.
     */
    suspend fun syncScanFolder(folderPath: String, confirmMassRemoval: Boolean = false): SyncResult =
        withContext(Dispatchers.IO) {
            if (!isLibraryBusy.compareAndSet(false, true)) throw LibraryBusyException()
            _isRebuilding.value = true
            _isSyncing.value = true
            try {
                val root = File(folderPath)
                // Without this an unmounted card would look like "every file was deleted"
                if (!root.exists() || !root.isDirectory || root.listFiles() == null) {
                    throw IllegalStateException("Scan folder is missing or unreadable")
                }

                resetProgress()
                _scanStep.value = ScanStep.LOOKING_FOR_CHANGES
                val disk = mutableListOf<DiskEntry>()
                val dirs = mutableListOf<DirectoryEntity>()
                val unreadable = mutableSetOf<String>()
                walkScanFolder(root, root.absolutePath, disk, dirs, unreadable)

                // directory rows below a folder we couldn't list stay as they are
                val keptDirs = directoryDao.getAllDirectories().filter { d ->
                    unreadable.any { d.uri.startsWith("$it/") }
                }
                _scanStep.value = ScanStep.COMPARING
                val plan = SyncPlanner.plan(
                    db = fileDao.getAllFiles(),
                    disk = disk,
                    directories = dirs + keptDirs,
                    unreadableDirs = unreadable
                ) { entry -> fileHashRepository.getFileHash(File(entry.path)) }

                if (plan.needsConfirmation && !confirmMassRemoval) {
                    return@withContext SyncResult(
                        removed = plan.removedFileIds.size,
                        skippedUnreadable = plan.skippedUnreadable,
                        needsConfirmation = true
                    )
                }

                generateMissingThumbnails(plan.thumbnailTargets)
                _scanStep.value = ScanStep.SAVING_CHANGES
                syncDao.applySync(plan)
                cacheManager.clearAllCaches()
                _newFilesFound.value = 0

                SyncResult(
                    added = plan.inserts.size,
                    removed = plan.removedFileIds.size,
                    moved = plan.moves.size,
                    updated = plan.updates.size,
                    skippedUnreadable = plan.skippedUnreadable
                )
            } finally {
                _scanStep.value = null
                _isSyncing.value = false
                _isRebuilding.value = false
                isLibraryBusy.set(false)
            }
        }

    /**
     * Updates [newFilesFound]: a stat-only walk of [folderPath] (no file reads, no thumbnails, no
     * writes) counted by NewFileCounter. Skipped while a rebuild or sync runs, while another check
     * runs, within NEW_FILES_CHECK_MIN_INTERVAL_MS of the last one, and when the folder can't be
     * listed (an unmounted card must not look like anything). Failures leave the count as it was.
     */
    suspend fun checkForNewFiles(folderPath: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (isLibraryBusy.get() || now - lastNewFilesCheck < AppConstants.NEW_FILES_CHECK_MIN_INTERVAL_MS) return@withContext
        if (!newFilesCheckRunning.compareAndSet(false, true)) return@withContext
        try {
            lastNewFilesCheck = now
            val root = File(folderPath)
            if (!root.isDirectory || root.listFiles() == null) return@withContext
            val disk = mutableListOf<DiskEntry>()
            walkScanFolder(root, root.absolutePath, disk, mutableListOf(), mutableSetOf())
            val count = NewFileCounter.count(
                diskPaths = disk.map { it.path },
                libraryUris = fileDao.getAllFileUris().toHashSet(),
                libraryFileIds = fileDao.getAllFileIds().toHashSet(),
            ) { path -> fileHashRepository.getCachedHash(File(path)) }
            // a sync or rebuild that started meanwhile has the newer answer
            if (!isLibraryBusy.get()) _newFilesFound.value = count
        } catch (e: Exception) {
            Log.e(logTag, "New files check failed")
        } finally {
            newFilesCheckRunning.set(false)
        }
    }

    /** Stat-only walk (no file reads) collecting every file, every directory and the folders that could not be listed. */
    private fun walkScanFolder(
        directory: File,
        rootPath: String,
        disk: MutableList<DiskEntry>,
        dirs: MutableList<DirectoryEntity>,
        unreadable: MutableSet<String>
    ) {
        dirs.add(buildDirectoryEntity(directory))
        val children = directory.listForScan()
        if (children == null) {
            unreadable.add(directory.absolutePath)
            return
        }
        for (child in children) {
            if (child.isDirectory) walkScanFolder(child, rootPath, disk, dirs, unreadable)
            else disk.add(DiskEntry.of(child, rootPath))
        }
    }

    /** Thumbnails for images and videos that have none, at most four decoding at once (decoding is memory-heavy). */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun generateMissingThumbnails(targets: List<Pair<DiskEntry, String>>) {
        val work = targets.filter { (entry, id) ->
            val ext = File(entry.path).extension.lowercase(Locale.ROOT)
            (ext in AppConstants.SUPPORTED_IMAGE_FORMATS || ext in AppConstants.SUPPORTED_VIDEO_FORMATS) &&
                !thumbnailRepository.thumbnailExists(id)
        }
        _totalFiles.value = work.size
        _scanProgress.value = 0
        val dispatcher = Dispatchers.IO.limitedParallelism(4)
        coroutineScope {
            work.map { (entry, id) ->
                async(dispatcher) {
                    generateThumbnailIfMissing(File(entry.path), id)
                    _scanProgress.update { it + 1 }
                }
            }.awaitAll()
        }
    }

    suspend fun getFilesWithTagsByDirectoryUri(uri: String): List<FileWithTags> {
        return fileDao.getFilesWithTagsByDirectoryUri(uri)
    }

    /**
     * Fetches a paginated list of files with their associated tags.
     *
     * @param sortOrder The sort order to apply to the files. Defaults to newest created time.
     * @return A Flow emitting PagingData of FileWithTags objects.
     */
    fun getFileWithTagsList(sortOrder: SortOrder = SortOrder.CREATED_TIME_NEWEST): Flow<PagingData<FileWithTags>> {
        return Pager(
            config = PagingConfig(
                pageSize = AppConstants.FILE_LIST_PAGE_SIZE,
                // placeholders give the list its full size up front, so the fast-scroll thumb spans every file, not just the loaded pages
                enablePlaceholders = true,
                jumpThreshold = AppConstants.FILE_LIST_JUMP_THRESHOLD,
                initialLoadSize = AppConstants.FILE_LIST_INITIAL_LOAD_SIZE,
                prefetchDistance = AppConstants.FILE_LIST_PREFETCH_DISTANCE
            ),
            pagingSourceFactory = { fileDao.getFilesWithTagsPagingSource(sortOrder) }
        ).flow
    }

    fun getFileWithTagsListExcludingHidden(sortOrder: SortOrder = SortOrder.CREATED_TIME_NEWEST): Flow<PagingData<FileWithTags>> {
        return Pager(
            config = PagingConfig(
                pageSize = AppConstants.FILE_LIST_PAGE_SIZE,
                // placeholders give the list its full size up front, so the fast-scroll thumb spans every file, not just the loaded pages
                enablePlaceholders = true,
                jumpThreshold = AppConstants.FILE_LIST_JUMP_THRESHOLD,
                initialLoadSize = AppConstants.FILE_LIST_INITIAL_LOAD_SIZE,
                prefetchDistance = AppConstants.FILE_LIST_PREFETCH_DISTANCE
            ),
            pagingSourceFactory = { fileDao.getFilesWithTagsPagingSourceExcludingHidden(sortOrder) }
        ).flow
    }

    /** Every non-hidden file, in the same [sortOrder] getFileWithTagsListExcludingHidden pages through; re-emits on changes. */
    fun observeFilesExcludingHidden(sortOrder: SortOrder): Flow<List<FileEntity>> =
        fileDao.observeFilesExcludingHidden(sortOrder)

    suspend fun getAllFiles(): List<FileEntity> = withContext(Dispatchers.IO) {
        cacheManager.getFiles("all_files") ?: run {
            val files = fileDao.getAllFiles()
            cacheManager.putFiles("all_files", files)
            files
        }
    }

    suspend fun getAllFilesExcludingHidden(): List<FileEntity> = withContext(Dispatchers.IO) {
        fileDao.getAllFilesExcludingHidden()
    }

    suspend fun getAllUntaggedFiles(): List<FileEntity> = withContext(Dispatchers.IO) {
        fileDao.getAllUntaggedFiles()
    }

    suspend fun getFilesInDirectoryExcludingHidden(directoryUri: String): List<FileEntity> =
        withContext(Dispatchers.IO) {
            fileDao.getFilesInDirectoryExcludingHidden(directoryUri)
        }

    /**
     * Scans a hidden folder, processes files and directories, and inserts them into the database.
     * Enhanced with progress tracking.
     *
     * @param folderPath The path of the folder to scan.
     */
    suspend fun scanHiddenFolder(folderPath: String) = withContext(Dispatchers.IO) {
        val rootFolder = File(folderPath)
        val files = mutableListOf<FileEntity>()
        val directories = mutableListOf<DirectoryEntity>()

        // Reset progress counters
        resetProgress()

        if (rootFolder.exists() && rootFolder.isDirectory) {
            Log.d(logTag, "Scanning folder")

            // First, count all files to set the total
            _scanStep.value = ScanStep.COUNTING
            val totalFileCount = countFilesRecursively(rootFolder)
            _totalFiles.value = totalFileCount
            Log.d(logTag, "Found total $totalFileCount files to process")

            // Then scan the folder
            scanFolderRecursively(rootFolder, files, directories, rootFolder.absolutePath)
        } else {
            Log.e(logTag, "Folder does not exist or is not a directory")
        }

        // First, insert directories into the database
        _scanStep.value = ScanStep.SAVING
        directoryDao.insertDirectories(directories)

        // Then insert the files
        fileDao.insertFiles(files)

        Log.d(
            logTag,
            "Inserted ${files.size} files and ${directories.size} directories"
        )
    }

    /**
     * Counts all files in a directory and its subdirectories
     */
    private fun countFilesRecursively(directory: File): Int {
        var count = 0
        directory.listForScan()?.forEach { file ->
            if (file.isDirectory) {
                count += countFilesRecursively(file)
            } else {
                count++
            }
        }
        return count
    }

    /**
     * Checks if a file with the given name exists in the specified parent directory.
     *
     * @param newName The name of the new file.
     * @param parentUri The URI of the parent directory.
     * @return True if the file exists, false otherwise.
     */
    suspend fun isFileNameExists(newName: String, parentUri: String): Boolean = withContext(Dispatchers.IO) {
        val existingFile = File("$parentUri/$newName")
        existingFile.exists()
    }

    /**
     * Fetches FileWithTags by fileId.
     *
     * @param fileId The unique identifier of the file.
     * @return A FileWithTags object or null if not found.
     */
    suspend fun getFileWithTagsById(fileId: String): FileWithTags? = fileDao.getFileWithTagsById(fileId)

    /**
     * Scans a folder recursively, processes files and directories, and generates thumbnails using fileId.
     * Enhanced with progress tracking.
     * Includes hidden files and folders (starting with dot) as File.listFiles() includes them by default on Android,
     * except the encrypted folder (see listForScan).
     *
     * @param directory The directory to scan.
     * @param files The mutable list to populate with FileEntity objects.
     * @param directories The mutable list to populate with DirectoryEntity objects.
     * @param rootFolderPath The root path to calculate relative paths.
     * @return The DirectoryEntity representing the scanned directory.
     */
    private suspend fun scanFolderRecursively(
        directory: File,
        files: MutableList<FileEntity>,
        directories: MutableList<DirectoryEntity>,
        rootFolderPath: String
    ): DirectoryEntity {
        val directoryEntity = buildDirectoryEntity(directory)

        directory.listForScan()?.forEach { file ->
            if (file.isDirectory) {
                val subDirectoryEntity = scanFolderRecursively(file, files, directories, rootFolderPath)
                directoryEntity.subDirectories.add(subDirectoryEntity)
            } else {
                _scanStep.value = ScanStep.READING
                val fileId = fileHashRepository.getFileHash(file)
                val fileEntity = buildFileEntity(file, rootFolderPath, fileId)
                files.add(fileEntity)
                directoryEntity.files.add(fileEntity)

                generateThumbnailIfMissing(file, fileId)

                // Update progress counter
                _scanProgress.value = _scanProgress.value + 1

                // Log progress periodically
                if (_scanProgress.value % 10 == 0 || _scanProgress.value == _totalFiles.value) {
                    Log.d(logTag, "Processed ${_scanProgress.value} of ${_totalFiles.value} files (${
                        if (_totalFiles.value > 0)
                            ((_scanProgress.value.toFloat() / _totalFiles.value) * 100).toInt()
                        else 0
                    }%)")
                }
            }
        }

        directories.add(directoryEntity)
        return directoryEntity
    }

    /** Generates the thumbnail for an image or video, keyed by [fileId]. Other types get none; an existing one is kept. */
    private suspend fun generateThumbnailIfMissing(file: File, fileId: String) {
        if (thumbnailRepository.thumbnailExists(fileId)) return
        when {
            AppConstants.SUPPORTED_IMAGE_FORMATS.contains(file.extension.lowercase(Locale.ROOT)) -> {
                _scanStep.value = ScanStep.PHOTO_THUMBNAILS
                thumbnailRepository.generateAndSaveImageThumbnail(file, fileId)
            }
            AppConstants.SUPPORTED_VIDEO_FORMATS.contains(file.extension.lowercase(Locale.ROOT)) -> {
                _scanStep.value = ScanStep.VIDEO_THUMBNAILS
                thumbnailRepository.generateAndSaveVideoThumbnail(file, fileId)
            }
        }
    }

    // Updated clearDatabase method to also clean up legacy thumbnails
    suspend fun clearDatabase() = withContext(Dispatchers.IO) {
        try {
            fileDao.clearAllFiles()
            directoryDao.clearAllDirectories()

            // Clear all caches
            cacheManager.clearAllCaches()

            Log.d(logTag, "Database and legacy thumbnails cleared")
        } catch (e: Exception) {
            Log.e(logTag, "Error clearing database: ${e.message}")
        }
    }

    /**
     * Deletes [file] from disk. When another identical copy is still there, the row moves to it, so
     * its tags and thumbnail stay, and that row is returned; otherwise the row, its tag links and
     * its thumbnail go too, and null is returned.
     */
    suspend fun deleteFile(file: FileEntity): FileEntity? =
        deleteFile(file, fileCopyFinder.loadCandidates(listOf(file.fileId)))

    private suspend fun deleteFile(file: FileEntity, copyCandidates: FileCopyFinder.Candidates): FileEntity? {
        val fileToDelete = File(file.uri)
        if (!fileToDelete.exists()) throw FileNotFoundException("File not found")
        if (!fileToDelete.delete()) throw Exception("Failed to delete file")

        val remainingCopy = fileCopyFinder.findCopy(file.fileId, file.uri, copyCandidates)
        if (remainingCopy != null) {
            fileDao.updateFiles(listOf(remainingCopy))
            cacheManager.invalidateFileOperation(file, FileOperation.Moved(remainingCopy.parentUri))
        } else {
            fileTagCrossRefDao.deleteFileTagCrossRefsByFileId(file.fileId)
            fileDao.deleteFile(file)
            thumbnailRepository.deleteThumbnail(file.fileId)
            cacheManager.invalidateFileOperation(file, FileOperation.Deleted)
        }
        return remainingCopy
    }

    /**
     * Deletes multiple files and returns the rows that moved to another identical copy (see [deleteFile]).
     * Attempts every file, then throws if any failed — so the caller learns about partial failures
     * instead of silently seeing a success.
     */
    suspend fun deleteFiles(files: List<FileEntity>): List<FileEntity> = withContext(Dispatchers.IO) {
        val copyCandidates = fileCopyFinder.loadCandidates(files.map { it.fileId })
        val remainingCopies = mutableListOf<FileEntity>()
        val failed = mutableListOf<String>()
        files.forEach { file ->
            try {
                deleteFile(file, copyCandidates)?.let(remainingCopies::add)
            } catch (e: Exception) {
                Log.e(logTag, "Failed to delete file: ${e.message}")
                failed.add(file.name)
            }
        }
        if (failed.isNotEmpty()) {
            throw Exception("Failed to delete ${failed.size} file(s): ${failed.joinToString()}")
        }
        remainingCopies
    }

    /**
     * Carries out a planned move into [destinationUri] (see MoveConflictPlanner): each file is
     * moved, moved under its keep-both name, moved over the entry it replaces, or skipped.
     * Each file is its own disk-then-Room step with rollback, so a failure leaves earlier files
     * moved and the library consistent. Attempts every file, then throws if any failed.
     */
    suspend fun moveFiles(planned: List<Pair<FileEntity, MoveStep>>, destinationUri: String) = withContext(Dispatchers.IO) {
        val failed = mutableListOf<String>()
        planned.forEach { (file, step) ->
            try {
                when (step) {
                    is MoveStep.Move -> moveFile(file, destinationUri, step.targetName)
                    is MoveStep.Replace -> replaceFile(file, destinationUri, step.existingName)
                    is MoveStep.Skip -> Unit
                }
            } catch (e: Exception) {
                Log.e(logTag, "Failed to move a file")
                failed.add(file.name)
            }
        }
        if (failed.isNotEmpty()) {
            throw Exception("Failed to move ${failed.size} file(s): ${failed.joinToString()}")
        }
    }

    /**
     * How many tags would be lost by replacing [existingName] in [destinationUri] with [incoming]:
     * the tags of its row, or none when it has no row or shares the incoming fileId (identical
     * bytes share one row, and its tags stay with the incoming file) or has another identical copy.
     */
    suspend fun countTagsLostByReplacing(incoming: FileEntity, destinationUri: String, existingName: String): Int =
        withContext(Dispatchers.IO) {
            val existing = fileDao.getFileByParentAndName(File(destinationUri).absolutePath, existingName)
            if (existing == null || existing.fileId == incoming.fileId || findOtherCopy(existing) != null) 0
            else fileTagCrossRefDao.getTagIdsByFileId(existing.fileId).size
        }

    private suspend fun findOtherCopy(file: FileEntity): FileEntity? =
        fileCopyFinder.findCopy(file.fileId, file.uri, fileCopyFinder.loadCandidates(listOf(file.fileId)))

    // Updated renameFile method - thumbnails stay the same since fileId doesn't change
    suspend fun renameFile(file: FileEntity, newName: String) = withContext(Dispatchers.IO) {
        requireValidEntryName(newName)
        val oldFile = File(file.uri)
        val newFile = File(oldFile.parent, newName)

        if (!oldFile.exists()) {
            throw FileNotFoundException("File not found")
        }
        if (newName == oldFile.name) return@withContext
        // renameTo silently replaces an existing file on Android, which would destroy it. Names
        // compare ignoring case, as shared storage does; only the file's own name may change case.
        val isTaken = oldFile.parentFile?.list().orEmpty()
            .any { it != oldFile.name && it.equals(newName, ignoreCase = true) }
        if (isTaken || (!newName.equals(oldFile.name, ignoreCase = true) && newFile.exists())) {
            throw FileNameTakenException(newName)
        }

        if (oldFile.renameTo(newFile)) {
            val newUri = newFile.absolutePath
            val newRelativePath = FilePathUtils.getRelativePath(newUri, scanFolderResolver.getScanFolderPath())

            try {
                fileDao.renameFileWithTagsAndReferences(
                    fileId = file.fileId,
                    newName = newName,
                    newUri = newUri,
                    newParentUri = newFile.parent ?: file.parentUri,
                    newRelativePath = newRelativePath
                )

                // NOTE: No thumbnail operations needed since fileId stays the same!
                // The thumbnail file remains valid with the same fileId-based name
                Log.d(logTag, "File renamed, thumbnail remains valid")

                // Cache invalidation
                cacheManager.invalidateFileOperation(file, FileOperation.Renamed)

            } catch (_: Exception) {
                newFile.renameTo(oldFile) // Rollback
                throw Exception("Database update failed. File rename rolled back.")
            }
        } else {
            throw Exception("File rename failed")
        }
    }

    /**
     * Moves [file] into [destinationUri] under [targetName] (its own name, or a keep-both name).
     * Thumbnails stay the same since fileId doesn't change. Refuses a name that is taken.
     */
    suspend fun moveFile(file: FileEntity, destinationUri: String, targetName: String = file.name) = withContext(Dispatchers.IO) {
        val sourceFile = File(file.uri)
        val destinationDirectory = File(destinationUri)
        val destinationFile = File(destinationDirectory, targetName)

        if (!destinationDirectory.isDirectory || isInEncryptedFolder(destinationDirectory.absolutePath)) {
            throw FileNotFoundException("Destination folder not found")
        }
        if (targetName.isBlank() || targetName.contains(File.separatorChar)) {
            throw IllegalArgumentException("Invalid file name")
        }
        if (destinationFile.absolutePath == sourceFile.absolutePath) return@withContext
        // renameTo silently replaces an existing file on Android, which would destroy it
        if (destinationFile.exists()) {
            throw IllegalArgumentException("'$targetName' already exists in the destination folder")
        }

        if (sourceFile.renameTo(destinationFile)) {
            val newUri = destinationFile.absolutePath
            val newRelativePath = FilePathUtils.getRelativePath(newUri, scanFolderResolver.getScanFolderPath())

            try {
                fileDao.updateFileNameUriAndRelativePath(
                    fileId = file.fileId,
                    newName = destinationFile.name,
                    newUri = newUri,
                    newParentUri = destinationDirectory.absolutePath,
                    newRelativePath = newRelativePath
                )

                cacheManager.invalidateFileOperation(
                    file,
                    FileOperation.Moved(destinationUri)
                )

            } catch (_: Exception) {
                destinationFile.renameTo(sourceFile) // Rollback
                throw Exception("Database update failed. File move rolled back.")
            }
        } else {
            throw Exception("Failed to move file")
        }
    }

    /**
     * Moves [file] into [destinationUri] under its own name, replacing the file named
     * [existingName] there: that file is deleted like a normal delete (row, tag links, thumbnail),
     * unless it shares [file]'s fileId, whose tags and thumbnail are the incoming file's too, or
     * another identical copy of it remains, which then keeps them.
     *
     * The existing file is first set aside under a temporary name, not deleted, so a failed move
     * or database update can put everything back; it is deleted only after Room committed.
     */
    suspend fun replaceFile(file: FileEntity, destinationUri: String, existingName: String) = withContext(Dispatchers.IO) {
        val sourceFile = File(file.uri)
        val destinationDirectory = File(destinationUri)
        val existingFile = File(destinationDirectory, existingName)
        val destinationFile = File(destinationDirectory, sourceFile.name)

        if (!destinationDirectory.isDirectory || isInEncryptedFolder(destinationDirectory.absolutePath)) {
            throw FileNotFoundException("Destination folder not found")
        }
        if (!sourceFile.isFile) {
            throw FileNotFoundException("File not found")
        }
        if (destinationFile.absolutePath == sourceFile.absolutePath || existingFile.absolutePath == sourceFile.absolutePath) {
            return@withContext
        }
        // a folder is never replaced: that would delete a whole subtree
        if (existingFile.isDirectory) {
            throw IllegalArgumentException("'$existingName' is a folder and cannot be replaced")
        }

        val destinationPath = destinationDirectory.absolutePath
        val replacedRow = fileDao.getFileByParentAndName(destinationPath, existingName)
        val replacedFileId = replacedRow?.fileId?.takeIf { it != file.fileId }
        val replacedCopy = if (replacedRow != null && replacedFileId != null) findOtherCopy(replacedRow) else null

        val setAside = if (existingFile.exists()) {
            File(destinationDirectory, ".keepsake-replacing-${System.nanoTime()}").also { aside ->
                if (!existingFile.renameTo(aside)) throw Exception("Could not replace '$existingName'")
            }
        } else null

        fun restoreExisting() {
            setAside?.renameTo(existingFile)
        }

        // the guard against silent overwrite holds here too: only the set-aside entry may be replaced
        if (destinationFile.exists()) {
            restoreExisting()
            throw IllegalArgumentException("'${sourceFile.name}' already exists in the destination folder")
        }
        if (!sourceFile.renameTo(destinationFile)) {
            restoreExisting()
            throw Exception("Failed to move file")
        }

        val newUri = destinationFile.absolutePath
        try {
            fileDao.replaceFileAt(
                replacedFileId = replacedRow?.fileId,
                replacedCopy = replacedCopy,
                fileId = file.fileId,
                newName = destinationFile.name,
                newUri = newUri,
                newParentUri = destinationPath,
                newRelativePath = FilePathUtils.getRelativePath(newUri, scanFolderResolver.getScanFolderPath())
            )
        } catch (_: Exception) {
            destinationFile.renameTo(sourceFile)
            restoreExisting()
            throw Exception("Database update failed. File move rolled back.")
        }

        if (setAside != null && !setAside.delete()) {
            // the move itself is done; the leftover is a hidden file the next scan lists
            Log.e(logTag, "Could not delete a replaced file")
        }
        if (replacedFileId != null && replacedCopy == null) thumbnailRepository.deleteThumbnail(replacedFileId)
        replacedRow?.let {
            val operation = replacedCopy?.let { copy -> FileOperation.Moved(copy.parentUri) } ?: FileOperation.Deleted
            cacheManager.invalidateFileOperation(it, operation)
        }
        cacheManager.invalidateFileOperation(file, FileOperation.Moved(destinationUri))
    }
}

/** A rebuild, a sync or a move into or out of the encrypted folder is running. */
class LibraryBusyException : IllegalStateException("The library is busy with other work")

/** A rename would land on a name another entry in the folder already has (compared ignoring case). */
class FileNameTakenException(val fileName: String) :
    IllegalArgumentException("'$fileName' already exists in this folder")

/** A new name that is blank, "." or "..", or holds a separator, which would move the entry to another folder. */
class InvalidNameException : IllegalArgumentException("Invalid name")

/** Refuses a name that cannot be one entry inside the current folder, and the encrypted folder's name. */
internal fun requireValidEntryName(name: String) {
    if (name.isBlank() || name == "." || name == ".." || name.contains(File.separatorChar)) {
        throw InvalidNameException()
    }
    requireNameNotReserved(name)
}

/**
 * The one place a scanned file becomes a row, shared by rebuild and sync so they cannot drift.
 * relativePath uses the scan's formula (relative to the scan folder), see docs/data-layer.md.
 */
internal fun buildFileEntity(file: File, rootFolderPath: String, fileId: String): FileEntity =
    DiskEntry.of(file, rootFolderPath).toEntity(fileId)

/** The directory row for [directory], built exactly as the scan builds it. */
internal fun buildDirectoryEntity(directory: File): DirectoryEntity = DirectoryEntity(
    uri = directory.absolutePath,
    name = directory.name,
    parentUri = directory.parent,
    createdTime = directory.lastModified(),
    modifiedTime = directory.lastModified(),
    size = 0 // Directories do not have a meaningful size
)
