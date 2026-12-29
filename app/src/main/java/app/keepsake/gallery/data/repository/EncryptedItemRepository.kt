package app.keepsake.gallery.data.repository

import app.keepsake.gallery.data.backup.TagBackupFormat
import app.keepsake.gallery.data.cache.CacheManager
import app.keepsake.gallery.data.cache.FileOperation
import app.keepsake.gallery.data.database.dao.DirectoryDao
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.database.dao.FileTagCrossRefDao
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.encrypted.DestinationTakenException
import app.keepsake.gallery.data.encrypted.EncryptedDisk
import app.keepsake.gallery.data.encrypted.EncryptedFileException
import app.keepsake.gallery.data.encrypted.EncryptedFolderSession
import app.keepsake.gallery.data.encrypted.EncryptedFolderStore
import app.keepsake.gallery.data.encrypted.EncryptedItem
import app.keepsake.gallery.data.encrypted.EncryptedItemMetadata
import app.keepsake.gallery.data.encrypted.MediaDetails
import app.keepsake.gallery.data.encrypted.MediaDetailsReader
import app.keepsake.gallery.data.encrypted.NewEncryptedItem
import app.keepsake.gallery.data.encrypted.NotEnoughSpaceException
import app.keepsake.gallery.data.encrypted.SourceChangedException
import app.keepsake.gallery.data.repository.move.MoveConflictPlanner
import app.keepsake.gallery.utils.AppLog as Log
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** How far a batch is. Bytes count what was handled, so they move during a long video too. */
data class EncryptedBatchProgress(val filesDone: Int, val filesTotal: Int, val bytesDone: Long, val bytesTotal: Long)

/** Why a file stayed where it was. */
enum class NotMovedReason {
    /** A tag backup or a copy of the key file: needed when the encrypted folders can't be opened. */
    KEEPSAKE_BACKUP,

    /** The file or a folder above it has a name an encrypted item can't have. */
    INVALID_NAME,

    /** Not on disk any more, or no such item. */
    MISSING,

    /** Changed since the last scan or while it was being copied; a sync brings the library up to date. */
    CHANGED,
    NO_SPACE,

    /** The encrypted copy can't be opened, or no longer matches what was put in. */
    DAMAGED,

    /** The copy is complete, but the file it was made from could not be deleted. */
    COULD_NOT_DELETE,
    FAILED
}

data class NotMoved(val name: String, val reason: NotMovedReason)

/**
 * What a batch did. [readableCopies] are other identical files that are still in the library, where
 * anyone can open them.
 */
class EncryptedBatchResult(
    val done: List<EncryptedItem>,
    val skipped: List<NotMoved>,
    val failed: List<NotMoved>,
    val readableCopies: List<FileEntity> = emptyList()
) {
    companion object {
        /** One result for batches that ran one after another. */
        suspend fun of(results: List<EncryptedBatchResult>): EncryptedBatchResult = withContext(Dispatchers.IO) {
            EncryptedBatchResult(
                done = results.flatMap { it.done },
                skipped = results.flatMap { it.skipped },
                failed = results.flatMap { it.failed },
                // a later batch may have moved that very copy
                readableCopies = results.flatMap { it.readableCopies }.distinctBy { it.uri }.filter { File(it.uri).isFile }
            )
        }
    }
}

/** An encrypted item whose plain original is still at [originalPath], left by an interrupted move. */
class LeftoverOriginal(val item: EncryptedItem, val originalPath: String)

