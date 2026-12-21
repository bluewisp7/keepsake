package app.keepsake.gallery.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.cache.CacheManager
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.repository.move.DestinationEntry
import app.keepsake.gallery.data.repository.move.MoveStep
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Moves on real files in a temp folder against an in-memory Room: keep both, replace, skip, rollback. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FileRepositoryMoveTest {

    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var root: File
    private lateinit var source: File
    private lateinit var destination: File
    private val thumbnails = mockk<ThumbnailRepository>(relaxed = true)
    private val scanFolderResolver = mockk<ScanFolderResolver>()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        root = tmp.newFolder("scan")
        source = File(root, "src").apply { mkdirs() }
        destination = File(root, "dest").apply { mkdirs() }
        coEvery { scanFolderResolver.getScanFolderPath() } returns root.absolutePath
    }

    @After fun tearDown() = db.close()

    private fun copyFinder() = FileCopyFinder(db.fileHashCacheDao(), db.fileDao(), scanFolderResolver)

    private fun repository(fileDao: FileDao = db.fileDao()) = FileRepository(
        fileDao, db.directoryDao(), db.syncDao(), db.fileTagCrossRefDao(), thumbnails,
        mockk(relaxed = true), mockk<CacheManager>(relaxed = true), scanFolderResolver, copyFinder(), mockk<Context>(relaxed = true)
    )

    private fun directoryRepository() = DirectoryRepository(
        db.fileDao(), db.directoryDao(), thumbnails, mockk<CacheManager>(relaxed = true), scanFolderResolver, copyFinder()
    )

    /** A file on disk with [content] and its row (unless [withRow] is false). */
    private suspend fun addFile(folder: File, name: String, fileId: String, content: String = fileId, withRow: Boolean = true): FileEntity {
        val file = File(folder, name).apply { writeText(content) }
        val row = FileEntity(
            fileId = fileId, uri = file.absolutePath, name = name, mimeType = "image/jpeg", parentUri = folder.absolutePath,
            relativePath = file.relativeTo(root).path, createdTime = 1, modifiedTime = 1, size = file.length()
        )
        if (withRow) db.fileDao().insertFiles(listOf(row))
        return row
    }

    private suspend fun tag(fileId: String, name: String) {
        val tagId = db.tagDao().insertTag(TagEntity(tagName = name))
        db.fileTagCrossRefDao().insertFileTagCrossRef(FileTagCrossRef(fileId, tagId))
    }

    private suspend fun tagLinks(): Set<Pair<String, Long>> =
        db.fileTagCrossRefDao().getAllFileTagCrossRefs().first().map { it.fileId to it.tagId }.toSet()

    private suspend fun row(fileId: String) = db.fileDao().getFilesByIds(listOf(fileId)).singleOrNull()

    private fun leftovers() = destination.list().orEmpty().filter { it.startsWith(".keepsake-replacing") }

    @Test fun `keep both moves the file under the free name and leaves the existing one alone`() = runBlocking {
        val incoming = addFile(source, "a.jpg", "incoming")
        addFile(destination, "a.jpg", "existing")
        tag("incoming", "trip")
        tag("existing", "home")
        val linksBefore = tagLinks()

        repository().moveFiles(listOf(incoming to MoveStep.Move(incoming.uri, "a (1).jpg")), destination.absolutePath)

        assertEquals("existing", File(destination, "a.jpg").readText())
        assertEquals("incoming", File(destination, "a (1).jpg").readText())
        assertFalse(File(incoming.uri).exists())
        val moved = row("incoming")!!
        assertEquals("a (1).jpg", moved.name)
        assertEquals(File(destination, "a (1).jpg").absolutePath, moved.uri)
        assertEquals(destination.absolutePath, moved.parentUri)
        assertEquals("dest/a (1).jpg", moved.relativePath)
        assertEquals(File(destination, "a.jpg").absolutePath, row("existing")!!.uri)
        assertEquals(linksBefore, tagLinks())
    }

    @Test fun `replace deletes the existing file like a delete and keeps the incoming tags`() = runBlocking {
        val incoming = addFile(source, "a.jpg", "incoming")
        addFile(destination, "a.jpg", "existing")
        tag("incoming", "trip")
        tag("existing", "home")
        val repository = repository()
        assertEquals(1, repository.countTagsLostByReplacing(incoming, destination.absolutePath, "a.jpg"))

        repository.moveFiles(listOf(incoming to MoveStep.Replace(incoming.uri, "a.jpg")), destination.absolutePath)

        assertEquals("incoming", File(destination, "a.jpg").readText())
        assertFalse(File(incoming.uri).exists())
        assertEquals(emptyList<String>(), leftovers())
        assertNull(row("existing"))
        assertEquals(File(destination, "a.jpg").absolutePath, row("incoming")!!.uri)
        assertEquals(setOf("incoming"), tagLinks().map { it.first }.toSet())
        verify(exactly = 1) { thumbnails.deleteThumbnail("existing") }
        verify(exactly = 0) { thumbnails.deleteThumbnail("incoming") }
    }

    @Test fun `replacing an identical copy keeps the shared tags and thumbnail`() = runBlocking {
        // identical bytes share one fileId, so only the incoming copy has a row
        val incoming = addFile(source, "a.jpg", "same")
        addFile(destination, "a.jpg", "same", withRow = false)
        tag("same", "trip")
        val repository = repository()
        assertEquals(0, repository.countTagsLostByReplacing(incoming, destination.absolutePath, "a.jpg"))

        repository.moveFiles(listOf(incoming to MoveStep.Replace(incoming.uri, "a.jpg")), destination.absolutePath)

        assertEquals(File(destination, "a.jpg").absolutePath, row("same")!!.uri)
        assertEquals(setOf("same"), tagLinks().map { it.first }.toSet())
        assertEquals(emptyList<String>(), leftovers())
        verify(exactly = 0) { thumbnails.deleteThumbnail(any()) }
    }

    @Test fun `replace matches the existing name ignoring case`() = runBlocking {
        val incoming = addFile(source, "a.jpg", "incoming")
        addFile(destination, "A.JPG", "existing")

        repository().replaceFile(incoming, destination.absolutePath, "A.JPG")

        assertNull(row("existing"))
        assertEquals("a.jpg", row("incoming")!!.name)
        assertEquals(listOf("a.jpg"), destination.list()!!.toList())
    }

    @Test fun `skip changes nothing`() = runBlocking {
        val incoming = addFile(source, "a.jpg", "incoming")
        addFile(destination, "a.jpg", "existing")

        repository().moveFiles(listOf(incoming to MoveStep.Skip(incoming.uri)), destination.absolutePath)

        assertEquals("incoming", File(incoming.uri).readText())
        assertEquals("existing", File(destination, "a.jpg").readText())
        assertEquals(incoming.uri, row("incoming")!!.uri)
        assertEquals(File(destination, "a.jpg").absolutePath, row("existing")!!.uri)
    }

    @Test fun `a plain move onto a taken name is refused and overwrites nothing`() = runBlocking {
        val incoming = addFile(source, "a.jpg", "incoming")
        addFile(destination, "a.jpg", "existing")
        try {
            repository().moveFile(incoming, destination.absolutePath)
            fail("expected a refusal")
        } catch (_: IllegalArgumentException) {
        }
        assertEquals("existing", File(destination, "a.jpg").readText())
        assertEquals("incoming", File(incoming.uri).readText())
    }

    @Test fun `a failed database update during replace puts both files back`() = runBlocking {
        val incoming = addFile(source, "a.jpg", "incoming")
        addFile(destination, "a.jpg", "existing")
        tag("existing", "home")
        val failingDao = spyk(db.fileDao())
        coEvery { failingDao.replaceFileAt(any(), any(), any(), any(), any(), any(), any()) } throws IllegalStateException("db")

        try {
            repository(failingDao).replaceFile(incoming, destination.absolutePath, "a.jpg")
            fail("expected the rollback error")
        } catch (e: Exception) {
            assertTrue(e.message!!.contains("rolled back"))
        }

        assertEquals("incoming", File(incoming.uri).readText())
        assertEquals("existing", File(destination, "a.jpg").readText())
        assertEquals(emptyList<String>(), leftovers())
        assertEquals(incoming.uri, row("incoming")!!.uri)
        assertEquals(File(destination, "a.jpg").absolutePath, row("existing")!!.uri)
        assertEquals(setOf("existing"), tagLinks().map { it.first }.toSet())
        verify(exactly = 0) { thumbnails.deleteThumbnail(any()) }
    }

    @Test fun `a failed database update during a move puts the file back`() = runBlocking {
        val incoming = addFile(source, "a.jpg", "incoming")
        val failingDao = spyk(db.fileDao())
        coEvery { failingDao.updateFileNameUriAndRelativePath(any(), any(), any(), any(), any()) } throws IllegalStateException("db")
        try {
            repository(failingDao).moveFile(incoming, destination.absolutePath, "b.jpg")
            fail("expected the rollback error")
        } catch (_: Exception) {
        }
        assertTrue(File(incoming.uri).exists())
        assertFalse(File(destination, "b.jpg").exists())
        assertEquals(incoming.uri, row("incoming")!!.uri)
    }

    @Test fun `one failing file in a batch leaves the others moved and the library consistent`() = runBlocking {
        val first = addFile(source, "a.jpg", "first")
        val gone = addFile(source, "b.jpg", "gone").also { File(it.uri).delete() }
        val third = addFile(source, "c.jpg", "third")
        try {
            repository().moveFiles(
                listOf(first, gone, third).map { it to MoveStep.Move(it.uri, it.name) },
                destination.absolutePath
            )
            fail("expected the batch error")
        } catch (e: Exception) {
            assertTrue(e.message!!.contains("b.jpg"))
        }
        assertEquals(File(destination, "a.jpg").absolutePath, row("first")!!.uri)
        assertEquals(gone.uri, row("gone")!!.uri)
        assertEquals(File(destination, "c.jpg").absolutePath, row("third")!!.uri)
    }

    @Test fun `replace refuses to replace a folder`() = runBlocking {
        val incoming = addFile(source, "a", "incoming")
        File(destination, "a").mkdirs()
        try {
            repository().replaceFile(incoming, destination.absolutePath, "a")
            fail("expected a refusal")
        } catch (_: IllegalArgumentException) {
        }
        assertTrue(File(destination, "a").isDirectory)
        assertTrue(File(incoming.uri).exists())
    }

    @Test fun `keep both for a folder moves the subtree under the free name`() = runBlocking {
        val folder = File(source, "trip").apply { mkdirs() }
        val inside = addFile(folder, "x.jpg", "inside")
        File(destination, "trip").mkdirs()
        val folderRow = DirectoryEntity(folder.absolutePath, "trip", source.absolutePath, 1, 1, 0)
        db.directoryDao().insertDirectories(listOf(folderRow))

        directoryRepository().moveDirectory(folderRow, destination.absolutePath, "trip (1)")

        val movedFolder = File(destination, "trip (1)")
        assertTrue(File(movedFolder, "x.jpg").exists())
        assertTrue(File(destination, "trip").isDirectory)
        assertEquals(File(movedFolder, "x.jpg").absolutePath, row(inside.fileId)!!.uri)
        assertEquals(listOf(movedFolder.absolutePath), db.directoryDao().getAllDirectories().map { it.uri })
    }

    @Test fun `destination entries list disk entries and stale rows once`() = runBlocking {
        addFile(destination, "a.jpg", "a")
        File(destination, "sub").mkdirs()
        // a row whose file is gone still holds its name in the unique index
        addFile(destination, "stale.jpg", "stale").also { File(it.uri).delete() }

        val entries = directoryRepository().getDestinationEntries(destination.absolutePath)

        assertEquals(
            setOf(DestinationEntry("a.jpg", false), DestinationEntry("sub", true), DestinationEntry("stale.jpg", false)),
            entries.toSet()
        )
        assertEquals(3, entries.size)
    }
}
