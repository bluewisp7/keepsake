package app.keepsake.gallery.data.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Project: Keepsake
 * File: DirectoryEntity
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Entity(tableName = "directories")
data class DirectoryEntity(
    @PrimaryKey val uri: String,
    val name: String,
    val parentUri: String?,
    val createdTime: Long?,
    val modifiedTime: Long?,
    val size: Long
) {
    // Non-persisted fields, initialized with default values
    @Transient
    var subDirectories: MutableList<DirectoryEntity> = mutableListOf()

    @Transient
    var files: MutableList<FileEntity> = mutableListOf()
}
