package app.keepsake.gallery.data.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.FileTagLink
import app.keepsake.gallery.data.database.entity.TagEntity
import kotlinx.coroutines.flow.Flow

/**
 * Project: Keepsake
 * File: TagDao
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Dao
interface TagDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTag(tag: TagEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTags(tags: List<TagEntity>)

    @Delete
    suspend fun deleteTag(tag: TagEntity)

    @Query("SELECT * FROM tags WHERE tagName = :tagName")
    suspend fun getTagByName(tagName: String): TagEntity?

    @Query("SELECT * FROM tags WHERE tagId = :tagId")
    suspend fun getTagById(tagId: Long): TagEntity?

    @Query("SELECT * FROM tags")
    fun getAllTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags WHERE isHidden = 0")
    fun getVisibleTags(): Flow<List<TagEntity>>

    @Query("""
        SELECT t.* FROM tags t
        INNER JOIN file_tag_cross_ref ftr ON t.tagId = ftr.tagId
        WHERE ftr.fileId = :fileId
    """)
    suspend fun getTagsByFileId(fileId: String): List<TagEntity>

    // callers pass at most a few hundred ids at a time: SQLite caps the number of bound variables
    @Query("""
        SELECT ftr.fileId AS fileId, t.* FROM tags t
        INNER JOIN file_tag_cross_ref ftr ON t.tagId = ftr.tagId
        WHERE ftr.fileId IN (:fileIds) AND t.isHidden = 0
    """)
    suspend fun getVisibleTagLinksForFiles(fileIds: List<String>): List<FileTagLink>

    /** Every tag of the given files, hidden ones too, also for files without a row. At most a few hundred ids at a time. */
    @Query("""
        SELECT ftr.fileId AS fileId, t.* FROM tags t
        INNER JOIN file_tag_cross_ref ftr ON t.tagId = ftr.tagId
        WHERE ftr.fileId IN (:fileIds)
    """)
    suspend fun getTagLinksForFiles(fileIds: List<String>): List<FileTagLink>

    @Query("DELETE FROM tags")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM tags")
    suspend fun getTagCount(): Int

    @Query("""
        SELECT DISTINCT t.* FROM tags t
        INNER JOIN file_tag_cross_ref ftr ON t.tagId = ftr.tagId
    """)
    fun getTagsWithFiles(): Flow<List<TagEntity>>

    /**
     * Non-hidden tags that either have a file directly cross-referenced, or are a
     * category tag (which can still match files through its members even with zero
     * direct cross-refs of its own) — used for the available-tags panel/autocomplete
     * in Search by Tags, so a category is always offered once it has members.
     */
    @Query("""
        SELECT DISTINCT t.* FROM tags t
        LEFT JOIN file_tag_cross_ref ftr ON t.tagId = ftr.tagId
        WHERE t.isHidden = 0 AND (ftr.fileId IS NOT NULL OR t.isCategory = 1)
    """)
    fun getVisibleTagsWithFiles(): Flow<List<TagEntity>>

    // links of files without a row (see FileTagCrossRefDao.getFileCountPerTag) do not count as use
    @Query("""
        SELECT t.* FROM tags t
        INNER JOIN file_tag_cross_ref ftr ON t.tagId = ftr.tagId
        INNER JOIN files f ON f.fileId = ftr.fileId
        WHERE t.isHidden = 0
        GROUP BY t.tagId
        ORDER BY COUNT(*) DESC, t.tagName
        LIMIT :limit
    """)
    fun getMostUsedVisibleTags(limit: Int): Flow<List<TagEntity>>

    @Query("UPDATE tags SET tagName = :newName, isHidden = :isHidden WHERE tagId = :tagId")
    suspend fun renameTag(tagId: Long, newName: String, isHidden: Boolean)

    @Query("SELECT * FROM tags WHERE isCategory = 1")
    fun getCategoryTags(): Flow<List<TagEntity>>

    @Query("UPDATE tags SET isCategory = 1 WHERE tagId = :tagId")
    suspend fun markAsCategory(tagId: Long)

    // the primary key already present means the file carries the tag: nothing to do
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTagLinks(links: List<FileTagCrossRef>)

    // callers pass at most a few hundred ids at a time: SQLite caps the number of bound variables
    @Query("DELETE FROM file_tag_cross_ref WHERE tagId = :tagId AND fileId IN (:fileIds)")
    suspend fun deleteTagLinks(tagId: Long, fileIds: List<String>)

    /**
     * Gives every file of [fileIds] every tag of [tags] in one transaction, so observers hear of one
     * change and a failure leaves nothing half-tagged. A tag is matched by name; one that does not
     * exist yet is created as passed in.
     */
    @Transaction
    suspend fun addTagsToFiles(fileIds: List<String>, tags: List<TagEntity>) {
        tags.forEach { tag ->
            val tagId = getTagByName(tag.tagName)?.tagId ?: insertTag(tag)
            // a list insert binds one row at a time, so chunks only bound the rows held in memory
            fileIds.chunked(TAG_LINK_CHUNK_SIZE).forEach { chunk ->
                insertTagLinks(chunk.map { fileId -> FileTagCrossRef(fileId = fileId, tagId = tagId) })
            }
        }
    }

    /** Takes the tag off every file of [fileIds] in one transaction. */
    @Transaction
    suspend fun removeTagFromFiles(fileIds: List<String>, tagId: Long) {
        fileIds.chunked(TAG_LINK_CHUNK_SIZE).forEach { chunk -> deleteTagLinks(tagId, chunk) }
    }

    // ====== Merge ======

    // IGNORE skips files that already carry the target
    @Query("""
        INSERT OR IGNORE INTO file_tag_cross_ref (fileId, tagId)
        SELECT fileId, :targetTagId FROM file_tag_cross_ref WHERE tagId = :sourceTagId
    """)
    suspend fun copyTagLinks(sourceTagId: Long, targetTagId: Long)

    /**
     * Puts the target into every group the source is in. Left out: groups it is already in, the
     * target itself, and groups that lie inside the target (that would close a circle).
     */
    @Query("""
        INSERT OR IGNORE INTO tag_group_cross_ref (categoryTagId, memberTagId)
        SELECT categoryTagId, :targetTagId FROM tag_group_cross_ref
        WHERE memberTagId = :sourceTagId AND categoryTagId NOT IN (
            WITH RECURSIVE inside(tagId) AS (
                SELECT :targetTagId
                UNION
                SELECT g.memberTagId FROM tag_group_cross_ref g INNER JOIN inside ON g.categoryTagId = inside.tagId
            )
            SELECT tagId FROM inside
        )
    """)
    suspend fun copyGroupMemberships(sourceTagId: Long, targetTagId: Long)

    @Query("DELETE FROM tags WHERE tagId = :tagId")
    suspend fun deleteTagById(tagId: Long)

    /**
     * Merges the source tags into the target, all or nothing. The target takes over the files
     * and joins the groups of every source. Deleting a source then deletes its links and memberships
     * (both cascade), so the members of a merged group stay as tags but are no longer grouped by it.
     */
    @Transaction
    suspend fun mergeTags(sourceTagIds: List<Long>, targetTagId: Long) {
        requireNotNull(getTagById(targetTagId)) { "The tag to merge into no longer exists" }
        sourceTagIds.filter { it != targetTagId }.forEach { sourceTagId ->
            copyTagLinks(sourceTagId, targetTagId)
            copyGroupMemberships(sourceTagId, targetTagId)
            deleteTagById(sourceTagId)
        }
    }
}

// stays below SQLite's limit on bound variables (999 before SQLite 3.32)
private const val TAG_LINK_CHUNK_SIZE = 500
