package app.keepsake.gallery.data.database.entity

import androidx.room.Embedded
import androidx.room.Junction
import androidx.room.Relation

/**
 * Project: Keepsake
 * File: TagWithFiles
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

data class FileWithTags(
    @Embedded val file: FileEntity,
    @Relation(
        parentColumn = "fileId",
        entityColumn = "tagId",
        associateBy = Junction(
            value = FileTagCrossRef::class,
            parentColumn = "fileId",
            entityColumn = "tagId"
        )
    )
    val tags: List<TagEntity>
)
