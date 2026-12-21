package app.keepsake.gallery.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.cache.CacheManager
import app.keepsake.gallery.data.cache.FileOperation
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagEntity
import io.mockk.coEvery
import io.mockk.coVerify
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
import java.io.FileNotFoundException

/** Single-file delete and rename on real files in a temp folder against an in-memory Room. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FileRepositoryDeleteRenameTest {

    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var root: File
    private val thumbnails = mockk<ThumbnailRepository>(relaxed = true)
    private val cache = mockk<CacheManager>(relaxed = true)
    private val scanFolderResolver = mockk<ScanFolderResolver>()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        root = tmp.newFolder("scan")
        coEvery { scanFolderResolver.getScanFolderPath() } returns root.absolutePath
    }

    @After fun tearDown() = db.close()

    private fun copyFinder() = FileCopyFinder(db.fileHashCacheDao(), db.fileDao(), scanFolderResolver)

    private fun repository(fileDao: FileDao = db.fileDao()) = FileRepository(
        fileDao, db.directoryDao(), db.syncDao(), db.fileTagCrossRefDao(), thumbnails,
        mockk(relaxed = true), cache, scanFolderResolver, copyFinder(), mockk<Context>(relaxed = true)
    )

    private suspend fun addFile(name: String, fileId: String, tagName: String? = null): FileEntity {
        val file = File(root, name).apply { writeText(fileId) }
        val row = FileEntity(fileId, file.absolutePath, name, "image/jpeg", root.absolutePath, name, 1, 1, file.length())
        db.fileDao().insertFiles(listOf(row))
        if (tagName != null) {
            val tagId = db.tagDao().getTagByName(tagName)?.tagId ?: db.tagDao().insertTag(TagEntity(tagName = tagName))
            db.fileTagCrossRefDao().insertFileTagCrossRef(FileTagCrossRef(fileId, tagId))
        }
        return row
    }

    private suspend fun row(fileId: String) = db.fileDao().getFilesByIds(listOf(fileId)).singleOrNull()
    private suspend fun linkedFileIds() = db.fileTagCrossRefDao().getAllFileTagCrossRefs().first().map { it.fileId }.toSet()

    // ====== delete ======

    @Test fun `delete removes the file, its row, its links and its thumbnail`() = runBlocking {
        val a = addFile("a.jpg", "a", tagName = "trip")
        addFile("b.jpg", "b", tagName = "trip")

        repository().deleteFile(a)

        assertFalse(File(a.uri).exists())
        assertNull(row("a"))
        assertEquals(setOf("b"), linkedFileIds())
        verify { thumbnails.deleteThumbnail("a") }
        coVerify { cache.invalidateFileOperation(a, FileOperation.Deleted) }
    }

    @Test fun `deleting a missing file throws and keeps its row and links`() = runBlocking {
        val a = addFile("a.jpg", "a", tagName = "trip")
        File(a.uri).delete()
        try {
            repository().deleteFile(a)
            fail("expected FileNotFoundException")
        } catch (_: FileNotFoundException) {
        }
        assertEquals(a, row("a"))
        assertEquals(setOf("a"), linkedFileIds())
        verify(exactly = 0) { thumbnails.deleteThumbnail(any()) }
    }

    @Test fun `a batch delete deletes what it can, then names what failed`() = runBlocking {
        val a = addFile("a.jpg", "a")
        val gone = addFile("gone.jpg", "gone").also { File(it.uri).delete() }
        val c = addFile("c.jpg", "c")
        try {
            repository().deleteFiles(listOf(a, gone, c))
            fail("expected the batch error")
        } catch (e: Exception) {
            assertTrue(e.message!!.contains("gone.jpg"))
        }
        assertNull(row("a"))
        assertNull(row("c"))
        assertEquals(gone, row("gone"))
    }

    // ====== rename ======

    @Test fun `rename updates the row in place and keeps the tags`() = runBlocking {
        val a = addFile("a.jpg", "a", tagName = "trip")
        File(root, "sub").mkdirs()

        repository().renameFile(a, "b.jpg")

        assertFalse(File(a.uri).exists())
        assertEquals("a", File(root, "b.jpg").readText())
        val renamed = row("a")!!
        assertEquals("b.jpg", renamed.name)
        assertEquals(File(root, "b.jpg").absolutePath, renamed.uri)
        assertEquals("b.jpg", renamed.relativePath)
        assertEquals(setOf("a"), linkedFileIds())
        verify(exactly = 0) { thumbnails.deleteThumbnail(any()) }
    }

    @Test fun `renaming onto an existing name is refused and overwrites nothing`() = runBlocking {
        val a = addFile("a.jpg", "a")
        addFile("b.jpg", "b")
        try {
            repository().renameFile(a, "b.jpg")
            fail("expected FileNameTakenException")
        } catch (e: FileNameTakenException) {
            assertEquals("b.jpg", e.fileName)
        }
        assertEquals("a", File(root, "a.jpg").readText())
        assertEquals("b", File(root, "b.jpg").readText())
        assertEquals(a, row("a"))
    }

    @Test fun `a name taken in another case is refused too`() = runBlocking {
        val a = addFile("a.jpg", "a")
        addFile("B.JPG", "b")
        try {
            repository().renameFile(a, "b.jpg")
            fail("expected FileNameTakenException")
        } catch (_: FileNameTakenException) {
        }
        assertEquals("b", File(root, "B.JPG").readText())
        assertEquals(a, row("a"))
    }

    @Test fun `a folder name is taken too`() = runBlocking {
        val a = addFile("a.jpg", "a")
        File(root, "trip").mkdirs()
        try {
            repository().renameFile(a, "trip")
            fail("expected FileNameTakenException")
        } catch (_: FileNameTakenException) {
        }
        assertTrue(File(root, "trip").isDirectory)
    }

    @Test fun `changing only the case of the file's own name is allowed`() = runBlocking {
        val a = addFile("a.jpg", "a", tagName = "trip")

        repository().renameFile(a, "A.JPG")

        assertEquals(listOf("A.JPG"), root.list()!!.toList())
        assertEquals("a", File(root, "A.JPG").readText())
        assertEquals("A.JPG", row("a")!!.name)
        assertEquals(setOf("a"), linkedFileIds())
    }

    @Test fun `renaming to the same name changes nothing`() = runBlocking {
        val a = addFile("a.jpg", "a")
        repository().renameFile(a, "a.jpg")
        assertEquals(a, row("a"))
        coVerify(exactly = 0) { cache.invalidateFileOperation(any(), any()) }
    }

    @Test fun `a name that is blank or leads out of the folder is refused`() = runBlocking {
        val a = addFile("a.jpg", "a", tagName = "trip")
        File(root, "sub").mkdirs()
        for (name in listOf("", "  ", ".", "..", "../escaped.jpg", "sub/a.jpg", "/a.jpg")) {
            try {
                repository().renameFile(a, name)
                fail("expected InvalidNameException for '$name'")
            } catch (_: InvalidNameException) {
            }
        }
        assertEquals("a", File(root, "a.jpg").readText())
        assertFalse(File(root.parentFile, "escaped.jpg").exists())
        assertEquals(a, row("a"))
    }

    @Test fun `renaming a missing file throws and changes nothing`() = runBlocking {
        val a = addFile("a.jpg", "a")
        File(a.uri).delete()
        try {
            repository().renameFile(a, "b.jpg")
            fail("expected FileNotFoundException")
        } catch (_: FileNotFoundException) {
        }
        assertEquals(a, row("a"))
    }

    @Test fun `a failed database update during rename puts the file back`() = runBlocking {
        val a = addFile("a.jpg", "a")
        val failingDao = spyk(db.fileDao())
        coEvery { failingDao.renameFileWithTagsAndReferences(any(), any(), any(), any(), any()) } throws IllegalStateException("db")
        try {
            repository(failingDao).renameFile(a, "b.jpg")
            fail("expected the rollback error")
        } catch (e: Exception) {
            assertTrue(e.message!!.contains("rolled back"))
        }
        assertTrue(File(a.uri).exists())
        assertFalse(File(root, "b.jpg").exists())
        assertEquals(a, row("a"))
    }
}
