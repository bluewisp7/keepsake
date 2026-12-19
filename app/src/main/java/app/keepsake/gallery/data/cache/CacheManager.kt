package app.keepsake.gallery.data.cache

import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import android.util.LruCache
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Project: Keepsake
 * File: CacheManager
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Singleton
class CacheManager @Inject constructor() {

    // Thread-safe caches with proper size limits
    private val fileCache = ThreadSafeLruCache<String, List<FileEntity>>(maxSize = 50) // 50 lists
    private val directoryCache = ThreadSafeLruCache<String, List<DirectoryEntity>>(maxSize = 20) // 20 lists
    // one list per folder, each can hold thousands of rows; an evicted folder is simply fetched again
    private val directoryFilesCache = ThreadSafeLruCache<String, List<FileWithTags>>(maxSize = DIRECTORY_FILES_CACHE_SIZE)
    // file hashes in front of the FileHashCache table, which is the real hash cache. A rebuild
    // hashes every file once, so unbounded this kept one entry per library file until the next
    // sync; a miss only costs a Room lookup. android.util.LruCache is synchronized, so no mutex
    private val hashCache = LruCache<String, String>(HASH_CACHE_SIZE)

    // Cache invalidation events
    private val _cacheEvents = MutableSharedFlow<CacheEvent>()

    // Locks for complex operations
    private val fetchLocks = ConcurrentHashMap<String, Mutex>()

    // ========================================
    // FILE CACHE OPERATIONS
    // ========================================

    suspend fun getFiles(key: String): List<FileEntity>? {
        return fileCache.get(key)
    }

    suspend fun putFiles(key: String, files: List<FileEntity>) {
        fileCache.put(key, files)
        emitCacheEvent(CacheEvent.FilesUpdated(key))
    }

    suspend fun invalidateFiles(key: String) {
        fileCache.remove(key)
        emitCacheEvent(CacheEvent.FilesInvalidated(key))
    }

    // ========================================
    // DIRECTORY CACHE OPERATIONS
    // ========================================

    suspend fun getDirectories(key: String): List<DirectoryEntity>? {
        return directoryCache.get(key)
    }

    suspend fun putDirectories(key: String, directories: List<DirectoryEntity>) {
        directoryCache.put(key, directories)
        emitCacheEvent(CacheEvent.DirectoriesUpdated(key))
    }

    suspend fun invalidateDirectories(key: String) {
        directoryCache.remove(key)
        emitCacheEvent(CacheEvent.DirectoriesInvalidated(key))
    }

    // ========================================
    // DIRECTORY FILES CACHE (Most Used)
    // ========================================

    suspend fun invalidateDirectoryFiles(directoryUri: String) {
        directoryFilesCache.remove(directoryUri)
        emitCacheEvent(CacheEvent.DirectoryFilesInvalidated(directoryUri))
    }

    /**
     * Get directory files with atomic fetch-if-missing
     */
    suspend fun getOrFetchDirectoryFiles(
        directoryUri: String,
        fetcher: suspend () -> List<FileWithTags>
    ): List<FileWithTags> {
        // Quick check first
        directoryFilesCache.get(directoryUri)?.let { return it }

        // Use per-directory lock to prevent duplicate fetching
        val lock = fetchLocks.computeIfAbsent(directoryUri) { Mutex() }

        return lock.withLock {
            try {
                // Double-check after acquiring lock
                directoryFilesCache.get(directoryUri) ?: run {
                    val fetchedFiles = fetcher()
                    directoryFilesCache.put(directoryUri, fetchedFiles)
                    emitCacheEvent(CacheEvent.DirectoryFilesUpdated(directoryUri))
                    fetchedFiles
                }
            } finally {
                // also when the fetcher throws, or a failing folder keeps its lock forever; only this
                // lock, since a caller that came after the removal may already hold a newer one
                fetchLocks.remove(directoryUri, lock)
            }
        }
    }

    // ========================================
    // HASH CACHE OPERATIONS
    // ========================================

    fun getHash(cacheKey: String): String? {
        return hashCache.get(cacheKey)
    }

    fun putHash(cacheKey: String, hash: String) {
        hashCache.put(cacheKey, hash)
    }

    // ========================================
    // BULK INVALIDATION (For File Operations)
    // ========================================

    suspend fun invalidateFileOperation(
        fileEntity: FileEntity,
        operation: FileOperation
    ) {
        when (operation) {
            is FileOperation.Deleted -> {
                invalidateDirectoryFiles(fileEntity.parentUri)
                invalidateFiles("all_files")
            }
            is FileOperation.Moved -> {
                invalidateDirectoryFiles(fileEntity.parentUri) // Old location
                invalidateDirectoryFiles(operation.newParentUri) // New location
                invalidateFiles("all_files")
            }
            is FileOperation.Renamed -> {
                invalidateDirectoryFiles(fileEntity.parentUri)
                invalidateFiles("all_files")
            }
            is FileOperation.Tagged -> {
                invalidateDirectoryFiles(fileEntity.parentUri)
            }
        }
    }

    /**
     * Folder moves, renames and deletes change the uri of every directory and file beneath the folder,
     * so per-directory invalidation is not enough; drop everything that is keyed by directory or file list.
     */
    suspend fun invalidateAllDirectoryData() {
        directoryFilesCache.clear()
        invalidateDirectories("all_directories")
        invalidateFiles("all_files")
    }

    // ========================================
    // COMPLETE CACHE CLEAR
    // ========================================

    suspend fun clearAllCaches() {
        fileCache.clear()
        directoryCache.clear()
        directoryFilesCache.clear()
        hashCache.evictAll()
        fetchLocks.clear()
        emitCacheEvent(CacheEvent.AllCachesCleared)
    }

    // ========================================
    // CACHE STATISTICS (For Debugging)
    // ========================================

    fun getCacheStats(): CacheStats {
        return CacheStats(
            filesCacheSize = fileCache.size(),
            directoriesCacheSize = directoryCache.size(),
            directoryFilesCacheSize = directoryFilesCache.size(),
            hashCacheSize = hashCache.size(),
            activeFetchLocks = fetchLocks.size
        )
    }

    private suspend fun emitCacheEvent(event: CacheEvent) {
        _cacheEvents.emit(event)
    }

    companion object {
        const val DIRECTORY_FILES_CACHE_SIZE = 50
        const val HASH_CACHE_SIZE = 1000
    }
}
