package app.keepsake.gallery.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.keepsake.gallery.data.backup.TagBackupData
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.database.entity.TagGroupCrossRef

/**
 * Reads and replaces all tag data (tags, file links, tag group memberships) in one
 * transaction each, for tag backup and restore. A restore that fails anywhere rolls back and
 * leaves the tags exactly as they were.
 */
@Dao
interface TagBackupDao {

    @Query("SELECT * FROM tags")
    suspend fun getAllTags(): List<TagEntity>

    @Query("SELECT * FROM file_tag_cross_ref")
    suspend fun getAllFileTagLinks(): List<FileTagCrossRef>

    @Query("SELECT * FROM tag_group_cross_ref")
    suspend fun getAllTagGroupLinks(): List<TagGroupCrossRef>

    @Query("DELETE FROM file_tag_cross_ref")
    suspend fun clearFileTagLinks()

    @Query("DELETE FROM tag_group_cross_ref")
    suspend fun clearTagGroupLinks()

    @Query("DELETE FROM tags")
    suspend fun clearTags()

    // ABORT, not REPLACE: a clash means the data is wrong, and the whole restore must roll back
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTags(tags: List<TagEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFileTagLinks(links: List<FileTagCrossRef>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTagGroupLinks(links: List<TagGroupCrossRef>)

    /** One consistent snapshot, so a tag edit can't land between reading tags and links. */
    @Transaction
    suspend fun snapshot(): TagBackupData =
        TagBackupData(getAllTags(), getAllFileTagLinks(), getAllTagGroupLinks())

    /**
     * Replaces every tag, file link and group membership with [data], tagIds kept as they
     * are so links stay consistent. A foreign key or conflict failure rolls all of it back.
     */
    @Transaction
    suspend fun replaceAll(data: TagBackupData) {
        clearFileTagLinks()
        clearTagGroupLinks()
        clearTags()
        insertTags(data.tags)
        insertFileTagLinks(data.fileTagCrossRefs)
        insertTagGroupLinks(data.tagGroupCrossRefs)
    }
}