/**
 * Project: Keepsake
 * File: EncryptedItemRepository
 *
 * Moves files between the library and the encrypted folder, and holds the list of what is in it
 * while it is open.
 *
 * The order of every move: a complete copy that was read back from disk first, then the original
 * goes, then the library's row. So wherever it stops, at least one complete copy exists; what is
 * left over is found again by [leftoverOriginals], or by running the same move once more.
 *
 * Tag links are never touched by a move. They are keyed by fileId, which the content decides, so
 * they wait without a row and fit again when the file comes back.
 *
 * Batches run in a scope of their own: they finish when the screen that started them is gone, and
 * when the folders lock meanwhile, with the key they began with. Never log a name or a path.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Singleton
class EncryptedItemRepository @Inject constructor(
    private val session: EncryptedFolderSession,
    private val fileRepository: FileRepository,
    private val fileDao: FileDao,
    private val directoryDao: DirectoryDao,
    private val fileTagCrossRefDao: FileTagCrossRefDao,
    private val fileCopyFinder: FileCopyFinder,
    private val fileHashRepository: FileHashRepository,
    private val thumbnailRepository: ThumbnailRepository,
    private val scanFolderResolver: ScanFolderResolver,
    private val cacheManager: CacheManager,
    private val mediaDetailsReader: MediaDetailsReader,
    private val disk: EncryptedDisk
) {
    private val logTag = "EncryptedItemRepository"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The folder's content as far as it is known, also while a batch outlives the lock. */
    private class Content(
        val folder: File,
        val items: List<EncryptedItem>,
        val unreadableCount: Int,
        val leftovers: List<LeftoverOriginal> = emptyList()
    )

    private val contentLock = Any()
    private var content: Content? = null
    private var isBatchRunning = false

    // one change at a time on disk; a second batch is refused instead of queued
    private val isBusy = AtomicBoolean(false)
    private val folderMutex = Mutex()

    private val _items = MutableStateFlow<List<EncryptedItem>>(emptyList())
    /** Everything in the encrypted folder, unordered; empty while it is locked. */
    val items: StateFlow<List<EncryptedItem>> = _items.asStateFlow()

    private val _unreadableCount = MutableStateFlow(0)
    /** Items that are there but damaged, or whose description or content somebody deleted. */
    val unreadableCount: StateFlow<Int> = _unreadableCount.asStateFlow()

    private val _leftoverOriginals = MutableStateFlow<List<LeftoverOriginal>>(emptyList())
    /** Offer [finishLeftovers] for these, or [moveOut] to keep the plain file instead. */
    val leftoverOriginals: StateFlow<List<LeftoverOriginal>> = _leftoverOriginals.asStateFlow()

    private val _progress = MutableStateFlow<EncryptedBatchProgress?>(null)
    /** Null while nothing runs. */
    val progress: StateFlow<EncryptedBatchProgress?> = _progress.asStateFlow()

    init {
        scope.launch { session.isOpen.collect { isOpen -> if (isOpen) onOpened() else onLocked() } }
    }

    // ====== batches ======

    /**
     * Moves files of any kind into [folder] of the encrypted folders (empty for the top).
     *
     * @throws LibraryBusyException while a rebuild, a sync or another batch runs
     * @throws app.keepsake.gallery.data.encrypted.EncryptedFolderLockedException when locked
     */
    suspend fun moveIn(files: List<FileEntity>, folder: String): EncryptedBatchResult {
        if (!EncryptedItemMetadata.isValidFolder(folder)) throw InvalidNameException()
        val distinctFiles = files.distinctBy { it.uri }
        return runBatch({ workloadOf(distinctFiles) }) {
            distinctFiles.forEach { file -> moveInFile(file, folder) }
        }
    }

    /**
     * Moves every file of a library folder into [folder], under the folder's own name and with its
     * subfolders. The emptied folders stay, so the files can go back where they were.
     *
     * The disk says what is in the folder, not the rows: of identical copies only one has a row, and
     * it can be in another folder, and a file added since the last scan has none. A copy left
     * behind here would stay readable without anyone noticing.
     */
    suspend fun moveInDirectory(directory: DirectoryEntity, folder: String): EncryptedBatchResult {
        if (!EncryptedItemMetadata.isValidFolder(folder)) throw InvalidNameException()
        val top = File(directory.uri).absoluteFile
        var content = FolderContent()
        val measure: suspend (File) -> Workload = { scanFolder ->
            content = contentOf(top, scanFolder)
            workloadOf(content.files)
        }
        return runBatch(measure) {
            content.unreadable.forEach { fail(it.name, NotMovedReason.FAILED) }
            content.files.forEach { file ->
                val inside = File(file.uri).parentFile?.relativeTo(top)?.path.orEmpty()
                moveInFile(file, listOf(folder, top.name, inside).filter { it.isNotEmpty() }.joinToString("/"))
            }
        }
    }

    // tells other galleries to leave the folder alone; it has no content, and the emptied folder stays
    private fun isFolderMarker(name: String): Boolean = name.equals(".nomedia", ignoreCase = true)

    /** What lies in a library folder and its subfolders; [unreadable] files and folders could not be read. */
    private class FolderContent(val files: List<FileEntity> = emptyList(), val unreadable: List<File> = emptyList())

    private suspend fun contentOf(top: File, scanFolder: File): FolderContent {
        val rows = directoryDao.getFilesInSubtree(top.path + "/").filterNot { isFolderMarker(it.name) }.associateBy { it.uri }
        val files = mutableListOf<FileEntity>()
        val unreadable = mutableListOf<File>()
        val folders = ArrayDeque(listOf(top))
        while (folders.isNotEmpty()) {
            val current = folders.removeFirst()
            val children = current.listForScan()
            if (children == null) unreadable += current
            for (child in children.orEmpty().sortedBy { it.path }) {
                if (child.isDirectory) {
                    folders += child
                    continue
                }
                if (isFolderMarker(child.name)) continue
                try {
                    files += rows[child.path] ?: buildFileEntity(child, scanFolder.path, fileHashRepository.getFileHash(child))
                } catch (_: IOException) {
                    unreadable += child
                }
            }
        }
        // rows without their file: a move that was stopped right after the original was deleted
        val onDisk = files.mapTo(HashSet()) { it.uri } + unreadable.map { it.path }
        return FolderContent(files + rows.values.filterNot { it.uri in onDisk }, unreadable)
    }

    /**
     * Moves items back into the library: to [destination], or each to the folder it came from, or
     * the scan folder when that is gone. A taken name becomes "name (n).ext".
     *
     * @throws FileNotFoundException when [destination] is not a folder of the library
     */
    suspend fun moveOut(ids: List<String>, destination: String? = null): EncryptedBatchResult {
        val chosenFolder = destination?.let { File(it).absoluteFile }
        if (chosenFolder != null && !isLibraryFolder(chosenFolder, scanFolder())) {
            throw FileNotFoundException("Destination folder not found")
        }
        return runItemBatch(ids) { item ->
            val folder = chosenFolder
                ?: File(scanFolder, item.metadata.originalFolder).takeIf { isLibraryFolder(it, scanFolder) }
                ?: scanFolder
            moveOutItem(item, folder)
        }
    }

    /**
     * Deletes items for good. Their tag links go too, unless a plain file or another item has the
     * same content.
     */
    suspend fun delete(ids: List<String>): EncryptedBatchResult = runItemBatch(ids) { item ->
        store.remove(item.id)
        editItems { items -> items.filterNot { it.id == item.id } }
        done += item
        val fileId = item.metadata.fileId
        val isStillUsed = fileDao.getFilesByIds(listOf(fileId)).isNotEmpty() ||
            currentItems().any { it.metadata.fileId == fileId } ||
            fileCopyFinder.findCopy(fileId, deletedPath = "", copyCandidates) != null
        if (!isStillUsed) fileTagCrossRefDao.deleteFileTagCrossRefsByFileId(fileId)
    }

    /**
     * Finishes interrupted moves into the encrypted folder: deletes the originals, after checking
     * once more that the encrypted copy is complete and the original is the same file.
     */
    suspend fun finishLeftovers(ids: List<String>): EncryptedBatchResult = runItemBatch(ids) { item ->
        val original = File(scanFolder, item.metadata.originalFolder).resolve(item.metadata.name)
        if (!original.isFile) {
            fail(item.metadata.name, NotMovedReason.MISSING)
        } else if (!store.isIntact(item.id, ::onBytes)) {
            // the plain file is the only good copy: it stays
            fail(item.metadata.name, NotMovedReason.DAMAGED)
        } else if (!store.hasSameContent(item.id, original)) {
            fail(item.metadata.name, NotMovedReason.CHANGED)
        } else if (!disk.delete(original)) {
            fail(item.metadata.name, NotMovedReason.COULD_NOT_DELETE)
            return@runItemBatch
        } else {
            done += item
            forgetOriginal(item.metadata.fileId, original.path)
        }
        dropLeftover(item.id)
    }

    // ====== descriptions only ======

    /** @throws InvalidNameException when [newName] can't be a file name */
    suspend fun rename(id: String, newName: String) {
        if (!EncryptedItemMetadata.isValidName(newName)) throw InvalidNameException()
        requireNameNotReserved(newName)
        updateDescriptions(listOf(id)) { it.copy(name = newName) }
    }

    /** Moves items to another of the encrypted folders. */
    suspend fun moveToFolder(ids: List<String>, folder: String) {
        if (!EncryptedItemMetadata.isValidFolder(folder)) throw InvalidNameException()
        updateDescriptions(ids) { it.copy(folder = folder) }
    }

    private suspend fun updateDescriptions(ids: List<String>, change: (EncryptedItemMetadata) -> EncryptedItemMetadata) =
        exclusively { store ->
            var failure: IOException? = null
            for (id in ids.distinct()) {
                try {
                    val changed = change(store.readMetadata(id))
                    store.updateMetadata(id, changed)
                    editItems { items -> items.map { if (it.id == id) it.copy(metadata = changed) else it } }
                } catch (e: IOException) {
                    failure = e
                }
            }
            failure?.let { throw it }
        }

    // ====== one file ======

    private suspend fun Batch.moveInFile(file: FileEntity, folder: String) = forOneFile(file.name, file.size) {
        val source = File(file.uri)
        if (TagBackupFormat.isBackupFile(source.name)) {
            return@forOneFile skip(file.name, NotMovedReason.KEEPSAKE_BACKUP)
        }
        val originalFolder = originalFolderOf(source)
        val isUsable = EncryptedItemMetadata.isValidName(source.name) &&
            EncryptedItemMetadata.isValidFolder(folder) && EncryptedItemMetadata.isValidFolder(originalFolder)
        if (!isUsable || isInEncryptedFolder(source.path)) {
            return@forOneFile skip(file.name, NotMovedReason.INVALID_NAME)
        }

        val fromSamePlace = currentItems().filter {
            it.metadata.fileId == file.fileId && it.metadata.name == source.name &&
                it.metadata.originalFolder == originalFolder
        }
        if (!source.isFile) {
            // stopped right after the original was deleted: only the row is left to do
            val item = fromSamePlace.firstOrNull() ?: throw FileNotFoundException()
            done += item
            return@forOneFile forgetOriginal(file.fileId, source.path)
        }
        // the tags belong to the content the row was made for
        if (fileHashRepository.getFileHash(source) != file.fileId) throw SourceChangedException()

        // stopped before the original was deleted: the finished copy is used, once it proved complete
        val finished = fromSamePlace.firstOrNull { store.hasSameContent(it.id, source) && store.isIntact(it.id) }
        val item = finished ?: encrypt(source, file, folder, originalFolder)
        if (finished == null) {
            editItems { it + item }
        } else if (finished.metadata.folder != folder) {
            val moved = finished.copy(metadata = finished.metadata.copy(folder = folder))
            store.updateMetadata(finished.id, moved.metadata)
            editItems { items -> items.map { if (it.id == moved.id) moved else it } }
        }

        // the last look before the original goes. One that vanished by itself leaves the new copy as the only one
        val hasChanged = finished == null && source.exists() &&
            (source.length() != item.metadata.size || source.lastModified() != item.metadata.modifiedTime)
        if (hasChanged || !disk.delete(source)) {
            if (finished == null) {
                store.remove(item.id)
                editItems { items -> items.filterNot { it.id == item.id } }
            }
            val reason = if (hasChanged) NotMovedReason.CHANGED else NotMovedReason.COULD_NOT_DELETE
            return@forOneFile fail(file.name, reason)
        }
        done += currentItems().firstOrNull { it.id == item.id } ?: item
        dropLeftover(item.id)
        forgetOriginal(file.fileId, source.path)
    }

    private fun Batch.encrypt(
        source: File,
        file: FileEntity,
        folder: String,
        originalFolder: String
    ): EncryptedItem {
        val kind = mediaKindOf(file.mimeType)
        val details = kind?.let { mediaDetailsReader.read(source, isVideo = it == MediaKind.VIDEO) } ?: MediaDetails()
        val newItem = NewEncryptedItem(
            name = source.name,
            folder = folder,
            originalFolder = originalFolder,
            mimeType = file.mimeType,
            fileId = file.fileId,
            addedTime = System.currentTimeMillis(),
            width = details.width,
            height = details.height,
            durationMs = details.durationMs
        )
        return store.add(source, newItem, kind?.let { thumbnailOf(source, file.fileId, it) }, ::onBytes)
    }

    private fun thumbnailOf(source: File, fileId: String, kind: MediaKind): ByteArray? = try {
        thumbnailRepository.readThumbnail(fileId) ?: run {
            generateThumbnail(source, fileId, kind)
            thumbnailRepository.readThumbnail(fileId)
        }
    } catch (_: IOException) {
        null
    }

    private fun generateThumbnail(source: File, fileId: String, kind: MediaKind) = when (kind) {
        MediaKind.VIDEO -> thumbnailRepository.generateAndSaveVideoThumbnail(source, fileId)
        MediaKind.PHOTO -> thumbnailRepository.generateAndSaveImageThumbnail(source, fileId)
    }

    /** What has a picture to show; null for sound, documents, archives and the rest. */
    private enum class MediaKind { PHOTO, VIDEO }

    private fun mediaKindOf(mimeType: String): MediaKind? = when {
        mimeType.startsWith("image/") -> MediaKind.PHOTO
        mimeType.startsWith("video/") -> MediaKind.VIDEO
        else -> null
    }

    private suspend fun Batch.forgetOriginal(fileId: String, path: String) {
        // every empty file is "identical" to every other one, and there is nothing in it to read
        forgetPlainFile(fileId, path, copyCandidates)?.takeIf { it.size > 0 }?.let(readableCopies::add)
    }

    /**
     * Takes a plain file that is gone out of the library. Only its row goes, never its tag links.
     * When another identical copy is on disk the row moves there, as after a delete, the thumbnail
     * stays, and that copy is returned, because anyone can still open it.
     */
    private suspend fun forgetPlainFile(
        fileId: String,
        path: String,
        copyCandidates: FileCopyFinder.Candidates
    ): FileEntity? = try {
        val row = fileDao.getFilesByIds(listOf(fileId)).singleOrNull()
        if (row != null && row.uri != path && File(row.uri).isFile) {
            row
        } else {
            val copy = fileCopyFinder.findCopy(fileId, path, copyCandidates)
            if (copy == null) {
                fileDao.deleteFileById(fileId)
                thumbnailRepository.deleteThumbnail(fileId)
            } else if (row != null) {
                fileDao.updateFiles(listOf(copy))
            }
            val operation = copy?.let { FileOperation.Moved(it.parentUri) } ?: FileOperation.Deleted
            row?.let { cacheManager.invalidateFileOperation(it, operation) }
            copy
        }
    } catch (_: Exception) {
        // the file itself is safe; a row without a file goes with the next unlock or sync
        Log.e(logTag, "Could not update the library after a move")
        null
    }

    private suspend fun Batch.moveOutItem(item: EncryptedItem, folder: File) {
        val metadata = item.metadata
        val restored = restoreInto(folder, item)
        try {
            // fills the hash cache, so this file is found as a copy of others and a scan need not read it
            fileHashRepository.getFileHash(restored.file)
            addRow(restored.file, metadata.fileId)
        } catch (e: Exception) {
            // the item is still there; without its row the plain file would only be a stray
            if (restored.isNew) disk.delete(restored.file)
            throw e
        }
        try {
            val kind = mediaKindOf(metadata.mimeType)
            if (kind != null && !thumbnailRepository.thumbnailExists(metadata.fileId)) {
                val stored = store.readThumbnail(item.id)
                if (stored != null) thumbnailRepository.saveThumbnail(metadata.fileId, stored)
                else generateThumbnail(restored.file, metadata.fileId, kind)
            }
        } catch (_: IOException) {
            Log.e(logTag, "Could not store a thumbnail")
        }
        try {
            store.remove(item.id)
        } catch (_: IOException) {
            // out, but also still in: moving it out again finds the plain file and only removes the item
            return fail(metadata.name, NotMovedReason.COULD_NOT_DELETE)
        }
        editItems { items -> items.filterNot { it.id == item.id } }
        dropLeftover(item.id)
        done += item
    }

    private class Restored(val file: File, val isNew: Boolean)

    /** A free name in [folder], or the very file when an interrupted move already restored it. */
    private suspend fun Batch.restoreInto(folder: File, item: EncryptedItem): Restored {
        var name = item.metadata.name
        while (true) {
            // names compare ignoring case, as shared storage does
            val existing = folder.list().orEmpty().firstOrNull { it.equals(name, ignoreCase = true) }
            // a row whose file is gone still holds its name in the unique index
            val row = fileDao.getFileByParentAndName(folder.path, name)
            if (row == null || row.fileId == item.metadata.fileId) {
                if (existing != null && store.hasSameContent(item.id, File(folder, existing))) {
                    return Restored(File(folder, existing), isNew = false)
                }
                if (existing == null || existing == name) {
                    try {
                        val target = File(folder, name)
                        store.restore(item.id, target, ::onBytes)
                        return Restored(target, isNew = true)
                    } catch (_: DestinationTakenException) {
                    }
                }
            }
            name = MoveConflictPlanner.nextFreeName(name, listOf(name))
        }
    }

    private suspend fun Batch.addRow(file: File, fileId: String) {
        // of identical copies the one that has the row keeps it, as in a sync
        val current = fileDao.getFilesByIds(listOf(fileId)).singleOrNull()
        if (current != null && current.uri != file.path && File(current.uri).isFile) return
        val row = buildFileEntity(file, scanFolder.path, fileId)
        fileDao.insertFiles(listOf(row))
        cacheManager.invalidateFileOperation(row, FileOperation.Moved(row.parentUri))
    }

    private fun isLibraryFolder(folder: File, scanFolder: File): Boolean =
        (folder.path == scanFolder.path || folder.path.startsWith(scanFolder.path + File.separator)) &&
            folder.isDirectory && !isInEncryptedFolder(folder.path)

    private fun Batch.originalFolderOf(source: File): String {
        val parent = source.parent.orEmpty()
        return if (parent == scanFolder.path) "" else parent.removePrefix(scanFolder.path + File.separator)
    }

    // ====== running a batch ======

    private inner class Batch(
        val store: EncryptedFolderStore,
        val scanFolder: File,
        val copyCandidates: FileCopyFinder.Candidates,
        private val filesTotal: Int,
        private val bytesTotal: Long
    ) {
        val done = mutableListOf<EncryptedItem>()
        val readableCopies = mutableListOf<FileEntity>()
        private val skipped = mutableListOf<NotMoved>()
        private val failed = mutableListOf<NotMoved>()
        private var filesDone = 0
        private var bytesOfFinishedFiles = 0L
        private var bytesHandled = 0L

        fun skip(name: String, reason: NotMovedReason) {
            skipped += NotMoved(name, reason)
        }

        fun fail(name: String, reason: NotMovedReason) {
            failed += NotMoved(name, reason)
        }

        /** Every byte is handled twice, once written and once checked. */
        fun onBytes(count: Int) {
            bytesHandled += count
            report(bytesOfFinishedFiles + bytesHandled / 2)
        }

        /** Runs [work]; whatever goes wrong is this file's failure and the next one still gets its turn. */
        suspend fun forOneFile(name: String, size: Long, work: suspend () -> Unit) {
            try {
                work()
            } catch (e: Exception) {
                Log.e(logTag, "A file could not be moved: ${e.javaClass.simpleName}")
                fail(name, reasonOf(e))
            }
            filesDone++
            bytesOfFinishedFiles += size
            bytesHandled = 0
            report(bytesOfFinishedFiles)
        }

        fun report(bytesDone: Long) {
            // files that could not be read are counted only on the way
            _progress.value = EncryptedBatchProgress(
                filesDone, maxOf(filesTotal, filesDone), bytesDone, maxOf(bytesTotal, bytesDone)
            )
        }

        fun result() = EncryptedBatchResult(
            done, skipped, failed,
            // a later file of the batch may have been that very copy
            readableCopies.distinctBy { it.uri }.filter { File(it.uri).isFile }
        )

        private fun reasonOf(e: Exception): NotMovedReason = when (e) {
            is NotEnoughSpaceException -> NotMovedReason.NO_SPACE
            is SourceChangedException -> NotMovedReason.CHANGED
            is FileNotFoundException -> NotMovedReason.MISSING
            is EncryptedFileException -> NotMovedReason.DAMAGED
            else -> NotMovedReason.FAILED
        }
    }

    /** What a batch is about to handle, for the progress and the search for identical copies. */
    private class Workload(val files: Int, val bytes: Long, val fileIds: List<String>)

    private fun workloadOf(files: List<FileEntity>) =
        Workload(files.size, files.sumOf { it.size }, files.map { it.fileId })

    /** [measure] gets the scan folder and runs once the encrypted folder's content is known. */
    private suspend fun runBatch(measure: suspend (File) -> Workload, work: suspend Batch.() -> Unit): EncryptedBatchResult {
        val scanFolder = scanFolder()
        return exclusively { store ->
            fileRepository.withoutScans {
                val workload = measure(scanFolder)
                val candidates = fileCopyFinder.loadCandidates(workload.fileIds)
                val batch = Batch(store, scanFolder, candidates, workload.files, workload.bytes)
                batch.report(0)
                batch.work()
                batch.result()
            }
        }
    }

    private suspend fun runItemBatch(ids: List<String>, work: suspend Batch.(EncryptedItem) -> Unit): EncryptedBatchResult {
        val wanted = ids.toSet()
        var items = emptyMap<String, EncryptedItem>()
        val measure: suspend (File) -> Workload = {
            items = currentItems().filter { it.id in wanted }.associateBy { it.id }
            Workload(wanted.size, items.values.sumOf { it.metadata.size }, items.values.map { it.metadata.fileId })
        }
        return runBatch(measure) {
            for (id in wanted) {
                val item = items[id]
                if (item == null) fail(name = "", NotMovedReason.MISSING)
                else forOneFile(item.metadata.name, item.metadata.size) { work(item) }
            }
        }
    }

    /** One change at a time, with the key of this moment, to its end even when the caller is gone. */
    private suspend fun <T> exclusively(work: suspend (EncryptedFolderStore) -> T): T {
        val store = openStore()
        if (!isBusy.compareAndSet(false, true)) throw LibraryBusyException()
        return scope.async {
            try {
                folderMutex.withLock {
                    synchronized(contentLock) { isBatchRunning = true }
                    if (!isLoaded(store.folder)) load(store)
                    work(store)
                }
            } finally {
                synchronized(contentLock) {
                    isBatchRunning = false
                    if (!session.isOpen.value) content = null
                }
                _progress.value = null
                isBusy.set(false)
            }
        }.await()
    }

    private suspend fun scanFolder(): File =
        scanFolderResolver.getScanFolderPath()?.let { File(it).absoluteFile }
            ?: throw FileNotFoundException("The scan folder is not there")

    private fun openStore(): EncryptedFolderStore =
        session.withKey { folder, masterKey -> EncryptedFolderStore(folder, masterKey, disk) }

    // ====== content ======

    private suspend fun onOpened() {
        try {
            val store = openStore()
            // a batch that outlived the lock kept the list up to date
            if (!isLoaded(store.folder)) folderMutex.withLock { if (!isLoaded(store.folder)) load(store) }
        } catch (_: IOException) {
            Log.e(logTag, "Could not read the encrypted folder")
        }
        publish()
    }

    private fun onLocked() {
        synchronized(contentLock) { if (!isBatchRunning) content = null }
        publish()
    }

    private suspend fun load(store: EncryptedFolderStore) {
        val orphanCount = store.cleanUp().size
        val listing = store.list()
        synchronized(contentLock) {
            content = Content(store.folder, listing.items, listing.unreadableCount + orphanCount)
        }
        publish()
        val leftovers = findLeftovers(listing.items)
        editContent { Content(it.folder, it.items, it.unreadableCount, leftovers) }
    }

    /**
     * Compares the items with the library, after a move into the folder may have been interrupted:
     * reports originals that are still there, and takes out the row or the plain thumbnail of one
     * that is already gone.
     */
    private suspend fun findLeftovers(items: List<EncryptedItem>): List<LeftoverOriginal> {
        val scanFolder = scanFolderResolver.getScanFolderPath() ?: return emptyList()
        val leftovers = mutableListOf<LeftoverOriginal>()
        for (chunk in items.chunked(ROW_CHUNK_SIZE)) {
            val rows = fileDao.getFilesByIds(chunk.map { it.metadata.fileId }.distinct()).associateBy { it.fileId }
            for (item in chunk) {
                val fileId = item.metadata.fileId
                val original = File(scanFolder, item.metadata.originalFolder).resolve(item.metadata.name)
                val row = rows[fileId]
                when {
                    original.isFile -> if (isSameFile(original, item)) leftovers += LeftoverOriginal(item, original.path)
                    // a rebuild empties the table for a while, which says nothing about the files
                    fileRepository.isRebuilding.value -> Unit
                    row?.uri == original.path ->
                        forgetPlainFile(fileId, original.path, fileCopyFinder.loadCandidates(listOf(fileId)))
                    row == null && thumbnailRepository.thumbnailExists(fileId) ->
                        thumbnailRepository.deleteThumbnail(fileId)
                }
            }
        }
        return leftovers
    }

    // by the library's own hash, which is quick; finishLeftovers compares every byte
    private suspend fun isSameFile(original: File, item: EncryptedItem): Boolean = try {
        original.length() == item.metadata.size && fileHashRepository.getFileHash(original) == item.metadata.fileId
    } catch (_: Exception) {
        false
    }

    private fun isLoaded(folder: File): Boolean = synchronized(contentLock) { content?.folder == folder }

    private fun currentItems(): List<EncryptedItem> = synchronized(contentLock) { content?.items.orEmpty() }

    private fun editItems(change: (List<EncryptedItem>) -> List<EncryptedItem>) =
        editContent { Content(it.folder, change(it.items), it.unreadableCount, it.leftovers) }

    private fun dropLeftover(id: String) = editContent { current ->
        Content(current.folder, current.items, current.unreadableCount, current.leftovers.filterNot { it.item.id == id })
    }

    private fun editContent(change: (Content) -> Content) {
        synchronized(contentLock) { content = content?.let(change) }
        publish()
    }

    /** Shows the content only while the folder it belongs to is open. */
    private fun publish() = synchronized(contentLock) {
        val openFolder = try {
            session.withKey { folder, _ -> folder }
        } catch (_: IOException) {
            null
        }
        val shown = content?.takeIf { it.folder == openFolder }
        _items.value = shown?.items.orEmpty()
        _unreadableCount.value = shown?.unreadableCount ?: 0
        _leftoverOriginals.value = shown?.leftovers.orEmpty()
    }

    private companion object {
        // stays below SQLite's limit on bound variables
        const val ROW_CHUNK_SIZE = 500
    }
}
