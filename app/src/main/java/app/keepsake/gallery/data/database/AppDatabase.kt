package app.keepsake.gallery.data.database

import androidx.room.Database
import androidx.room.RoomDatabase
import app.keepsake.gallery.data.database.dao.DirectoryDao
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.database.dao.FileHashCacheDao
import app.keepsake.gallery.data.database.dao.FileTagCrossRefDao
import app.keepsake.gallery.data.database.dao.SyncDao
import app.keepsake.gallery.data.database.dao.TagBackupDao
import app.keepsake.gallery.data.database.dao.TagDao
import app.keepsake.gallery.data.database.dao.TagGroupDao
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileHashCacheEntity
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.database.entity.TagGroupCrossRef

/**
 * Project: Keepsake
 * File: AppDatabase
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Database(
    entities = [
        DirectoryEntity::class,
        FileEntity::class,
        TagEntity::class,
        FileTagCrossRef::class,
        FileHashCacheEntity::class,
        TagGroupCrossRef::class
    ],
    version = 5,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun directoryDao(): DirectoryDao
    abstract fun fileDao(): FileDao
    abstract fun tagDao(): TagDao
    abstract fun fileTagCrossRefDao(): FileTagCrossRefDao
    abstract fun fileHashCacheDao(): FileHashCacheDao
    abstract fun tagGroupDao(): TagGroupDao
    abstract fun syncDao(): SyncDao
    abstract fun tagBackupDao(): TagBackupDao
}
