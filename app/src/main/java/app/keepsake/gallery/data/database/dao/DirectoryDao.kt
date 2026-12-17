package app.keepsake.gallery.data.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity

/** New location of one directory row when its folder is moved or renamed. */
data class DirectoryRelocation(
    val oldUri: String,
    val newUri: String,
    val newName: String,
    val newParentUri: String?
)

/** New location of one file row when a folder above it is moved or renamed. */
data class FileRelocation(
    val fileId: String,
    val newUri: String,
    val newParentUri: String,
    val newRelativePath: String
)

/**
 * Project: Keepsake
 * File: DirectoryDao
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Dao
interface DirectoryDao {
    // Insert, update, delete, and query directories
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDirectories(directories: List<DirectoryEntity>)

    @Query("SELECT * FROM directories")
    suspend fun getAllDirectories(): List<DirectoryEntity>

    @Query("SELECT * FROM directories WHERE parentUri = :directoryUri ORDER BY name ASC")
    suspend fun getSubDirectories(directoryUri: String): List<DirectoryEntity>

    // ====== Subtree operations (folder move / rename / delete) ======
    // uriWithSeparator is the folder uri plus a trailing '/'. Matching on that prefix (not the bare uri)
    // keeps "/a/b" from also matching a sibling named "/a/bc". substr/length instead of LIKE so
    // '%' and '_' in folder names are not treated as wildcards.

    @Query("SELECT * FROM directories WHERE uri = :uri OR substr(uri, 1, length(:uriWithSeparator)) = :uriWithSeparator")
    suspend fun getDirectorySubtree(uri: String, uriWithSeparator: String): List<DirectoryEntity>

    @Query("SELECT * FROM files WHERE substr(uri, 1, length(:uriWithSeparator)) = :uriWithSeparator")
    suspend fun getFilesInSubtree(uriWithSeparator: String): List<FileEntity>

    @Query("UPDATE directories SET uri = :newUri, name = :newName, parentUri = :newParentUri WHERE uri = :oldUri")
    suspend fun updateDirectoryLocation(oldUri: String, newUri: String, newName: String, newParentUri: String?)

    // fileId is left alone on purpose: tags are linked to it, so relocating a row keeps its tags
    @Query("UPDATE files SET uri = :newUri, parentUri = :newParentUri, relativePath = :newRelativePath WHERE fileId = :fileId")
    suspend fun updateFileLocation(fileId: String, newUri: String, newParentUri: String, newRelativePath: String)

    /** Applies a whole folder move/rename atomically, so the database never holds a half-moved tree. */
    @Transaction
    suspend fun applyRelocation(directories: List<DirectoryRelocation>, files: List<FileRelocation>) {
        directories.forEach { updateDirectoryLocation(it.oldUri, it.newUri, it.newName, it.newParentUri) }
        files.forEach { updateFileLocation(it.fileId, it.newUri, it.newParentUri, it.newRelativePath) }
    }

    @Query("DELETE FROM directories WHERE uri IN (:uris)")
    suspend fun deleteDirectoriesByUris(uris: List<String>)

    @Query("DELETE FROM files WHERE fileId IN (:fileIds)")
    suspend fun deleteFilesByIds(fileIds: List<String>)

    @Query("DELETE FROM file_tag_cross_ref WHERE fileId IN (:fileIds)")
    suspend fun deleteTagLinksByFileIds(fileIds: List<String>)

    /** Removes directory rows, file rows and their tag links in one transaction. Lists must stay under SQLite's variable limit. */
    @Transaction
    suspend fun deleteEntries(directoryUris: List<String>, fileIds: List<String>) {
        if (fileIds.isNotEmpty()) {
            deleteTagLinksByFileIds(fileIds)
            deleteFilesByIds(fileIds)
        }
        if (directoryUris.isNotEmpty()) deleteDirectoriesByUris(directoryUris)
    }

    @Query("DELETE FROM directories")
    suspend fun clearAllDirectories()

    @Delete
    suspend fun deleteDirectory(directory: DirectoryEntity)
}
