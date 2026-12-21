package app.keepsake.gallery.di

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.preference.PreferenceManager
import app.keepsake.gallery.data.cache.CacheManager
import app.keepsake.gallery.data.database.dao.DirectoryDao
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.database.dao.FileHashCacheDao
import app.keepsake.gallery.data.database.dao.FileTagCrossRefDao
import app.keepsake.gallery.data.database.dao.TagDao
import app.keepsake.gallery.data.database.dao.SyncDao
import app.keepsake.gallery.data.database.dao.TagGroupDao
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileCopyFinder
import app.keepsake.gallery.data.repository.FileHashRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.ScanFolderResolver
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.data.repository.ThumbnailRepository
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
object AppModule {

    @Provides
    @Singleton
    fun provideFileRepository(
        fileDao: FileDao,
        directoryDao: DirectoryDao,
        syncDao: SyncDao,
        fileTagCrossRefDao: FileTagCrossRefDao,
        thumbnailRepository: ThumbnailRepository,
        fileHashRepository: FileHashRepository,
        cacheManager: CacheManager,
        scanFolderResolver: ScanFolderResolver,
        fileCopyFinder: FileCopyFinder,
        @ApplicationContext context: Context
    ): FileRepository {
        return FileRepository(
            fileDao,
            directoryDao,
            syncDao,
            fileTagCrossRefDao,
            thumbnailRepository,
            fileHashRepository,
            cacheManager,
            scanFolderResolver,
            fileCopyFinder,
            context
        )
    }

    @Provides
    @Singleton
    fun provideDirectoryRepository(
        fileDao: FileDao,
        directoryDao: DirectoryDao,
        thumbnailRepository: ThumbnailRepository,
        cacheManager: CacheManager,
        scanFolderResolver: ScanFolderResolver,
        fileCopyFinder: FileCopyFinder,
    ): DirectoryRepository {
        return DirectoryRepository(fileDao, directoryDao, thumbnailRepository, cacheManager, scanFolderResolver, fileCopyFinder)
    }

    @Provides
    @Singleton
    fun provideTagRepository(
        fileDao: FileDao,
        tagDao: TagDao,
        fileTagCrossRefDao: FileTagCrossRefDao,
        tagGroupDao: TagGroupDao
    ): TagRepository {
        return TagRepository(fileDao, tagDao, fileTagCrossRefDao, tagGroupDao)
    }

    @Provides
    @Singleton
    fun provideThumbnailRepository(
        @ApplicationContext context: Context,
        dataStore: DataStore<Preferences>
    ): ThumbnailRepository {
        return ThumbnailRepository(context, dataStore)
    }

    @Provides
    @Singleton
    fun provideFileHashRepository(
        fileHashCacheDao: FileHashCacheDao,
        cacheManager: CacheManager,
    ): FileHashRepository {
        return FileHashRepository(fileHashCacheDao, cacheManager)
    }

    @Provides
    @Singleton
    fun provideSharedPreferences(@ApplicationContext context: Context): SharedPreferences {
        return PreferenceManager.getDefaultSharedPreferences(context)
    }

    @Provides
    @Singleton
    fun provideCacheManager(): CacheManager {
        return CacheManager()
    }
}
