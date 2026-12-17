package app.keepsake.gallery.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.database.entity.TagGroupCrossRef
import app.keepsake.gallery.data.database.entity.TagGroupMemberCount
import kotlinx.coroutines.flow.Flow

/**
 * Project: Keepsake
 * File: TagGroupDao
 *
 * Manages membership of tags inside category tags (TagEntity.isCategory).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Dao
interface TagGroupDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMember(crossRef: TagGroupCrossRef)

    @Query("DELETE FROM tag_group_cross_ref WHERE categoryTagId = :categoryTagId AND memberTagId = :memberTagId")
    suspend fun removeMember(categoryTagId: Long, memberTagId: Long)

    @Query("SELECT memberTagId FROM tag_group_cross_ref WHERE categoryTagId = :categoryTagId")
    suspend fun getMemberTagIds(categoryTagId: Long): List<Long>

    @Query("""
        SELECT t.* FROM tags t
        INNER JOIN tag_group_cross_ref g ON t.tagId = g.memberTagId
        WHERE g.categoryTagId = :categoryTagId
        ORDER BY t.tagName
    """)
    fun getMemberTags(categoryTagId: Long): Flow<List<TagEntity>>

    @Query("SELECT * FROM tag_group_cross_ref")
    fun getAllMemberships(): Flow<List<TagGroupCrossRef>>

    @Query("SELECT categoryTagId, COUNT(*) as memberCount FROM tag_group_cross_ref GROUP BY categoryTagId")
    fun getMemberCountPerCategory(): Flow<List<TagGroupMemberCount>>
}
