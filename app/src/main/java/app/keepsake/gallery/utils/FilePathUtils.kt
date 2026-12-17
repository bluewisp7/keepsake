package app.keepsake.gallery.utils

import android.content.Context
import android.provider.DocumentsContract
import androidx.core.net.toUri
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.utils.AppLog as Log
import java.io.File

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

object FilePathUtils {

    // extensions whose registered MIME subtype differs from the extension; everything else is "<type>/<extension>"
    private val mimeSubtypeOverrides = mapOf(
        "jpg" to "jpeg",
        "3gp" to "3gpp"
    )

    // Get MIME type for the file using supported formats from AppConstants
    fun getMimeType(file: File): String {
        val extension = file.extension.lowercase()
        val subtype = mimeSubtypeOverrides[extension] ?: extension
        return when (extension) {
            in AppConstants.SUPPORTED_IMAGE_FORMATS -> "image/$subtype"
            in AppConstants.SUPPORTED_VIDEO_FORMATS -> "video/$subtype"
            in AppConstants.SUPPORTED_AUDIO_FORMATS -> "audio/$subtype"
            else -> "*/*"
        }
    }

    /**
     * Path of [absolutePath] relative to the scan folder [scanFolderPath]: the one formula for every
     * row that stores a relativePath (scan, sync, single-file and folder moves/renames).
     * Returns the path unchanged when it is not inside the scan folder or no scan folder is known.
     */
    fun getRelativePath(absolutePath: String, scanFolderPath: String?): String {
        val root = scanFolderPath?.trimEnd('/') ?: return absolutePath
        if (root.isEmpty()) return absolutePath
        val prefix = "$root/"
        return if (absolutePath.startsWith(prefix)) absolutePath.removePrefix(prefix) else absolutePath
    }

    /**
     * Builds a directory tree using both directories and files.
     * Finds the root dynamically as the directory whose parentUri is not
     * any other directory's uri, so any scanned folder path is supported.
     */
    fun buildDirectoryTree(files: List<FileEntity>, directories: List<DirectoryEntity>): DirectoryEntity? {
        if (directories.isEmpty()) return null

        // Root is the directory whose parentUri is not in the set of known directory URIs
        val directoryUris = directories.map { it.uri }.toSet()
        val root = directories.find { it.parentUri == null || !directoryUris.contains(it.parentUri) }
            ?: return null

        // Create a map of all directories for easy lookup
        val directoriesMap = directories.associateBy { it.uri }.toMutableMap()
        directoriesMap[root.uri] = root

        // Clear subDirectories and files lists before populating them to avoid duplication
        directoriesMap.forEach { (_, directory) ->
            directory.subDirectories.clear()
            directory.files.clear()
        }

        // Build subdirectory relationships
        directories.forEach { directory ->
            if (directory.parentUri != null) {
                val parentDir = directoriesMap[directory.parentUri]
                parentDir?.subDirectories?.add(directory)
            }
        }

        // Assign files to their parent directories
        files.forEach { file ->
            val parentDir = directoriesMap[file.parentUri]
            parentDir?.files?.add(file)
        }

        return root
    }

    /**
     * Get the highest existing suffix for renaming files in a directory.
     * Works with both SD card and internal storage paths.
     */
    suspend fun getHighestExistingSuffix(
        baseNewName: String,
        parentUri: String,
        directoryRepository: DirectoryRepository
    ): Int {
        val allFilesInDirectory = directoryRepository.getFilesInDirectory(parentUri)

        // First, check if the exact baseNewName (without a suffix) already exists
        val exactMatchFile = allFilesInDirectory.find { file ->
            file.name == "$baseNewName.${file.name.substringAfterLast('.', "")}"
        }

        var highestSuffix = if (exactMatchFile != null) {
            1
        } else {
            0
        }

        // Now, find files that match the pattern baseNewName_#, where # is a number
        val matchingFiles = allFilesInDirectory.filter { file ->
            val nameWithoutExtension = file.name.substringBeforeLast('.')
            val pattern = Regex("${Regex.escape(baseNewName)}_\\d+")
            pattern.matches(nameWithoutExtension)
        }

        // Extract the numeric suffix and find the highest one
        val maxSuffix = matchingFiles.mapNotNull { file ->
            val nameWithoutExtension = file.name.substringBeforeLast('.')
            val suffix = nameWithoutExtension.substringAfterLast('_', "")
            suffix.toIntOrNull()  // Convert to Int if it's a valid number
        }.maxOrNull() ?: 0

        highestSuffix = maxOf(highestSuffix, maxSuffix)

        return highestSuffix
    }

    /**
     * The file path a folder picker's tree document id stands for, without looking at the disk.
     * Ids look like `<volume>:<path inside it>`: `primary` is the phone's shared storage, `home` its
     * Documents folder, anything else (an SD card or SSD) is a volume id under /storage.
     * Null for ids that are not a folder on a storage volume.
     */
    fun treeDocumentIdToPath(documentId: String): String? {
        if (documentId.startsWith("raw:")) return documentId.removePrefix("raw:").takeIf { it.startsWith("/") }
        val separator = documentId.indexOf(':')
        if (separator <= 0) return null
        val volume = documentId.substring(0, separator)
        val inside = documentId.substring(separator + 1).trim('/')
        val root = when (volume) {
            "primary" -> "/storage/emulated/0"
            "home" -> "/storage/emulated/0/Documents"
            else -> if (volume.contains('/')) return null else "/storage/$volume"
        }
        return if (inside.isEmpty()) root else "$root/$inside"
    }

    /**
     * Converts the stored scan folder URI (file:// or a folder picker's content:// tree URI) to a file path.
     * Null if it cannot be converted, or, with [mustExist], if nothing is there (e.g. the card is out).
     */
    fun uriToFilePath(context: Context, uriString: String, mustExist: Boolean = true): String? {
        return try {
            val uri = uriString.toUri()
            val path = when (uri.scheme) {
                "file" -> uri.path
                "content" -> DocumentsContract.getTreeDocumentId(uri).let(::treeDocumentIdToPath)
                else -> {
                    Log.w("FilePathUtils", "Unknown URI scheme: ${uri.scheme}")
                    null
                }
            }
            path?.takeIf { !mustExist || File(it).exists() }
        } catch (e: Exception) {
            Log.e("FilePathUtils", "Error converting URI to file path: ${e.message}", e)
            null
        }
    }
}
