package app.keepsake.gallery.data.database.entity

/**
 * Projection used by FileTagCrossRefDao.getFileCountPerTag().
 * Not a Room entity — no table backing this.
 */
data class TagFileCount(
    val tagId: Long,
    val fileCount: Int,
    /** Linked files that are not in the library: encrypted, or on a card that is out. */
    val absentFileCount: Int = 0
)
