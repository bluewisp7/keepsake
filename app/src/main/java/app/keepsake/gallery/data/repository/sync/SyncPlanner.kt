package app.keepsake.gallery.data.repository.sync

import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.utils.FilePathUtils
import java.io.File

/** What one stat of a file on disk tells us. No file content is read to build it. */
data class DiskEntry(
    val path: String,
    val parent: String,
    val name: String,
    val mimeType: String,
    val relativePath: String,
    val size: Long,
    val lastModified: Long
) {
    /** The row a rebuild would write for this file, given its content hash. */
    fun toEntity(fileId: String) = FileEntity(
        fileId = fileId,
        uri = path,
        name = name,
        mimeType = mimeType,
        parentUri = parent,
        relativePath = relativePath,
        createdTime = lastModified,
        modifiedTime = lastModified,
        size = size
    )

    companion object {
        /** relativePath uses the scan's formula (relative to the scan folder), see docs/data-layer.md. */
        fun of(file: File, rootFolderPath: String) = DiskEntry(
            path = file.absolutePath,
            parent = file.parent ?: "",
            name = file.name,
            mimeType = FilePathUtils.getMimeType(file),
            relativePath = FilePathUtils.getRelativePath(file.absolutePath, rootFolderPath),
            size = file.length(),
            lastModified = file.lastModified()
        )
    }
}

/**
 * The changes that turn the `files`/`directories` tables into what a full rebuild would produce.
 * Apply order matters for the unique (parentUri, name) index: deletes, then moves and updates, then inserts.
 */
data class SyncPlan(
    val inserts: List<FileEntity>,
    /** Rows that keep their fileId but changed path (moved or renamed). Updated in place. */
    val moves: List<FileEntity>,
    /** Rows that keep their fileId and path but need new size/time (or normalised metadata). */
    val updates: List<FileEntity>,
    val removedFileIds: List<String>,
    /** Every directory found on disk. They replace the directories table. */
    val directories: List<DirectoryEntity>,
    /** Every disk file with the fileId its row will have, so thumbnails can be checked. Duplicate copies are left out. */
    val thumbnailTargets: List<Pair<DiskEntry, String>>,
    val skippedUnreadable: Int,
    val needsConfirmation: Boolean
)

/** What a sync did (or, when [needsConfirmation] is set, would have done). */
data class SyncResult(
    val added: Int = 0,
    val removed: Int = 0,
    val moved: Int = 0,
    val updated: Int = 0,
    val skippedUnreadable: Int = 0,
    val needsConfirmation: Boolean = false
)

object SyncPlanner {

    const val MASS_REMOVAL_FRACTION = 0.5
    const val MASS_REMOVAL_MIN_FILES = 100

    /**
     * Pure planning step. [hashOf] is only called for paths that are new or whose size/mtime
     * changed, never for unchanged files.
     */
    suspend fun plan(
        db: List<FileEntity>,
        disk: List<DiskEntry>,
        directories: List<DirectoryEntity>,
        unreadableDirs: Set<String>,
        hashOf: suspend (DiskEntry) -> String
    ): SyncPlan {
        val dbByUri = db.associateBy { it.uri }
        val diskPaths = disk.mapTo(HashSet()) { it.path }

        fun underUnreadable(row: FileEntity) = unreadableDirs.any { row.parentUri == it || row.parentUri.startsWith("$it/") }

        val updates = mutableListOf<FileEntity>()
        val keptIds = HashSet<String>()          // ids of rows that stay at their path
        val targets = mutableListOf<Pair<DiskEntry, String>>()
        val candidates = mutableListOf<DiskEntry>()   // new paths and changed paths
        val removed = LinkedHashSet<String>()

        for (entry in disk.sortedBy { it.path }) {
            val row = dbByUri[entry.path]
            if (row == null) {
                candidates.add(entry)
            } else if (row.size == entry.size && row.modifiedTime == entry.lastModified) {
                keptIds.add(row.fileId)
                targets.add(entry to row.fileId)
                val wanted = entry.toEntity(row.fileId)
                if (wanted != row) updates.add(wanted)
            } else {
                candidates.add(entry) // changed: hashed below
            }
        }

        val hashes = candidates.associate { it.path to hashOf(it) }

        // Changed paths whose content stayed the same are plain metadata updates; the rest are replaced content.
        val remaining = mutableListOf<DiskEntry>()
        for (entry in candidates) {
            val row = dbByUri[entry.path]
            val h = hashes.getValue(entry.path)
            if (row != null && row.fileId == h) {
                keptIds.add(h)
                targets.add(entry to h)
                updates.add(entry.toEntity(h))
            } else {
                if (row != null) removed.add(row.fileId)
                remaining.add(entry)
            }
        }

        // Rows whose path is gone are move sources. Rows under an unreadable folder are neither gone nor movable.
        val gone = db.filter { it.uri !in diskPaths && !underUnreadable(it) }.associateBy { it.fileId }
        val protectedIds = db.filter { it.uri !in diskPaths && underUnreadable(it) }.mapTo(HashSet()) { it.fileId }

        val moves = mutableListOf<FileEntity>()
        val inserts = mutableListOf<FileEntity>()
        val claimed = HashSet<String>(keptIds).also { it.addAll(protectedIds) }
        val movedFrom = HashSet<String>()

        for (entry in remaining) {
            val h = hashes.getValue(entry.path)
            when {
                h in claimed -> Unit // duplicate copy of a file that already has a row: skipped
                h in gone && h !in movedFrom -> {
                    movedFrom.add(h)
                    claimed.add(h)
                    moves.add(entry.toEntity(h))
                    targets.add(entry to h)
                }
                else -> {
                    claimed.add(h)
                    inserts.add(entry.toEntity(h))
                    targets.add(entry to h)
                }
            }
        }

        for (id in gone.keys) {
            if (id !in movedFrom) removed.add(id)
        }

        val removedList = removed.toList()
        val massRemoval = removedList.size > MASS_REMOVAL_MIN_FILES &&
            removedList.size > db.size * MASS_REMOVAL_FRACTION

        return SyncPlan(
            inserts = inserts,
            moves = moves,
            updates = updates,
            removedFileIds = removedList,
            directories = directories,
            thumbnailTargets = targets,
            skippedUnreadable = unreadableDirs.size,
            needsConfirmation = massRemoval
        )
    }

    /** Applies [plan] to an in-memory table, mirroring SyncDao.applySync's order. Used by tests. */
    fun applyTo(db: List<FileEntity>, plan: SyncPlan): List<FileEntity> {
        val table = LinkedHashMap<String, FileEntity>()
        db.forEach { table[it.fileId] = it }
        plan.removedFileIds.forEach { table.remove(it) }
        (plan.moves + plan.updates).forEach { table[it.fileId] = it }
        plan.inserts.forEach { table[it.fileId] = it }
        return table.values.toList()
    }
}
