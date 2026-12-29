package app.keepsake.gallery.data.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagFileCount
import kotlinx.coroutines.flow.Flow

/**
 * Project: Keepsake
 * File: FileTagCrossRefDao
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Dao
interface FileTagCrossRefDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFileTagCrossRef(crossRef: FileTagCrossRef)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFileTagCrossRefs(crossRefs: List<FileTagCrossRef>)

    @Delete
    suspend fun deleteFileTagCrossRef(crossRef: FileTagCrossRef)

    @Query("DELETE FROM file_tag_cross_ref WHERE fileId = :fileId")
    suspend fun deleteFileTagCrossRefsByFileId(fileId: String)

    @Query("DELETE FROM file_tag_cross_ref WHERE tagId = :tagId")
    suspend fun deleteCrossRefsByTagId(tagId: Long): Int

    @Query("SELECT tagId FROM file_tag_cross_ref WHERE fileId = :fileId")
    suspend fun getTagIdsByFileId(fileId: String): List<Long>

    /** At most a few hundred ids at a time: SQLite caps the number of bound variables. */
    @Query("SELECT * FROM file_tag_cross_ref WHERE fileId IN (:fileIds)")
    suspend fun getLinksOfFiles(fileIds: List<String>): List<FileTagCrossRef>

    @Query("SELECT fileId FROM file_tag_cross_ref WHERE tagId = :tagId")
    suspend fun getFileIdsByTagId(tagId: Long): List<String>

    @Query("""
        SELECT DISTINCT ftr.fileId FROM file_tag_cross_ref ftr
        JOIN tags t ON ftr.tagId = t.tagId
        WHERE t.isHidden = 1 AND ftr.tagId NOT IN (:allowedHiddenTagIds)
    """)
    suspend fun getFileIdsWithHiddenTagsExcept(allowedHiddenTagIds: Set<Long>): List<String>

    /**
     * Files in the library per tag. A link can outlive its row in files (a card that is out, an
     * encrypted file) and is not counted; a tag with only such links comes back with 0, a tag
     * without any link not at all, so the two can be told apart.
     */
    @Query("""
        SELECT ftr.tagId, COUNT(f.fileId) AS fileCount, COUNT(*) - COUNT(f.fileId) AS absentFileCount
        FROM file_tag_cross_ref ftr
        LEFT JOIN files f ON f.fileId = ftr.fileId
        GROUP BY ftr.tagId
    """)
    fun getFileCountPerTag(): Flow<List<TagFileCount>>

    @Query("SELECT * FROM file_tag_cross_ref")
    fun getAllFileTagCrossRefs(): Flow<List<FileTagCrossRef>>

    @Query("DELETE FROM file_tag_cross_ref")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM file_tag_cross_ref")
    suspend fun getCrossRefCount(): Int

}
