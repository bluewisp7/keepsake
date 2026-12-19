package app.keepsake.gallery.data.repository.sync

/**
 * Project: Keepsake
 * File: NewFileCounter
 *
 * Counts the files a sync would add, for the Menu's "new files found" badge, without reading any
 * file: a path the library has no row for is new, unless the hash cache already knows its content
 * as a file the library has. That is a byte-identical copy, which shares its original's row and
 * never gets one of its own (docs/data-layer.md), so counting it would show the badge forever.
 * A path the hash cache has never seen is counted; a sync hashes it and decides for real.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
object NewFileCounter {

    suspend fun count(
        diskPaths: Collection<String>,
        libraryUris: Set<String>,
        libraryFileIds: Set<String>,
        cachedHashOf: suspend (path: String) -> String?
    ): Int = diskPaths.count { path ->
        path !in libraryUris && cachedHashOf(path).let { it == null || it !in libraryFileIds }
    }
}
