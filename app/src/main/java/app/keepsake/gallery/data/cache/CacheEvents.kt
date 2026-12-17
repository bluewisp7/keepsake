package app.keepsake.gallery.data.cache

/**
 * Project: Keepsake
 * File: CacheEvent
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

sealed class CacheEvent {
    data class FilesUpdated(val key: String) : CacheEvent()
    data class FilesInvalidated(val key: String) : CacheEvent()
    data class DirectoriesUpdated(val key: String) : CacheEvent()
    data class DirectoriesInvalidated(val key: String) : CacheEvent()
    data class DirectoryFilesUpdated(val directoryUri: String) : CacheEvent()
    data class DirectoryFilesInvalidated(val directoryUri: String) : CacheEvent()
    object AllCachesCleared : CacheEvent()
}

sealed class FileOperation {
    object Deleted : FileOperation()
    data class Moved(val newParentUri: String) : FileOperation()
    object Renamed : FileOperation()
    object Tagged : FileOperation()
}

data class CacheStats(
    val filesCacheSize: Int,
    val directoriesCacheSize: Int,
    val directoryFilesCacheSize: Int,
    val hashCacheSize: Int,
    val activeFetchLocks: Int
)
