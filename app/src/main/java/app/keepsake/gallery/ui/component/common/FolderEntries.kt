package app.keepsake.gallery.ui.component.common

import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.utils.AppConstants
import java.io.File

/**
 * Project: Keepsake
 * File: FolderEntries
 *
 * The open folders of the two folder screens flattened into the rows of one lazy list, so only the
 * rows on screen are composed however many files an open folder holds. Pure: the ViewModels run it
 * off the main thread (see observeOpenFolders) and the screens only draw the result.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** What the folder screens know about the library: every folder, which are open, and their loaded files. */
data class OpenFolders(
    val directories: List<DirectoryEntity>,
    val expandedUris: Set<String>,
    /** An open folder whose files are still loading has no entry (unlike an empty one). */
    val filesByDirectory: Map<String, List<FileWithTags>>,
)

/**
 * One row of a folder screen. [key] is unique within a list: it names the folder as well as the
 * file, since a file that has just moved can be listed in both folders until each has reloaded.
 *
 * Not data classes on purpose: comparing two lists of thousands of rows by content, as state
 * holders do on every new value, would cost more than drawing the few rows on screen again.
 */
sealed class FolderEntry(val key: String) {
    /** The selectable files the row shows, left to right. */
    open val files: List<FileEntity> get() = emptyList()

    class Folder(
        val directory: DirectoryEntity,
        val level: Int,
        val isExpanded: Boolean,
        val subfolderCount: Int,
        // counts are 0 until the folder is open: its files load only then
        val photoCount: Int,
        val videoCount: Int,
    ) : FolderEntry("folder:${directory.uri}")

    /** The "Files" title above an open folder's grid. */
    class FilesHeader(directoryUri: String) : FolderEntry("files:$directoryUri")

    /** One line of an open folder's grid. */
    class FileRow(
        directoryUri: String,
        rowIndex: Int,
        override val files: List<FileEntity>,
        val isFirst: Boolean,
        val isLast: Boolean,
    ) : FolderEntry("row:$rowIndex:$directoryUri")

    /** Says that an open folder holds no files. */
    class NoFiles(directoryUri: String) : FolderEntry("empty:$directoryUri")

    /** Title of an open folder's photos or videos in the tree; [level] is the depth of its files. */
    class SectionHeader(
        val section: MediaSection,
        val level: Int,
        val isExpanded: Boolean,
        val sectionFiles: List<FileEntity>,
    ) : FolderEntry("section:${section.isVideo}:${section.directoryUri}")

    /** One file line of the tree. */
    class FileLine(
        val section: MediaSection,
        val level: Int,
        val fileWithTags: FileWithTags,
        val isFirst: Boolean,
    ) : FolderEntry("file:${fileWithTags.file.fileId}:${section.directoryUri}") {
        override val files: List<FileEntity> = listOf(fileWithTags.file)
    }
}

/** The photos or the videos of one folder in the folder tree. */
data class MediaSection(val directoryUri: String, val isVideo: Boolean)

/** Files per line in the folder grid. */
const val FOLDER_GRID_COLUMNS = 3

/**
 * Rows of the folder grid screen: each open folder shows its subfolders by name, then its files in
 * lines of [columns], photos first, then videos, then audio.
 */
fun buildFolderGridEntries(openFolders: OpenFolders, columns: Int = FOLDER_GRID_COLUMNS): List<FolderEntry> =
    flattenOpenFolders(
        openFolders,
        orderSubfolders = { subfolders -> subfolders.sortedBy { it.name.lowercase() } },
    ) { directory, _, media ->
        when {
            // still loading: "no files" would only flash
            media == null -> Unit
            media.isEmpty -> add(FolderEntry.NoFiles(directory.uri))
            else -> {
                add(FolderEntry.FilesHeader(directory.uri))
                val lines = (media.photos + media.videos + media.audios).map { it.file }.chunked(columns)
                lines.forEachIndexed { index, files ->
                    add(FolderEntry.FileRow(directory.uri, index, files, index == 0, index == lines.lastIndex))
                }
            }
        }
    }

/**
 * Rows of the folder tree screen: each open folder shows its subfolders, then a photo and a video
 * section, each with a header and, unless it is in [foldedSections], one line per file.
 */
