package app.keepsake.gallery.data.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Project: Keepsake
 * File: TagEntity
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Entity(tableName = "tags")
data class TagEntity(
    @PrimaryKey(autoGenerate = true) var tagId: Long = 0,
    val tagName: String,
    val isHidden: Boolean = false,
    // A category tag groups other tags (see TagGroupCrossRef) so the group can be
    // searched as one unit in Search by Tags, while its member tags keep working on
    // their own. Purely a search-time grouping — carries no files of its own beyond
    // whatever cross-refs it happens to have like any other tag.
    val isCategory: Boolean = false
)
