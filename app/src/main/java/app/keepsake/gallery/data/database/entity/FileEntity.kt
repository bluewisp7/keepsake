package app.keepsake.gallery.data.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Project: Keepsake
 * File: FileEntity
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Entity(
    tableName = "files",
    indices = [
        // Composite unique index
        Index(value = ["parentUri", "name"], unique = true)
    ]
)
data class FileEntity(
    // Unique identifier based on file content
    @PrimaryKey val fileId: String,
    val uri: String,
    val name: String,
    val mimeType: String,
    val parentUri: String,
    val relativePath: String,
    val createdTime: Long,
    val modifiedTime: Long,
    val size: Long
)
