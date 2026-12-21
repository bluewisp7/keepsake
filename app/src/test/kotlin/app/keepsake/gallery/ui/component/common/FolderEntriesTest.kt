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
            is FolderEntry.FileRow -> entry.files.joinToString(" ") { it.name }
            is FolderEntry.NoFiles -> "none"
            is FolderEntry.SectionHeader -> "${entry.section.kind} ${entry.sectionFiles.size}"
            is FolderEntry.FileLine -> entry.fileWithTags.file.name
        }
    }

    private fun rows(openFolders: OpenFolders, isGrid: Boolean, folded: Set<MediaSection> = emptySet()) =
        buildFolderRows(openFolders, folded, isGrid).entries

    // ====== rows ======

    @Test fun `no folders give no rows and a closed root gives one`() {
        assertTrue(rows(OpenFolders(emptyList(), emptySet(), emptyMap()), isGrid = true).isEmpty())
        assertEquals(listOf("r"), rows(open(), isGrid = true).describe())
    }

    @Test fun `both views show subfolders by name, then photos, videos and audio`() {
        val openFolders = open("/r" to listOf("s.mp3", "v.MP4", "1.jpg", "2.png", "3.heic", "4.jpg").map { file("/r/$it") })
        assertEquals(
            listOf("r*", "-A", "-b", "Photo 4", "1.jpg 2.png 3.heic", "4.jpg", "Video 1", "v.MP4", "Audio 1", "s.mp3"),
            rows(openFolders, isGrid = true).describe()
        )
        assertEquals(
            listOf("r*", "-A", "-b", "Photo 4", "1.jpg", "2.png", "3.heic", "4.jpg", "Video 1", "v.MP4", "Audio 1", "s.mp3"),
            rows(openFolders, isGrid = false).describe()
        )
        val root = rows(openFolders, isGrid = true).first() as FolderEntry.Folder
        assertEquals(listOf(2, 4, 1, 1), listOf(root.subfolderCount, root.photoCount, root.videoCount, root.audioCount))
    }

    @Test fun `grid lines know the first and the last`() {
        val lines = rows(open("/r" to (1..7).map { file("/r/$it.jpg") }), isGrid = true).filterIsInstance<FolderEntry.FileRow>()
        assertEquals(listOf(true, false, false), lines.map { it.isFirst })
        assertEquals(listOf(false, false, true), lines.map { it.isLast })
    }

    @Test fun `only a loaded folder without files and subfolders is called empty`() {
        assertEquals(listOf("r*", "-A", "-b"), rows(open("/r" to emptyList()), isGrid = true).describe())
        assertEquals(listOf("r*", "-A", "-b*"), rows(open("/r" to emptyList(), loading = setOf("/r/b")), isGrid = true).describe())
        assertEquals(listOf("r*", "-A", "-b*", "none"), rows(open("/r" to emptyList(), "/r/b" to emptyList()), isGrid = true).describe())
    }

    @Test fun `an open folder inside a closed one stays hidden`() {
        assertEquals(listOf("r"), rows(open("/r/A" to listOf(file("/r/A/1.jpg"))), isGrid = true).describe())
    }

    @Test fun `a folded section keeps its header, count and files to select in both views`() {
        val openFolders = open("/r" to listOf(file("/r/1.jpg"), file("/r/2.jpg"), file("/r/v.mp4")))
        for (isGrid in listOf(true, false)) {
            assertEquals(
                listOf("r*", "-A", "-b", "Photo 2", "Video 1", "v.mp4"),
                rows(openFolders, isGrid, folded = setOf(MediaSection("/r", MediaKind.Photo))).describe()
            )
        }
    }

    @Test fun `keys stay unique when a moved file is listed in both folders`() {
        val openFolders = open("/r" to listOf(file("/r/1.jpg", id = "same")), "/r/A" to listOf(file("/r/A/1.jpg", id = "same")))
        for (isGrid in listOf(true, false)) {
            val entries = rows(openFolders, isGrid)
            assertEquals(entries.size, entries.map { it.key }.toSet().size)
        }
    }

    // ====== switching the view ======

    @Test fun `the first file of a grid line is found in the list, and any file in its grid line`() {
        val openFolders = open("/r" to (1..7).map { file("/r/$it.jpg") }, "/r/A" to listOf(file("/r/A/1.jpg")))
        val grid = rows(openFolders, isGrid = true)
        val list = rows(openFolders, isGrid = false)

        val secondLine = grid.first { it.files.firstOrNull()?.uri == "/r/4.jpg" }
        assertEquals("4.jpg", listOf(list[FolderAnchor(secondLine).indexIn(list)!!]).describe().single())
        val sixth = list.first { it.files.firstOrNull()?.uri == "/r/6.jpg" }
        assertEquals(grid.indexOf(secondLine), FolderAnchor(sixth).indexIn(grid))
    }

    @Test fun `folders and section headers are found in the other view, a file in a folded section is not`() {
        val openFolders = open("/r" to (1..4).map { file("/r/$it.jpg") })
        val grid = rows(openFolders, isGrid = true)
        val list = rows(openFolders, isGrid = false)
        grid.filter { it.files.isEmpty() }.forEach { row -> assertEquals(row.key, list[FolderAnchor(row).indexIn(list)!!].key) }

        val folded = rows(openFolders, isGrid = false, folded = setOf(MediaSection("/r", MediaKind.Photo)))
        assertNull(FolderAnchor(grid.last()).indexIn(folded))
    }

    // ====== drag-to-select ======

    @Test fun `a range covers every listed file between two folders, in either direction`() {
        val inA = (1..7).map { file("/r/A/$it.jpg") }
        val inRoot = (1..4).map { file("/r/$it.jpg") }
        val order = FolderSelectionOrder(rows(open("/r" to inRoot, "/r/A" to inA), isGrid = true))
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
        val entries = rows(
            open("/r" to listOf(photo, video), "/r/A" to listOf(inA)),
            isGrid = false,
            folded = setOf(MediaSection("/r", MediaKind.Video))
        )
        val order = FolderSelectionOrder(entries, selectedDirectoryUris = setOf("/r/A"))
        assertNull(order.indexOf(inA.file))
        assertNull(order.indexOf(video.file))
        assertEquals(0, order.indexOf(photo.file))
    }
}
