package app.keepsake.gallery.di

import android.content.Context
import androidx.room.Room
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.DatabaseMigrations
import app.keepsake.gallery.data.database.dao.DirectoryDao
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.database.dao.FileHashCacheDao
import app.keepsake.gallery.data.database.dao.FileTagCrossRefDao
import app.keepsake.gallery.data.database.dao.TagDao
import app.keepsake.gallery.data.database.dao.SyncDao
import app.keepsake.gallery.data.database.dao.TagBackupDao
import app.keepsake.gallery.data.database.dao.TagGroupDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext appContext: Context): AppDatabase {
        return Room.databaseBuilder(
            appContext,
            AppDatabase::class.java,
            "file_tree_database"
        )
            .addMigrations(*DatabaseMigrations.ALL)
            // only version 1 (early dev builds that were never distributed) has no way forward;
            // every other version is migrated, and anything unexpected fails loudly instead of wiping tags
            .fallbackToDestructiveMigrationFrom(true, DatabaseMigrations.UNSUPPORTED_VERSION)
            .build()
    }

    @Provides
    fun provideFileHashCacheDao(db: AppDatabase): FileHashCacheDao = db.fileHashCacheDao()

    @Provides
    fun provideDirectoryDao(db: AppDatabase): DirectoryDao = db.directoryDao()

    @Provides
    fun provideFileDao(db: AppDatabase): FileDao = db.fileDao()

    @Provides
    fun provideTagDao(db: AppDatabase): TagDao = db.tagDao()

    @Provides
    fun provideFileTagCrossRefDao(db: AppDatabase): FileTagCrossRefDao = db.fileTagCrossRefDao()

    @Provides
    fun provideTagGroupDao(db: AppDatabase): TagGroupDao = db.tagGroupDao()

    @Provides
    fun provideSyncDao(db: AppDatabase): SyncDao = db.syncDao()

    @Provides
    fun provideTagBackupDao(db: AppDatabase): TagBackupDao = db.tagBackupDao()
}
