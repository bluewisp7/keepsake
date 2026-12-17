package app.keepsake.gallery.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.repository.sync.SyncPlan

private const val SYNC_CHUNK_SIZE = 500

/**
 * Writes a [SyncPlan] to `files` and `directories` in one transaction, so screens and a crash
 * never see a half-applied sync. Tag links are never touched: a removed file keeps its links
 * (and thumbnail), exactly as a rebuild leaves them.
 */
@Dao
interface SyncDao {

    @Query("DELETE FROM files WHERE fileId IN (:fileIds)")
    suspend fun deleteFilesByIds(fileIds: List<String>)

    // fileId is the key and is never changed, so tags stay attached
    @Query(
        "UPDATE files SET uri = :uri, name = :name, mimeType = :mimeType, parentUri = :parentUri, " +
            "relativePath = :relativePath, createdTime = :createdTime, modifiedTime = :modifiedTime, size = :size " +
            "WHERE fileId = :fileId"
    )
    suspend fun updateFileRow(
        fileId: String, uri: String, name: String, mimeType: String, parentUri: String,
        relativePath: String, createdTime: Long, modifiedTime: Long, size: Long
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFiles(files: List<FileEntity>)

    @Query("DELETE FROM directories")
    suspend fun clearAllDirectories()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDirectories(directories: List<DirectoryEntity>)

    /**
     * Order matters for the unique (parentUri, name) index: deletes, then moves and updates
     * (in place, fileId untouched), then inserts. Directories are replaced wholesale.
     */
    @Transaction
    suspend fun applySync(plan: SyncPlan) {
        plan.removedFileIds.chunked(SYNC_CHUNK_SIZE).forEach { deleteFilesByIds(it) }
        (plan.moves + plan.updates).forEach { f ->
            updateFileRow(
                f.fileId, f.uri, f.name, f.mimeType, f.parentUri, f.relativePath,
                f.createdTime, f.modifiedTime, f.size
            )
        }
        plan.inserts.chunked(SYNC_CHUNK_SIZE).forEach { insertFiles(it) }
        clearAllDirectories()
        plan.directories.chunked(SYNC_CHUNK_SIZE).forEach { insertDirectories(it) }
    }
}
