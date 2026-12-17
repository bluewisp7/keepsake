package app.keepsake.gallery.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.keepsake.gallery.data.database.entity.FileHashCacheEntity

/**
 * Project: Keepsake
 * File: FileHashCacheDao
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Dao
interface FileHashCacheDao {
    @Query("SELECT hash FROM file_hash_cache WHERE cacheKey = :cacheKey")
    suspend fun getHash(cacheKey: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHash(cache: FileHashCacheEntity)

    @Query("DELETE FROM file_hash_cache")
    suspend fun clearAll()
}
