package app.keepsake.gallery.data.database.entity

import androidx.room.Embedded

/**
 * Projection used by TagDao.getVisibleTagLinksForFiles(): one tag on one file.
 * Not a Room entity — no table backing this.
 */
data class FileTagLink(
    val fileId: String,
    @Embedded val tag: TagEntity
)
