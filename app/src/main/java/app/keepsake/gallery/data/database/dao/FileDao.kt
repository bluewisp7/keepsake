package app.keepsake.gallery.data.database.dao

import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags

/**
 * Project: Keepsake
 * File: FileDao
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Dao
interface FileDao {

    // Insert, update, delete, and query files
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFiles(files: List<FileEntity>)

    @Query("SELECT * FROM files")
    suspend fun getAllFiles(): List<FileEntity>

    /** True once the library holds at least one file; cheap, unlike counting or listing them. */
    @Query("SELECT EXISTS(SELECT 1 FROM files)")
    fun observeHasFiles(): Flow<Boolean>

    @Query("""
        SELECT f.* FROM files f
        WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = f.fileId AND t.isHidden = 1
        )
    """)
    suspend fun getAllFilesExcludingHidden(): List<FileEntity>

    @Query("""
        SELECT f.* FROM files f
        WHERE f.parentUri = :directoryUri
          AND NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = f.fileId AND t.isHidden = 1
          )
        ORDER BY modifiedTime DESC
    """)
    suspend fun getFilesInDirectoryExcludingHidden(directoryUri: String): List<FileEntity>

    @Query("SELECT fileId FROM files")
    suspend fun getAllFileIds(): List<String>

    @Query("SELECT uri FROM files")
    suspend fun getAllFileUris(): List<String>

    // A file with zero cross-ref rows has no tags at all, hidden or otherwise, so no separate
    // hidden-tag exclusion is needed here (see getAllFilesExcludingHidden for that pattern).
    @Query("""
        SELECT f.* FROM files f
        WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr WHERE ftr.fileId = f.fileId
        )
    """)
    suspend fun getAllUntaggedFiles(): List<FileEntity>

    @Query("SELECT * FROM files WHERE parentUri = :directoryUri ORDER BY modifiedTime DESC")
    suspend fun getFilesInDirectory(directoryUri: String): List<FileEntity>

    @Query("SELECT * FROM files ORDER BY modifiedTime DESC")
    fun getAllFilesPaged(): PagingSource<Int, FileEntity>

    // ── Hidden-excluding paged sources ──────────────────────────────────────

    @Transaction
    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY createdTime DESC
    """)
    fun getFilesWithTagsPagingSourceCreatedTimeDescExcludingHidden(): PagingSource<Int, FileWithTags>

    @Transaction
    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY createdTime ASC
    """)
    fun getFilesWithTagsPagingSourceCreatedTimeAscExcludingHidden(): PagingSource<Int, FileWithTags>

    @Transaction
    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY modifiedTime DESC
    """)
    fun getFilesWithTagsPagingSourceModifiedTimeDescExcludingHidden(): PagingSource<Int, FileWithTags>

    @Transaction
    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY modifiedTime ASC
    """)
    fun getFilesWithTagsPagingSourceModifiedTimeAscExcludingHidden(): PagingSource<Int, FileWithTags>

    @Transaction
    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY name ASC
    """)
    fun getFilesWithTagsPagingSourceNameAscExcludingHidden(): PagingSource<Int, FileWithTags>

    @Transaction
    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY name DESC
    """)
    fun getFilesWithTagsPagingSourceNameDescExcludingHidden(): PagingSource<Int, FileWithTags>

    @Transaction
    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY size DESC
    """)
    fun getFilesWithTagsPagingSourceSizeDescExcludingHidden(): PagingSource<Int, FileWithTags>

    @Transaction
    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY size ASC
    """)
    fun getFilesWithTagsPagingSourceSizeAscExcludingHidden(): PagingSource<Int, FileWithTags>

    // Non-paged twins of the ExcludingHidden paging queries above (same SQL, so the same order):
    // the whole list for actions that must cover every file, not just loaded pages.
    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY createdTime DESC
    """)
    fun observeFilesCreatedTimeDescExcludingHidden(): Flow<List<FileEntity>>

    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY createdTime ASC
    """)
    fun observeFilesCreatedTimeAscExcludingHidden(): Flow<List<FileEntity>>

    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY modifiedTime DESC
    """)
    fun observeFilesModifiedTimeDescExcludingHidden(): Flow<List<FileEntity>>

    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY modifiedTime ASC
    """)
    fun observeFilesModifiedTimeAscExcludingHidden(): Flow<List<FileEntity>>

    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY name ASC
    """)
    fun observeFilesNameAscExcludingHidden(): Flow<List<FileEntity>>

    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY name DESC
    """)
    fun observeFilesNameDescExcludingHidden(): Flow<List<FileEntity>>

    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY size DESC
    """)
    fun observeFilesSizeDescExcludingHidden(): Flow<List<FileEntity>>

    @Query("""
        SELECT * FROM files WHERE NOT EXISTS (
            SELECT 1 FROM file_tag_cross_ref ftr
            JOIN tags t ON ftr.tagId = t.tagId
            WHERE ftr.fileId = files.fileId AND t.isHidden = 1
        ) ORDER BY size ASC
    """)
    fun observeFilesSizeAscExcludingHidden(): Flow<List<FileEntity>>

    @Transaction
    @Query("SELECT * FROM files ORDER BY createdTime DESC")
    fun getFilesWithTagsPagingSourceCreatedTimeDesc(): PagingSource<Int, FileWithTags>

    @Transaction
    @Query("SELECT * FROM files ORDER BY createdTime ASC")
    fun getFilesWithTagsPagingSourceCreatedTimeAsc(): PagingSource<Int, FileWithTags>

    @Transaction
    @Query("SELECT * FROM files ORDER BY modifiedTime DESC")
    fun getFilesWithTagsPagingSourceModifiedTimeDesc(): PagingSource<Int, FileWithTags>

    @Transaction
    @Query("SELECT * FROM files ORDER BY modifiedTime ASC")
    fun getFilesWithTagsPagingSourceModifiedTimeAsc(): PagingSource<Int, FileWithTags>

    @Transaction
    @Query("SELECT * FROM files ORDER BY name ASC")
    fun getFilesWithTagsPagingSourceNameAsc(): PagingSource<Int, FileWithTags>

    @Transaction
    @Query("SELECT * FROM files ORDER BY name DESC")
    fun getFilesWithTagsPagingSourceNameDesc(): PagingSource<Int, FileWithTags>

    @Transaction
    @Query("SELECT * FROM files ORDER BY size DESC")
    fun getFilesWithTagsPagingSourceSizeDesc(): PagingSource<Int, FileWithTags>

    @Transaction
    @Query("SELECT * FROM files ORDER BY size ASC")
    fun getFilesWithTagsPagingSourceSizeAsc(): PagingSource<Int, FileWithTags>

    @Query("SELECT * FROM files")
    fun getAllFilesSync(): List<FileEntity>

    @Query("DELETE FROM files WHERE parentUri = :parentUri")
    suspend fun clearFilesForParent(parentUri: String)

    @Query("""
        UPDATE files
        SET name = :newName, uri = :newUri, parentUri = :newParentUri, relativePath = :newRelativePath
        WHERE fileId = :fileId
    """)
    suspend fun updateFileNameUriAndRelativePath(
        fileId: String,
        newName: String,
        newUri: String,
        newParentUri: String,
        newRelativePath: String
    )

    @Query("SELECT * FROM files WHERE parentUri = :parentUri AND name = :name LIMIT 1")
    suspend fun getFileByParentAndName(parentUri: String, name: String): FileEntity?

    @Query("DELETE FROM files WHERE fileId = :fileId")
    suspend fun deleteFileById(fileId: String)

    /** Rewrites the rows in place, by fileId, in one transaction: tags and thumbnails stay attached. */
    @Update
    suspend fun updateFiles(files: List<FileEntity>)

    @Query("DELETE FROM file_tag_cross_ref WHERE fileId = :fileId")
    suspend fun deleteTagLinksByFileId(fileId: String)

    /**
     * A move that replaces a file: removes the replaced row and its tag links, then moves the
     * incoming row (in place, fileId untouched) to the freed name, in one transaction so the
     * unique (parentUri, name) index never sees both. A replaced row that shares the incoming
     * fileId (identical bytes) is the same row, so nothing of it is removed. When [replacedCopy] is
     * given, another identical copy of the replaced file remains and its row moves there instead.
     */
    @Transaction
    suspend fun replaceFileAt(
        replacedFileId: String?,
        replacedCopy: FileEntity?,
        fileId: String,
        newName: String,
        newUri: String,
        newParentUri: String,
        newRelativePath: String
    ) {
        if (replacedCopy != null) {
            updateFiles(listOf(replacedCopy))
        } else if (replacedFileId != null && replacedFileId != fileId) {
            deleteTagLinksByFileId(replacedFileId)
            deleteFileById(replacedFileId)
        }
        updateFileNameUriAndRelativePath(fileId, newName, newUri, newParentUri, newRelativePath)
    }

    @Query("DELETE FROM files")
    suspend fun clearAllFiles()

    @Delete
    suspend fun deleteFile(file: FileEntity)

    @Transaction
    @Query("SELECT * FROM files WHERE parentUri = :uri")
    suspend fun getFilesWithTagsByDirectoryUri(uri: String): List<FileWithTags>

    @Transaction
    suspend fun renameFileWithTagsAndReferences(
        fileId: String,
        newName: String,
        newUri: String,
        newParentUri: String,
        newRelativePath: String
    ) {
        updateFileNameUriAndRelativePath(fileId, newName, newUri, newParentUri, newRelativePath)
        // No need to update file_tag_cross_ref since fileId remains the same
    }

    @Transaction
    @Query("SELECT * FROM files WHERE fileId = :fileId")
    suspend fun getFileWithTagsById(fileId: String): FileWithTags?

    // the slideshow only knows its media by uri, so it resolves the row this way before tagging
    @Transaction
    @Query("SELECT * FROM files WHERE uri = :uri LIMIT 1")
    suspend fun getFileWithTagsByUri(uri: String): FileWithTags?

    /**
     * Fetches files by id, unordered. Used by TagRepository.searchFilesByTags() to
     * materialize the fileId set it resolves in memory (tag AND/OR + category
     * expansion + exclusion) into FileEntity rows.
     */
    @Query("SELECT * FROM files WHERE fileId IN (:fileIds)")
    suspend fun getFilesByIds(fileIds: List<String>): List<FileEntity>

}
