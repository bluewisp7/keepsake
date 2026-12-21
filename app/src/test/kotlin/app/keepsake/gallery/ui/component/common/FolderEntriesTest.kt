package app.keepsake.gallery.ui.component.common

import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Project: Keepsake
 * File: FolderEntriesTest
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
class FolderEntriesTest {

    private fun folder(uri: String, parent: String?) =
        DirectoryEntity(uri, uri.substringAfterLast('/'), parent, 1, 1, 0)

    private fun file(uri: String, id: String = uri) = FileWithTags(
        FileEntity(id, uri, uri.substringAfterLast('/'), "", uri.substringBeforeLast('/'), uri, 1, 1, 1),
        emptyList()
    )

    private val directories = listOf(folder("/r", "/"), folder("/r/b", "/r"), folder("/r/A", "/r"), folder("/r/A/x", "/r/A"))

    private fun open(vararg files: Pair<String, List<FileWithTags>>, loading: Set<String> = emptySet()) =
        OpenFolders(directories, files.map { it.first }.toSet() + loading, files.toMap())

    private fun List<FolderEntry>.describe() = map { entry ->
        when (entry) {
            is FolderEntry.Folder -> "${"-".repeat(entry.level)}${entry.directory.name}${if (entry.isExpanded) "*" else ""}"
            is FolderEntry.FilesHeader -> "files"
            is FolderEntry.FileRow -> entry.files.joinToString(" ") { it.name }
            is FolderEntry.NoFiles -> "none"
            is FolderEntry.SectionHeader -> (if (entry.section.isVideo) "videos " else "photos ") + entry.sectionFiles.size
            is FolderEntry.FileLine -> entry.fileWithTags.file.name
        }
    }

    // ====== grid ======

    @Test fun `no folders give no rows and a closed root gives one`() {
        assertTrue(buildFolderGridEntries(OpenFolders(emptyList(), emptySet(), emptyMap())).isEmpty())
        assertEquals(listOf("r"), buildFolderGridEntries(open()).describe())
    }

    @Test fun `grid shows subfolders by name, then photos, videos and audio in lines`() {
        val files = listOf("s.mp3", "v.MP4", "1.jpg", "2.png", "3.heic", "4.jpg").map { file("/r/$it") }
        assertEquals(
            listOf("r*", "-A", "-b", "files", "1.jpg 2.png 3.heic", "4.jpg v.MP4 s.mp3"),
            buildFolderGridEntries(open("/r" to files)).describe()
        )
    }

    @Test fun `grid lines know the first and the last`() {
        val lines = buildFolderGridEntries(open("/r" to (1..7).map { file("/r/$it.jpg") }))
            .filterIsInstance<FolderEntry.FileRow>()
        assertEquals(listOf(true, false, false), lines.map { it.isFirst })
        assertEquals(listOf(false, false, true), lines.map { it.isLast })
    }

    @Test fun `a folder still loading says nothing, an empty one says so`() {
        assertEquals(listOf("r*", "-A", "-b"), buildFolderGridEntries(open(loading = setOf("/r"))).describe())
        assertEquals(listOf("r*", "-A", "-b", "none"), buildFolderGridEntries(open("/r" to emptyList())).describe())
    }

    @Test fun `an open folder inside a closed one stays hidden`() {
        assertEquals(listOf("r"), buildFolderGridEntries(open("/r/A" to listOf(file("/r/A/1.jpg")))).describe())
    }

    // ====== tree ======

    @Test fun `tree nests folders and shows photo and video sections without audio`() {
        val entries = buildFolderTreeEntries(
            open("/r" to listOf(file("/r/v.mp4"), file("/r/1.jpg"), file("/r/s.mp3")), "/r/A" to listOf(file("/r/A/2.jpg"))),
            foldedSections = emptySet()
        )
        assertEquals(
            listOf("r*", "-b", "-A*", "--x", "photos 1", "2.jpg", "photos 1", "1.jpg", "videos 1", "v.mp4"),
            entries.describe()
        )
        val root = entries.first() as FolderEntry.Folder
        assertEquals(listOf(2, 1, 1), listOf(root.subfolderCount, root.photoCount, root.videoCount))
    }

    @Test fun `a folded section keeps its header, count and files to select`() {
        val entries = buildFolderTreeEntries(
            open("/r" to listOf(file("/r/1.jpg"), file("/r/2.jpg"), file("/r/v.mp4"))),
            foldedSections = setOf(MediaSection("/r", isVideo = false))
        )
        assertEquals(listOf("r*", "-b", "-A", "photos 2", "videos 1", "v.mp4"), entries.describe())
    }

    // ====== keys ======

    @Test fun `keys stay unique when a moved file is listed in both folders`() {
        val openFolders = open("/r" to listOf(file("/r/1.jpg", id = "same")), "/r/A" to listOf(file("/r/A/1.jpg", id = "same")))
        for (entries in listOf(buildFolderGridEntries(openFolders), buildFolderTreeEntries(openFolders, emptySet()))) {
            assertEquals(entries.size, entries.map { it.key }.toSet().size)
        }
    }

    // ====== drag-to-select ======

    @Test fun `a range covers every listed file between two folders, in either direction`() {
        val inA = (1..7).map { file("/r/A/$it.jpg") }
        val inRoot = (1..4).map { file("/r/$it.jpg") }
        val order = FolderSelectionOrder(buildFolderGridEntries(open("/r" to inRoot, "/r/A" to inA)))
        val from = order.indexOf(inA[5].file)!!
        val to = order.indexOf(inRoot[1].file)!!
        val expected = listOf(inA[5], inA[6], inRoot[0], inRoot[1]).map { it.file }
        assertEquals(expected, order.filesBetween(from, to))
        assertEquals(expected, order.filesBetween(to, from))
    }

    @Test fun `files of a selected folder and of a folded section take no part`() {
        val inA = file("/r/A/1.jpg")
        val photo = file("/r/1.jpg")
        val video = file("/r/v.mp4")
        val entries = buildFolderTreeEntries(
            open("/r" to listOf(photo, video), "/r/A" to listOf(inA)),
            foldedSections = setOf(MediaSection("/r", isVideo = true))
        )
        val order = FolderSelectionOrder(entries, selectedDirectoryUris = setOf("/r/A"))
        assertNull(order.indexOf(inA.file))
        assertNull(order.indexOf(video.file))
        assertEquals(0, order.indexOf(photo.file))
    }
}
