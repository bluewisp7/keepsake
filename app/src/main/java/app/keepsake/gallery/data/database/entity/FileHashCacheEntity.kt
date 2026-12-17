package app.keepsake.gallery.data.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Project: Keepsake
 * File: FileHashCacheEntity
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Entity(tableName = "file_hash_cache")
data class FileHashCacheEntity(
    @PrimaryKey val cacheKey: String,
    val hash: String
)
