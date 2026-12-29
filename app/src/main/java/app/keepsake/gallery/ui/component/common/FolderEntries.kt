package app.keepsake.gallery.ui.component.common

import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.utils.actualMimeType
import app.keepsake.gallery.utils.listId
import java.io.File

/**
 * Project: Keepsake
 * File: FolderEntries
 *
 * The open folders of the Folders screen flattened into the rows of one lazy list, so only the
 * rows on screen are composed however many files an open folder holds. Pure: the ViewModel runs it
 * off the main thread (see observeOpenFolders) and the screen only draws the result. Grid and list
 * differ only in the rows of files, so folders and section headers keep their place in a switch.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** What the Folders screen knows about the library: every folder, which are open, and their loaded files. */
data class OpenFolders(
    val directories: List<DirectoryEntity>,
    val expandedUris: Set<String>,
    /** An open folder whose files are still loading has no entry (unlike an empty one). */
    val filesByDirectory: Map<String, List<FileWithTags>>,
)

/**
 * One row of the Folders screen. [key] is unique within a list: it names the folder as well as the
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
        val audioCount: Int,
    ) : FolderEntry("folder:${directory.uri}")

    /** One line of file cells in the grid view. */
    class FileRow(
        val section: MediaSection,
        rowIndex: Int,
        override val files: List<FileEntity>,
        val isFirst: Boolean,
        val isLast: Boolean,
    ) : FolderEntry("row:$rowIndex:${section.kind}:${section.directoryUri}")

    /** Says that an open folder holds nothing. */
    class NoFiles(directoryUri: String, val level: Int) : FolderEntry("empty:$directoryUri")

    /** Title of an open folder's photos, videos or audio; [level] is the depth of its files. */
    class SectionHeader(
        val section: MediaSection,
        val level: Int,
        val isExpanded: Boolean,
        val sectionFiles: List<FileEntity>,
    ) : FolderEntry("section:${section.kind}:${section.directoryUri}")

    /** One file in the list view. */
    class FileLine(
        val section: MediaSection,
        val level: Int,
        val fileWithTags: FileWithTags,
        val isFirst: Boolean,
    ) : FolderEntry("file:${fileWithTags.file.listId}:${section.directoryUri}") {
        override val files: List<FileEntity> = listOf(fileWithTags.file)
    }
}

enum class MediaKind { Photo, Video, Audio }

/** The photos, the videos or the audio files of one folder. */
data class MediaSection(val directoryUri: String, val kind: MediaKind)

/** The rows together with the view they were built for, so a switch reaches the screen in one step. */
class FolderRows(val entries: List<FolderEntry>, val isGrid: Boolean)

/** Files per line in the grid view. */
const val FOLDER_GRID_COLUMNS = 3

/**
 * Each open folder shows its subfolders by name, then a section of photos, of videos and of audio:
 * a header and, unless it is in [foldedSections], its files, in lines of [FOLDER_GRID_COLUMNS] for
 * the grid or one per row for the list.
 */
fun buildFolderRows(openFolders: OpenFolders, foldedSections: Set<MediaSection>, isGrid: Boolean): FolderRows =
    FolderRows(
        flattenOpenFolders(openFolders) { directory, level, hasSubfolders, media ->
            // no media: still loading, "empty" would only flash
            if (media != null && media.isEmpty && !hasSubfolders) add(FolderEntry.NoFiles(directory.uri, level + 1))
            media?.byKind?.forEach { (kind, files) ->
                val section = MediaSection(directory.uri, kind)
                val isExpanded = section !in foldedSections
                add(FolderEntry.SectionHeader(section, level + 1, isExpanded, files.map { it.file }))
                when {
                    !isExpanded -> Unit
                    isGrid -> {
                        val lines = files.map { it.file }.chunked(FOLDER_GRID_COLUMNS)
                        lines.forEachIndexed { index, line ->
                            add(FolderEntry.FileRow(section, index, line, index == 0, index == lines.lastIndex))
                        }
                    }
                    else -> files.forEachIndexed { index, file ->
                        add(FolderEntry.FileLine(section, level + 1, file, index == 0))
                    }
                }
            }
        },
        isGrid
    )

/** A place in the rows that both views have: a file, or a row without files (folder, section header). */
data class FolderAnchor(val rowKey: String, val fileUri: String?) {
    constructor(row: FolderEntry) : this(row.key, row.files.firstOrNull()?.uri)

    /** Index of the row that shows this place in [entries], or null when it is not listed. */
    fun indexIn(entries: List<FolderEntry>): Int? = entries.indexOfFirst { row ->
        if (fileUri == null) row.key == rowKey else row.files.any { it.uri == fileUri }
    }.takeIf { it >= 0 }
}

private fun mediaKindOf(file: FileEntity): MediaKind? {
    val mimeType = file.actualMimeType
    return when {
        mimeType.startsWith("image/") -> MediaKind.Photo
        mimeType.startsWith("video/") -> MediaKind.Video
        mimeType.startsWith("audio/") -> MediaKind.Audio
        else -> null
    }
}

private class FolderMedia(files: List<FileWithTags>) {
    val isEmpty = files.isEmpty()
    private val grouped = files.groupBy { mediaKindOf(it.file) }
    // in the order the sections are shown; kinds without files are left out
    val byKind = MediaKind.entries.mapNotNull { kind -> grouped[kind]?.let { kind to it } }
    fun count(kind: MediaKind) = grouped[kind]?.size ?: 0
}

/** Walks the folders from the root, depth first; [addFiles] appends the rows under an open folder's subfolders. */
private fun flattenOpenFolders(
    openFolders: OpenFolders,
    addFiles: MutableList<FolderEntry>.(
        directory: DirectoryEntity, level: Int, hasSubfolders: Boolean, media: FolderMedia?
    ) -> Unit,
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
                    photoCount = media?.count(MediaKind.Photo) ?: 0,
                    videoCount = media?.count(MediaKind.Video) ?: 0,
                    audioCount = media?.count(MediaKind.Audio) ?: 0,
                )
            )
            if (!isExpanded) return
            subfolders.sortedBy { it.name.lowercase() }.forEach { addFolder(it, level + 1) }
            addFiles(directory, level, subfolders.isNotEmpty(), media)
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
