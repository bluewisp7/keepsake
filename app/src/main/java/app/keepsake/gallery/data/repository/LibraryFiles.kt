package app.keepsake.gallery.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.paging.InvalidatingPagingSourceFactory
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.database.dao.FileTagCrossRefDao
import app.keepsake.gallery.data.database.dao.TagDao
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.database.entity.TagFileCount
import app.keepsake.gallery.data.encrypted.EncryptedItem
import app.keepsake.gallery.data.encrypted.EncryptedMediaUri
import app.keepsake.gallery.data.enums.SortOrder
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.FilePathUtils
import app.keepsake.gallery.utils.dataOrDefaults
import app.keepsake.gallery.utils.editOrLog
import app.keepsake.gallery.utils.encryptedId
import app.keepsake.gallery.utils.isEncrypted
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Some encrypted files were not deleted; the rest were. */
class EncryptedDeleteFailedException(val count: Int) : Exception("Encrypted files were not deleted")

/**
 * Project: Keepsake
 * File: LibraryFiles
 *
 * The files every screen lists: the library's own, and next to them the encrypted ones while their
 * folders are open and the user wants them shown. The two meet only here, in memory. An encrypted
 * file never gets a row, so once the folders lock nothing of it is left in the database.
 *
 * An encrypted file looks like any other [FileEntity], with [EncryptedMediaUri] as its uri and the
 * folder it came from as its parent. Its fileId is the real one, so tags work as for plain files.
 * A plain file and an encrypted one can have the same content and then the same fileId: tell files
 * apart by uri (or listId), never by fileId.
 *
 * While nothing encrypted is shown every read goes straight to Room, as it did before.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryFiles internal constructor(
    private val fileRepository: FileRepository,
    private val tagRepository: TagRepository,
    private val encryptedItemRepository: EncryptedItemRepository,
    private val scanFolderResolver: ScanFolderResolver,
    private val fileDao: FileDao,
    private val tagDao: TagDao,
    private val fileTagCrossRefDao: FileTagCrossRefDao,
    private val dataStore: DataStore<Preferences>,
    dispatcher: CoroutineDispatcher
) {
    // the dispatcher is a seam for tests; Hilt uses this one
    @Inject constructor(
        fileRepository: FileRepository,
        tagRepository: TagRepository,
        encryptedItemRepository: EncryptedItemRepository,
        scanFolderResolver: ScanFolderResolver,
        fileDao: FileDao,
        tagDao: TagDao,
        fileTagCrossRefDao: FileTagCrossRefDao,
        dataStore: DataStore<Preferences>
    ) : this(
        fileRepository, tagRepository, encryptedItemRepository, scanFolderResolver, fileDao, tagDao,
        fileTagCrossRefDao, dataStore, Dispatchers.Default
    )

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val workDispatcher = dispatcher

    private val showEncryptedKey = booleanPreferencesKey("show_encrypted_in_library")

    /** Whether encrypted files are listed with the others while they are unlocked. On unless switched off. */
    val showsEncrypted: Flow<Boolean> =
        dataStore.dataOrDefaults(logTag).map { it[showEncryptedKey] ?: true }.distinctUntilChanged()

    suspend fun setShowsEncrypted(isShown: Boolean) = dataStore.editOrLog(logTag) { it[showEncryptedKey] = isShown }

    /** Everything in the encrypted folder while it is open, whether or not it is listed. */
    private val unlockedFiles: Flow<List<FileEntity>> = encryptedItemRepository.items
        .map { items -> if (items.isEmpty()) emptyList() else asLibraryFiles(items) }

    /** The encrypted files the lists show now, those with a hidden tag included; empty while locked. */
    val encryptedFiles: StateFlow<List<FileEntity>> =
        combine(unlockedFiles, showsEncrypted) { files, isShown -> if (isShown) files else emptyList() }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private suspend fun asLibraryFiles(items: List<EncryptedItem>): List<FileEntity> {
        val scanFolder = scanFolderResolver.getScanFolderPath() ?: return emptyList()
        return items.map { it.toLibraryFile(scanFolder) }
    }

    // ====== every file ======

    fun pagedFiles(sortOrder: SortOrder): Flow<PagingData<FileWithTags>> = encryptedFiles
        .map { it.isEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { onlyPlain ->
            if (onlyPlain) fileRepository.getFileWithTagsListExcludingHidden(sortOrder) else pagedWithEncrypted(sortOrder)
        }

    private fun pagedWithEncrypted(sortOrder: SortOrder): Flow<PagingData<FileWithTags>> = channelFlow {
        val files = AtomicReference<List<FileEntity>>(emptyList())
        val isLoaded = CompletableDeferred<Unit>()
        val sources = InvalidatingPagingSourceFactory { FileListPagingSource(files.get(), ::withTags) }
        launch {
            // also emits when only tags changed, and then the pages have to be read again too
            observeFiles(sortOrder).collect { latest ->
                files.set(latest)
                if (!isLoaded.complete(Unit)) sources.invalidate()
            }
        }
        isLoaded.await()
        Pager(PAGING_CONFIG, pagingSourceFactory = sources).flow.collect { send(it) }
    }

    /** Every file [pagedFiles] pages through, in the same order. */
    fun observeFiles(sortOrder: SortOrder): Flow<List<FileEntity>> =
        combine(fileRepository.observeFilesExcludingHidden(sortOrder), encryptedFiles) { plain, encrypted ->
            if (encrypted.isEmpty()) plain
            else mergeSorted(plain, withoutHidden(encrypted), sortOrder.comparator())
        }.conflate().flowOn(workDispatcher)

    suspend fun getAllFiles(): List<FileEntity> =
        fileRepository.getAllFilesExcludingHidden() + withoutHidden(encryptedFiles.value)

    suspend fun getUntaggedFiles(): List<FileEntity> {
        val plain = fileRepository.getAllUntaggedFiles()
        val encrypted = encryptedFiles.value
        if (encrypted.isEmpty()) return plain
        val taggedIds = linksOf(encrypted).mapTo(HashSet()) { it.fileId }
        return plain + encrypted.filterNot { it.fileId in taggedIds }
    }

    private suspend fun withoutHidden(files: List<FileEntity>): List<FileEntity> {
        if (files.isEmpty()) return files
        val hiddenIds = fileTagCrossRefDao.getFileIdsWithHiddenTagsExcept(emptySet()).toHashSet()
        return files.filterNot { it.fileId in hiddenIds }
    }

    // ====== by folder, by tag, one file ======

    suspend fun getFilesWithTagsInDirectory(directoryUri: String): List<FileWithTags> =
        fileRepository.getFilesWithTagsByDirectoryUri(directoryUri) +
            withTags(encryptedFiles.value.filter { it.parentUri == directoryUri })

    /** The listed encrypted files that came from one of [directoryUris]. */
    fun encryptedFilesIn(directoryUris: Collection<String>): List<FileEntity> {
        val uris = directoryUris.toHashSet()
        return encryptedFiles.value.filter { it.parentUri in uris }
    }

    /** See [TagRepository.searchFilesByTags]. */
    suspend fun searchFilesByTags(
        includeTerms: List<String>,
        excludeTerms: List<String> = emptyList(),
        matchAllIncluded: Boolean
    ): List<FileEntity> {
        val plain = tagRepository.searchFilesByTags(includeTerms, excludeTerms, matchAllIncluded)
        val encrypted = encryptedFiles.value
        if (encrypted.isEmpty()) return plain
        val matchingIds = tagRepository.searchFileIdsByTags(includeTerms, excludeTerms, matchAllIncluded)
        return plain + encrypted.filter { it.fileId in matchingIds }
    }

    /** The file at [uri] as it is now, or null when it is gone or locked. */
    suspend fun getFileWithTags(fileId: String, uri: String): FileWithTags? {
        val encryptedId = EncryptedMediaUri.idOf(uri) ?: return tagRepository.getFileWithTagsById(fileId)
        val item = encryptedItemRepository.items.value.firstOrNull { it.id == encryptedId } ?: return null
        return asLibraryFiles(listOf(item)).singleOrNull()?.let { withTags(listOf(it)).single() }
    }

    suspend fun getFileWithTags(file: FileEntity): FileWithTags? = getFileWithTags(file.fileId, file.uri)

    /** For callers that know only the uri. */
    suspend fun getFileWithTagsByUri(uri: String): FileWithTags? =
        if (EncryptedMediaUri.idOf(uri) == null) tagRepository.getFileWithTagsByUri(uri) else getFileWithTags("", uri)

    /** Files per tag, the listed encrypted ones counted like the others. */
    fun fileCountPerTag(): Flow<List<TagFileCount>> =
        combine(tagRepository.getFileCountPerTag(), encryptedFiles) { counts, encrypted ->
            if (encrypted.isEmpty()) return@combine counts
            val links = linksOf(encrypted)
            val filesPerId = encrypted.groupingBy { it.fileId }.eachCount()
            val idsWithRow = filesPerId.keys.chunked(QUERY_CHUNK_SIZE)
                .flatMapTo(HashSet()) { ids -> fileDao.getFilesByIds(ids).map { it.fileId } }
            addEncryptedToCounts(counts, links, filesPerId, idsWithRow)
        }.conflate().flowOn(workDispatcher)

    private suspend fun linksOf(files: Collection<FileEntity>): List<FileTagCrossRef> =
        files.map { it.fileId }.distinct().chunked(QUERY_CHUNK_SIZE).flatMap { fileTagCrossRefDao.getLinksOfFiles(it) }

    private suspend fun withTags(files: List<FileEntity>): List<FileWithTags> {
        if (files.isEmpty()) return emptyList()
        val tags: Map<String, List<TagEntity>> = files.map { it.fileId }.distinct().chunked(QUERY_CHUNK_SIZE)
            .flatMap { tagDao.getTagLinksForFiles(it) }
            .groupBy({ it.fileId }, { it.tag })
        return files.map { FileWithTags(it, tags[it.fileId].orEmpty()) }
    }

    /** Width by height of the unlocked photos and videos, by uri, as far as it was stored. */
    fun encryptedAspectRatios(): Map<String, Float> = buildMap {
        encryptedItemRepository.items.value.forEach { item ->
            val width = item.metadata.width ?: return@forEach
            val height = item.metadata.height ?: return@forEach
            put(EncryptedMediaUri.of(item.id), width.toFloat() / height)
        }
    }

    // ====== changes ======

    /**
     * Deletes plain and encrypted files; the result is what [FileRepository.deleteFiles] says about
     * remaining plain copies. One kind failing does not keep the other from being deleted.
     */
    suspend fun deleteFiles(files: List<FileEntity>): List<FileEntity> {
        val (encrypted, plain) = files.partition { it.isEncrypted }
        var failure: Exception? = null
        var remainingCopies = emptyList<FileEntity>()
        if (plain.isNotEmpty()) {
            try {
                remainingCopies = keepingEncryptedTags(plain.map { it.fileId }) { fileRepository.deleteFiles(plain) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e
            }
        }
        if (encrypted.isNotEmpty()) {
            val result = encryptedItemRepository.delete(encrypted.mapNotNull { it.encryptedId })
            val notDeleted = result.skipped.size + result.failed.size
            if (notDeleted > 0 && failure == null) failure = EncryptedDeleteFailedException(notDeleted)
        }
        failure?.let { throw it }
        return remainingCopies
    }

    /** Makes the encrypted [files] ordinary files again, in the folders they came from. */
    suspend fun moveBackToLibrary(files: List<FileEntity>): EncryptedBatchResult =
        encryptedItemRepository.moveOut(files.mapNotNull { it.encryptedId })

    /**
     * Runs a [change] to plain files that can delete tag links. Deleting the last plain copy of a
     * file takes its links along, but an unlocked encrypted copy still needs them. [fileIds] are the
     * files concerned, null when they are not known beforehand.
     */
    suspend fun <T> keepingEncryptedTags(fileIds: Collection<String>? = null, change: suspend () -> T): T {
        val encryptedIds = encryptedItemRepository.items.value.mapTo(HashSet()) { it.metadata.fileId }
        if (fileIds != null) encryptedIds.retainAll(fileIds.toHashSet())
        if (encryptedIds.isEmpty()) return change()
        val links = encryptedIds.chunked(QUERY_CHUNK_SIZE).flatMap { fileTagCrossRefDao.getLinksOfFiles(it) }
        try {
            return change()
        } finally {
            withContext(NonCancellable) {
                // a link can't be stored for a tag that was deleted meanwhile
                val tagIds = links.map { it.tagId }.distinct().filterTo(HashSet()) { tagDao.getTagById(it) != null }
                links.filter { it.tagId in tagIds }.chunked(QUERY_CHUNK_SIZE)
                    .forEach { fileTagCrossRefDao.insertFileTagCrossRefs(it) }
            }
        }
    }

    private companion object {
        const val logTag = "LibraryFiles"

        // SQLite caps the number of bound variables
        const val QUERY_CHUNK_SIZE = 500

        val PAGING_CONFIG = PagingConfig(
            pageSize = AppConstants.FILE_LIST_PAGE_SIZE,
            enablePlaceholders = true,
            jumpThreshold = AppConstants.FILE_LIST_JUMP_THRESHOLD,
            initialLoadSize = AppConstants.FILE_LIST_INITIAL_LOAD_SIZE,
            prefetchDistance = AppConstants.FILE_LIST_PREFETCH_DISTANCE
        )
    }
}

/** The row a scan would write for the file, had it stayed plain, except for its uri. */
internal fun EncryptedItem.toLibraryFile(scanFolderPath: String): FileEntity {
    val folder = if (metadata.originalFolder.isEmpty()) File(scanFolderPath) else File(scanFolderPath, metadata.originalFolder)
    return FileEntity(
        fileId = metadata.fileId,
        uri = EncryptedMediaUri.of(id),
        name = metadata.name,
        mimeType = metadata.mimeType,
        parentUri = folder.absolutePath,
        relativePath = FilePathUtils.getRelativePath(File(folder, metadata.name).absolutePath, scanFolderPath),
        createdTime = metadata.modifiedTime,
        modifiedTime = metadata.modifiedTime,
        size = metadata.size
    )
}

/** [plain] is sorted already and keeps its order, also among files that sort the same. */
internal fun mergeSorted(
    plain: List<FileEntity>,
    encrypted: List<FileEntity>,
    comparator: Comparator<FileEntity>
): List<FileEntity> {
    val sortedEncrypted = encrypted.sortedWith(comparator)
    val merged = ArrayList<FileEntity>(plain.size + sortedEncrypted.size)
    var next = 0
    for (file in plain) {
        while (next < sortedEncrypted.size && comparator.compare(sortedEncrypted[next], file) < 0) merged += sortedEncrypted[next++]
        merged += file
    }
    while (next < sortedEncrypted.size) merged += sortedEncrypted[next++]
    return merged
}

/** The order of the ORDER BY that FileDao.observeFilesExcludingHidden uses. */
internal fun SortOrder.comparator(): Comparator<FileEntity> = when (this) {
    SortOrder.CREATED_TIME_NEWEST -> compareByDescending { it.createdTime }
    SortOrder.CREATED_TIME_OLDEST -> compareBy { it.createdTime }
    SortOrder.MODIFIED_TIME_NEWEST -> compareByDescending { it.modifiedTime }
    SortOrder.MODIFIED_TIME_OLDEST -> compareBy { it.modifiedTime }
    SortOrder.NAME_ASCENDING -> compareBy { it.name }
    SortOrder.NAME_DESCENDING -> compareByDescending { it.name }
    SortOrder.SIZE_LARGEST -> compareByDescending { it.size }
    SortOrder.SIZE_SMALLEST -> compareBy { it.size }
}

/**
 * [counts] with the encrypted files added: [filesPerId] says how many of them have which fileId, and
 * [idsWithRow] which of those ids a plain file has too, so they were never among the absent ones.
 */
internal fun addEncryptedToCounts(
    counts: List<TagFileCount>,
    links: List<FileTagCrossRef>,
    filesPerId: Map<String, Int>,
    idsWithRow: Set<String>
): List<TagFileCount> {
    val linksPerTag = links.groupBy { it.tagId }
    return counts.map { count ->
        val ofTag = linksPerTag[count.tagId] ?: return@map count
        count.copy(
            fileCount = count.fileCount + ofTag.sumOf { filesPerId[it.fileId] ?: 0 },
            absentFileCount = (count.absentFileCount - ofTag.count { it.fileId !in idsWithRow }).coerceAtLeast(0)
        )
    }
}
