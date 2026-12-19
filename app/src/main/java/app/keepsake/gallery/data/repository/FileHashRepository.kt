package app.keepsake.gallery.data.repository

import app.keepsake.gallery.data.cache.CacheManager
import app.keepsake.gallery.data.database.dao.FileHashCacheDao
import app.keepsake.gallery.data.database.entity.FileHashCacheEntity
import app.keepsake.gallery.utils.AppLog as Log
import app.keepsake.gallery.utils.FileHashUtils
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Project: Keepsake
 * File: FileHashRepository
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Singleton
class FileHashRepository @Inject constructor(
    private val fileHashCacheDao: FileHashCacheDao,
    private val cacheManager: CacheManager
) {
    private val logTag = "FileHashRepository"

    suspend fun getFileHash(file: File): String {
        val cacheKey = "${file.absolutePath}-${file.lastModified()}"

        // 1. Check centralized in-memory cache
        cacheManager.getHash(cacheKey)?.let {
            Log.d(logTag, "Hash retrieved from centralized cache")
            return it
        }

        // 2. Check database cache
        val cachedHash = fileHashCacheDao.getHash(cacheKey)
        if (cachedHash != null) {
            // Store in centralized cache for faster next access
            cacheManager.putHash(cacheKey, cachedHash)
            return cachedHash
        }

        // 3. Calculate hash
        val calculatedHash = FileHashUtils.calculateFileHash(file)

        // 4. Store in both caches
        val cacheEntity = FileHashCacheEntity(cacheKey, calculatedHash)
        try {
            fileHashCacheDao.insertHash(cacheEntity)
            cacheManager.putHash(cacheKey, calculatedHash)
        } catch (e: Exception) {
            Log.e(logTag, "Error storing hash: ${e.message}")
        }

        return calculatedHash
    }

    /** The hash the caches hold for [file] at its current path and last-modified time; never reads the file. */
    suspend fun getCachedHash(file: File): String? {
        val cacheKey = "${file.absolutePath}-${file.lastModified()}"
        return cacheManager.getHash(cacheKey) ?: fileHashCacheDao.getHash(cacheKey)
    }

    suspend fun clearAllCaches() {
        try {
            fileHashCacheDao.clearAll()
            // Hash cache clearing is handled by centralized cache manager
            Log.d(logTag, "All hash caches cleared.")
        } catch (e: Exception) {
            Log.e(logTag, "Error clearing caches: ${e.message}")
        }
    }
}