fun buildFolderTreeEntries(openFolders: OpenFolders, foldedSections: Set<MediaSection>): List<FolderEntry> =
    flattenOpenFolders(openFolders, orderSubfolders = { it }) { directory, level, media ->
        fun addSection(files: List<FileWithTags>, isVideo: Boolean) {
            if (files.isEmpty()) return
            val section = MediaSection(directory.uri, isVideo)
            val isExpanded = section !in foldedSections
            add(FolderEntry.SectionHeader(section, level + 1, isExpanded, files.map { it.file }))
            if (isExpanded) {
                files.forEachIndexed { index, file -> add(FolderEntry.FileLine(section, level + 1, file, index == 0)) }
            }
        }
        if (media != null) {
            addSection(media.photos, isVideo = false)
            addSection(media.videos, isVideo = true)
        }
    }

private enum class MediaKind { Photo, Video, Audio }

private fun mediaKindOf(file: FileEntity): MediaKind? = when (File(file.uri).extension.lowercase()) {
    in AppConstants.SUPPORTED_IMAGE_FORMATS -> MediaKind.Photo
    in AppConstants.SUPPORTED_VIDEO_FORMATS -> MediaKind.Video
    in AppConstants.SUPPORTED_AUDIO_FORMATS -> MediaKind.Audio
    else -> null
}

private class FolderMedia(files: List<FileWithTags>) {
    val isEmpty = files.isEmpty()
    private val byKind = files.groupBy { mediaKindOf(it.file) }
    val photos = byKind[MediaKind.Photo].orEmpty()
    val videos = byKind[MediaKind.Video].orEmpty()
    val audios = byKind[MediaKind.Audio].orEmpty()
}

/** Walks the folders from the root, depth first; [addFiles] appends the rows under an open folder's subfolders. */
private fun flattenOpenFolders(
    openFolders: OpenFolders,
    orderSubfolders: (List<DirectoryEntity>) -> List<DirectoryEntity>,
    addFiles: MutableList<FolderEntry>.(directory: DirectoryEntity, level: Int, media: FolderMedia?) -> Unit,
): List<FolderEntry> {
    val directoryUris = openFolders.directories.mapTo(HashSet()) { it.uri }
    // the root is the folder whose parent is not a known folder itself
    val root = openFolders.directories.find { it.parentUri == null || it.parentUri !in directoryUris }
        ?: return emptyList()
    val subfoldersByParent = openFolders.directories.groupBy { it.parentUri }

    return buildList {
        fun addFolder(directory: DirectoryEntity, level: Int) {
            val isExpanded = directory.uri in openFolders.expandedUris
            val subfolders = subfoldersByParent[directory.uri].orEmpty()
            val media = if (isExpanded) openFolders.filesByDirectory[directory.uri]?.let(::FolderMedia) else null
            add(
                FolderEntry.Folder(
                    directory, level, isExpanded, subfolders.size,
                    photoCount = media?.photos?.size ?: 0,
                    videoCount = media?.videos?.size ?: 0,
                )
            )
            if (!isExpanded) return
            orderSubfolders(subfolders).forEach { addFolder(it, level + 1) }
            addFiles(directory, level, media)
        }
        addFolder(root, 0)
    }
}

/**
 * Drag-to-select positions in [entries]: every selectable file in reading order, whether or not its
 * row is on screen. Files directly in [selectedDirectoryUris] are left out: the selected folder
 * already covers them.
 */
class FolderSelectionOrder(entries: List<FolderEntry>, selectedDirectoryUris: Set<String> = emptySet()) {
    private val files = entries.flatMap { it.files }.filterNot { it.parentUri in selectedDirectoryUris }
    // keyed by the whole row, so a file listed in two folders for a moment keeps two positions
    private val positions = HashMap<FileEntity, Int>(files.size * 2).apply {
        files.forEachIndexed { index, file -> put(file, index) }
    }

    fun indexOf(file: FileEntity): Int? = positions[file]

    fun fileAt(index: Int): FileEntity? = files.getOrNull(index)

    /** Files between two positions, both included, in either order. */
    fun filesBetween(fromIndex: Int, toIndex: Int): List<FileEntity> {
        val first = minOf(fromIndex, toIndex).coerceAtLeast(0)
        val last = maxOf(fromIndex, toIndex).coerceAtMost(files.lastIndex)
        return if (first > last) emptyList() else files.subList(first, last + 1).toList()
    }
}
