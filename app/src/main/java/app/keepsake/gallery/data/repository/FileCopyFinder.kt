package app.keepsake.gallery.data.repository

import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.database.dao.FileHashCacheDao
import app.keepsake.gallery.data.database.entity.FileEntity
import java.io.File
import javax.inject.Inject

// stays below SQLite's limit on bound variables (999 before SQLite 3.32)
private const val HASH_LOOKUP_CHUNK_SIZE = 500

/**
 * Project: Keepsake
 *
 * Finds another byte-identical copy of a file. Identical files share one fileId and so one row,
 * which describes only one of them; when that one is deleted, the row (and with it the tags and the
 * thumbnail) belongs to a copy that is still on disk. Copies are known from the hash cache of
 * earlier scans, so a copy that was never scanned is not found. The disk is never walked.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
class FileCopyFinder @Inject constructor(
    private val fileHashCacheDao: FileHashCacheDao,
    private val fileDao: FileDao,
    private val scanFolderResolver: ScanFolderResolver
) {

    /** What the hash cache knows about some files; [findCopy] checks it against the disk. */
    class Candidates internal constructor(
        internal val scanFolderPath: String?,
        internal val cacheKeysByFileId: Map<String, List<String>>
    )

    /** Loaded once for a whole batch: the hash column has no index, so every query reads the full table. */
    suspend fun loadCandidates(fileIds: Collection<String>): Candidates = Candidates(
        scanFolderPath = scanFolderResolver.getScanFolderPath(),
        cacheKeysByFileId = fileIds.distinct().chunked(HASH_LOOKUP_CHUNK_SIZE)
            .flatMap { fileHashCacheDao.getByHashes(it) }
            .groupBy({ it.hash }, { it.cacheKey })
    )

    /**
     * The row [fileId] would have at another copy that is on disk now, built like the scan builds it,
     * or null when there is none. [deletedPath] is the copy that is going away.
     */
    suspend fun findCopy(fileId: String, deletedPath: String, candidates: Candidates): FileEntity? {
        val scanFolderPath = candidates.scanFolderPath?.trimEnd('/') ?: return null
        return candidates.cacheKeysByFileId[fileId].orEmpty()
            .flatMap(::parseCacheKey)
            .sortedBy { it.path }
            .firstOrNull { (path, lastModified) ->
                val file = File(path)
                !path.equals(deletedPath, ignoreCase = true) &&
                    path.startsWith(scanFolderPath + File.separator) && !isInEncryptedFolder(path) &&
                    // another time means the content may have changed since it was hashed
                    file.isFile && file.lastModified() == lastModified &&
                    fileDao.getFileByParentAndName(file.parent.orEmpty(), file.name) == null
            }
            ?.let { buildFileEntity(File(it.path), scanFolderPath, fileId) }
    }

    internal data class HashedPath(val path: String, val lastModified: Long)

    companion object {
        /**
         * Splits a "path-lastModified" key at its last dash. "a--5" can be "a" at -5 or "a-" at 5;
         * both are returned, and the file on disk decides.
         */
        internal fun parseCacheKey(cacheKey: String): List<HashedPath> {
            val dash = cacheKey.lastIndexOf('-')
            val lastModified = cacheKey.substring(dash + 1).toLongOrNull()
            if (dash <= 0 || lastModified == null) return emptyList()
            val path = cacheKey.substring(0, dash)
            return if (path.endsWith('-')) {
                listOf(HashedPath(path.dropLast(1), -lastModified), HashedPath(path, lastModified))
            } else listOf(HashedPath(path, lastModified))
        }
    }
}
