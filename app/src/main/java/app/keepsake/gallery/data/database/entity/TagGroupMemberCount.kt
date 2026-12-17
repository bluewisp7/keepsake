package app.keepsake.gallery.data.database.entity

/**
 * Projection used by TagGroupDao.getMemberCountPerCategory().
 * Not a Room entity — no table backing this.
 */
data class TagGroupMemberCount(
    val categoryTagId: Long,
    val memberCount: Int
)
