package app.keepsake.gallery.data.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * Project: Keepsake
 * File: TagGroupCrossRef
 *
 * Membership of a plain tag inside a category tag (see TagEntity.isCategory).
 * A category tag can have several members, and — since categoryTagId/memberTagId
 * are themselves just tagIds — a category can itself be a member of another
 * category. Both sides cascade on delete: removing either tag removes the
 * membership row automatically.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Entity(
    tableName = "tag_group_cross_ref",
    primaryKeys = ["categoryTagId", "memberTagId"],
    foreignKeys = [
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["tagId"],
            childColumns = ["categoryTagId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["tagId"],
            childColumns = ["memberTagId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("categoryTagId"), Index("memberTagId")]
)
data class TagGroupCrossRef(
    val categoryTagId: Long,
    val memberTagId: Long
)
