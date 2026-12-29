package app.keepsake.gallery.data.repository

/**
 * Project: Keepsake
 * File: FileTreeRepository
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
// FileTreeRepository.kt

import app.keepsake.gallery.data.cache.CacheManager
import app.keepsake.gallery.data.database.dao.DirectoryDao
import app.keepsake.gallery.data.database.dao.DirectoryRelocation
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.database.dao.FileRelocation
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.repository.move.DestinationEntry
import app.keepsake.gallery.utils.AppLog as Log
import app.keepsake.gallery.utils.FilePathUtils
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// sqlite caps bound variables per statement, so id lists are deleted in chunks
private const val DELETE_CHUNK_SIZE = 500

class DirectoryRepository @Inject constructor(
    private val fileDao: FileDao,
    private val directoryDao: DirectoryDao,
    private val thumbnailRepository: ThumbnailRepository,
    private val cacheManager: CacheManager,
    private val scanFolderResolver: ScanFolderResolver,
    private val fileCopyFinder: FileCopyFinder
) {
    private val logTag = "DirectoryRepository"

    // Fetch all directories with caching
    suspend fun getAllDirectories(): List<DirectoryEntity> = withContext(Dispatchers.IO) {
        cacheManager.getDirectories("all_directories") ?: run {
            val directories = directoryDao.getAllDirectories()
            cacheManager.putDirectories("all_directories", directories)
            directories
        }
    }

    suspend fun renameDirectory(directoryUri: String, newName: String) = withContext(Dispatchers.IO) {
        val directory = File(directoryUri)
        if (!directory.isDirectory || isInEncryptedFolder(directory.absolutePath)) {
            throw FileNotFoundException("Directory not found: $directoryUri")
        }
        requireValidEntryName(newName)

        val newDirectory = File(directory.parentFile, newName)
        if (newDirectory.absolutePath == directory.absolutePath) return@withContext
        if (isNameTaken(directory.parentFile, newName, ownName = directory.name)) {
            throw FileNameTakenException(newName)
        }

        relocateDirectory(directory, newDirectory)
    }

    /**
     * Deletes the folder from disk and removes it, everything beneath it, and the tag links of its
     * files from the database. Rows are removed only for entries that are really gone, so a partial
     * delete on disk leaves the database matching what is still there. A file with another identical
     * copy still on disk keeps its row, tags and thumbnail: the row moves to that copy. Returns those rows.
     * A folder with the encrypted folder in it is refused: the library does not show what would be lost.
     */
    suspend fun deleteDirectory(directory: DirectoryEntity): List<FileEntity> = withContext(Dispatchers.IO) {
        val folder = File(directory.uri)
        if (!folder.isDirectory) {
            throw FileNotFoundException("Directory not found")
        }
        if (folder.holdsEncryptedFolder()) throw HoldsEncryptedFilesException()

        val uriWithSeparator = directory.uri + File.separator
        val filesBefore = directoryDao.getFilesInSubtree(uriWithSeparator)
        val directoriesBefore = directoryDao.getDirectorySubtree(directory.uri, uriWithSeparator)

        val copyCandidates = fileCopyFinder.loadCandidates(filesBefore.map { it.fileId })

        val fullyDeleted = folder.deleteRecursively()

        // copies are looked for after the delete, so one inside this folder is gone and cannot be picked
        val goneFiles = filesBefore.filterNot { File(it.uri).exists() }
        val remainingCopies = goneFiles.mapNotNull { fileCopyFinder.findCopy(it.fileId, it.uri, copyCandidates) }
        val remainingFileIds = remainingCopies.mapTo(HashSet()) { it.fileId }
        val removedFiles = goneFiles.filterNot { it.fileId in remainingFileIds }
        val removedDirectoryUris = directoriesBefore.map { it.uri }.filterNot { File(it).exists() }

        if (remainingCopies.isNotEmpty()) fileDao.updateFiles(remainingCopies)
        removedFiles.map { it.fileId }.chunked(DELETE_CHUNK_SIZE).forEach { fileIds ->
            directoryDao.deleteEntries(emptyList(), fileIds)
        }
        removedDirectoryUris.chunked(DELETE_CHUNK_SIZE).forEach { uris ->
            directoryDao.deleteEntries(uris, emptyList())
        }
        removedFiles.forEach { thumbnailRepository.deleteThumbnail(it.fileId) }

        cacheManager.invalidateAllDirectoryData()

        if (!fullyDeleted) {
            Log.e(logTag, "Directory only partially deleted")
            throw Exception("Could not delete everything in '${directory.name}'")
        }
        remainingCopies
    }

    /**
     * Moves the folder into [destinationUri] under [targetName] (its own name, or a keep-both
     * name). Moving a folder into itself and onto a taken name are refused; folders are never
     * replaced or merged.
     */
    suspend fun moveDirectory(
        directory: DirectoryEntity,
        destinationUri: String,
        targetName: String = File(directory.uri).name
    ) = withContext(Dispatchers.IO) {
        val source = File(directory.uri)
        val destination = File(destinationUri)

        if (!source.isDirectory || isInEncryptedFolder(source.absolutePath)) {
            throw FileNotFoundException("Directory not found")
        }
        if (!destination.isDirectory || isInEncryptedFolder(destination.absolutePath)) {
            throw FileNotFoundException("Destination folder not found")
        }
        if (isSameOrInside(candidate = destination, folder = source)) {
            throw IllegalArgumentException("Cannot move '${source.name}' into itself")
        }

        if (targetName.isBlank() || targetName.contains(File.separatorChar)) {
            throw IllegalArgumentException("Invalid folder name")
        }
        requireNameNotReserved(targetName)
        val target = File(destination, targetName)
        if (target.absolutePath == source.absolutePath) return@withContext
        val ownName = source.name.takeIf { source.parentFile?.absolutePath == destination.absolutePath }
        if (isNameTaken(destination, targetName, ownName)) {
            throw IllegalArgumentException("'$targetName' already exists in the destination folder")
        }

        relocateDirectory(source, target)
    }

    /**
     * Renames [oldFolder] to [newFolder] on disk, then rewrites the location of every directory and
     * file row beneath it in one transaction. Rows are updated in place (fileId untouched), so tags
     * and thumbnails, which are keyed by fileId, stay attached. If the database update fails the
     * rename on disk is undone, so disk and database never disagree.
     */
    private suspend fun relocateDirectory(oldFolder: File, newFolder: File) {
        val oldUri = oldFolder.absolutePath
        val newUri = newFolder.absolutePath
        val oldUriWithSeparator = oldUri + File.separator
        val scanFolderPath = scanFolderResolver.getScanFolderPath()

        // snapshot the rows before the rename so the new locations can be derived from the old ones
        val directoryRows = directoryDao.getDirectorySubtree(oldUri, oldUriWithSeparator)
        val fileRows = directoryDao.getFilesInSubtree(oldUriWithSeparator)

        fun relocatedPath(oldPath: String) = newUri + oldPath.removePrefix(oldUri)

        val directoryRelocations = directoryRows.map { row ->
            val relocatedUri = relocatedPath(row.uri)
            DirectoryRelocation(
                oldUri = row.uri,
                newUri = relocatedUri,
                newName = File(relocatedUri).name,
                newParentUri = if (row.uri == oldUri) newFolder.parent else row.parentUri?.let(::relocatedPath)
            )
        }
        val fileRelocations = fileRows.map { row ->
            val relocatedUri = relocatedPath(row.uri)
            FileRelocation(
                fileId = row.fileId,
                newUri = relocatedUri,
                newParentUri = relocatedPath(row.parentUri),
                newRelativePath = FilePathUtils.getRelativePath(relocatedUri, scanFolderPath)
            )
        }

        if (!oldFolder.renameTo(newFolder)) {
            throw Exception("Failed to move directory")
        }

        try {
            directoryDao.applyRelocation(directoryRelocations, fileRelocations)
        } catch (e: Exception) {
            Log.e(logTag, "Database update failed, undoing folder rename", e)
            newFolder.renameTo(oldFolder)
            throw Exception("Database update failed. Folder change rolled back.")
        }

        cacheManager.invalidateAllDirectoryData()
        Log.d(logTag, "Directory relocated: ${directoryRows.size} folders, ${fileRows.size} files updated")
    }

    /**
     * True when another entry in [folder] has [newName]. Names compare ignoring case, as shared
     * storage does, so a case-sensitive card cannot have a folder renamed onto an empty one (which
     * renameTo would replace); only [ownName], the entry being renamed, may match (a change of case).
     */
    private fun isNameTaken(folder: File?, newName: String, ownName: String?): Boolean {
        val isTakenInFolder = folder?.list().orEmpty().any { it != ownName && it.equals(newName, ignoreCase = true) }
        return isTakenInFolder || (!newName.equals(ownName, ignoreCase = true) && File(folder, newName).exists())
    }

    // canonical paths so symlinks and ".." cannot hide a folder being moved into its own subtree
    private fun isSameOrInside(candidate: File, folder: File): Boolean {
        val candidatePath = candidate.canonicalPath
        val folderPath = folder.canonicalPath
        return candidatePath == folderPath || candidatePath.startsWith(folderPath + File.separator)
    }

    /**
     * What already sits in the folder at [destinationUri], for planning a move into it: what is on
     * disk plus the library rows there (a stale row still holds its name in the unique index).
     */
    suspend fun getDestinationEntries(destinationUri: String): List<DestinationEntry> = withContext(Dispatchers.IO) {
        val destination = File(destinationUri)
        if (!destination.isDirectory || isInEncryptedFolder(destination.absolutePath)) {
            throw FileNotFoundException("Destination folder not found")
        }
        val onDisk = destination.listForScan()
            ?: throw FileNotFoundException("Destination folder cannot be read")
        val path = destination.absolutePath
        val entries = onDisk.map { DestinationEntry(it.name, it.isDirectory) }
        val names = entries.mapTo(HashSet()) { it.name }
        entries +
            fileDao.getFilesInDirectory(path).filter { it.name !in names }.map { DestinationEntry(it.name, isDirectory = false) } +
            directoryDao.getSubDirectories(path).filter { it.name !in names }.map { DestinationEntry(it.name, isDirectory = true) }
    }

    // Fetch all files in a directory
    suspend fun getFilesInDirectory(directoryUri: String): List<FileEntity> =
        withContext(Dispatchers.IO) {
            fileDao.getFilesInDirectory(directoryUri)
        }

    // Fetch all subdirectories in a directory
    suspend fun getSubDirectories(directoryUri: String): List<DirectoryEntity> =
        withContext(Dispatchers.IO) {
            directoryDao.getSubDirectories(directoryUri)
        }

}
