package app.keepsake.gallery.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.cache.CacheManager
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.dao.DirectoryDao
import app.keepsake.gallery.data.database.entity.DirectoryEntity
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

/** Folder rename, move and delete on a real temp tree against an in-memory Room. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DirectoryRepositoryTest {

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

    private fun repository(directoryDao: DirectoryDao = db.directoryDao()) =
        DirectoryRepository(db.fileDao(), directoryDao, thumbnails, cache, scanFolderResolver, copyFinder())

    private suspend fun addFolder(relative: String): DirectoryEntity {
        val folder = File(root, relative).apply { mkdirs() }
        val row = DirectoryEntity(folder.absolutePath, folder.name, folder.parent, 1, 1, 0)
        db.directoryDao().insertDirectories(listOf(row))
        return row
    }

    private suspend fun addFile(relative: String, fileId: String): FileEntity {
        val file = File(root, relative).apply { parentFile!!.mkdirs(); writeText(fileId) }
        val row = FileEntity(fileId, file.absolutePath, file.name, "image/jpeg", file.parent!!, relative, 1, 1, 1)
        db.fileDao().insertFiles(listOf(row))
        val tagId = db.tagDao().getTagByName("t")?.tagId ?: db.tagDao().insertTag(TagEntity(tagName = "t"))
        db.fileTagCrossRefDao().insertFileTagCrossRef(FileTagCrossRef(fileId, tagId))
        return row
    }

    private suspend fun row(fileId: String) = db.fileDao().getFilesByIds(listOf(fileId)).single()
    private suspend fun directoryUris() = db.directoryDao().getAllDirectories().map { it.uri }.toSet()
    private suspend fun linkedFileIds() = db.fileTagCrossRefDao().getAllFileTagCrossRefs().first().map { it.fileId }.toSet()
    private fun path(relative: String) = File(root, relative).absolutePath

    /** trip/ with a.jpg and day1/b.jpg, plus a sibling "tripx" that a bare prefix match would catch. */
    private suspend fun seedTree(): DirectoryEntity {
        val trip = addFolder("trip")
        addFolder("trip/day1")
        addFolder("tripx")
        addFile("trip/a.jpg", "a")
        addFile("trip/day1/b.jpg", "b")
        addFile("tripx/c.jpg", "c")
        return trip
    }

    @Test fun `rename rewrites every row in the subtree in place and leaves a look-alike sibling alone`() = runBlocking {
        seedTree()

        repository().renameDirectory(path("trip"), "holiday")

        assertTrue(File(root, "holiday/day1/b.jpg").exists())
        assertEquals(setOf(path("holiday"), path("holiday/day1"), path("tripx")), directoryUris())
        val b = row("b")
        assertEquals(path("holiday/day1/b.jpg"), b.uri)
        assertEquals(path("holiday/day1"), b.parentUri)
        assertEquals("holiday/day1/b.jpg", b.relativePath)
        assertEquals(path("holiday"), db.directoryDao().getAllDirectories().single { it.uri == path("holiday/day1") }.parentUri)
        assertEquals(path("tripx/c.jpg"), row("c").uri)
        assertEquals(setOf("a", "b", "c"), linkedFileIds())
        coVerify { cache.invalidateAllDirectoryData() }
    }

    @Test fun `rename refuses a taken name and an invalid one`() = runBlocking {
        seedTree()
        for (name in listOf("tripx", "", "a/b")) {
            try {
                repository().renameDirectory(path("trip"), name)
                fail("expected a refusal for '$name'")
            } catch (_: IllegalArgumentException) {
            }
        }
        assertEquals(path("trip/a.jpg"), row("a").uri)
    }

    @Test fun `rename refuses a blank name, a separator, and the dot names as invalid`() = runBlocking {
        seedTree()
        for (name in listOf(" ", "../trip", ".", "..")) {
            try {
                repository().renameDirectory(path("trip"), name)
                fail("expected InvalidNameException for '$name'")
            } catch (_: InvalidNameException) {
            }
        }
        assertEquals(path("trip/a.jpg"), row("a").uri)
    }

    @Test fun `rename refuses a name taken in another case and leaves an empty folder there alone`() = runBlocking {
        seedTree()
        addFolder("Empty")
        for (name in listOf("TRIPX", "empty")) {
            try {
                repository().renameDirectory(path("trip"), name)
                fail("expected a refusal for '$name'")
            } catch (e: FileNameTakenException) {
                assertEquals(name, e.fileName)
            }
        }
        assertTrue(File(root, "Empty").isDirectory)
        assertTrue(File(root, "trip/a.jpg").exists())
        assertEquals(path("trip/a.jpg"), row("a").uri)
    }

    @Test fun `changing only the case of the folder's own name is allowed`() = runBlocking {
        seedTree()

        repository().renameDirectory(path("trip"), "Trip")

        assertTrue(root.list()!!.contains("Trip"))
        assertFalse(root.list()!!.contains("trip"))
        assertEquals(setOf(path("Trip"), path("Trip/day1"), path("tripx")), directoryUris())
        assertEquals(path("Trip/day1/b.jpg"), row("b").uri)
        assertEquals("Trip/day1/b.jpg", row("b").relativePath)
        assertEquals(setOf("a", "b", "c"), linkedFileIds())
    }

    @Test fun `move refuses a target name taken in another case`() = runBlocking {
        val trip = seedTree()
        addFolder("albums/TRIP")
        try {
            repository().moveDirectory(trip, path("albums"))
            fail("expected a refusal")
        } catch (_: IllegalArgumentException) {
        }
        assertTrue(File(root, "albums/TRIP").isDirectory)
        assertEquals(path("trip/a.jpg"), row("a").uri)
    }

    @Test fun `move relocates the subtree under the destination`() = runBlocking {
        val trip = seedTree()
        addFolder("albums")

        repository().moveDirectory(trip, path("albums"))

        assertTrue(File(root, "albums/trip/a.jpg").exists())
        assertEquals(path("albums/trip/day1/b.jpg"), row("b").uri)
        assertEquals("albums/trip/a.jpg", row("a").relativePath)
        assertEquals(path("albums"), db.directoryDao().getAllDirectories().single { it.uri == path("albums/trip") }.parentUri)
    }

    @Test fun `moving a folder into itself or onto a taken name is refused`() = runBlocking {
        val trip = seedTree()
        addFolder("albums/trip")
        for (destination in listOf(path("trip"), path("trip/day1"), path("albums"))) {
            try {
                repository().moveDirectory(trip, destination)
                fail("expected a refusal for $destination")
            } catch (_: IllegalArgumentException) {
            }
        }
        assertTrue(File(root, "trip/a.jpg").exists())
        assertEquals(path("trip/a.jpg"), row("a").uri)
    }

    @Test fun `a failed database update undoes the rename on disk`() = runBlocking {
        seedTree()
        val failingDao = spyk(db.directoryDao())
        coEvery { failingDao.applyRelocation(any(), any()) } throws IllegalStateException("db")
        try {
            repository(failingDao).renameDirectory(path("trip"), "holiday")
            fail("expected the rollback error")
        } catch (e: Exception) {
            assertTrue(e.message!!.contains("rolled back"))
        }
        assertTrue(File(root, "trip/day1/b.jpg").exists())
        assertFalse(File(root, "holiday").exists())
        assertEquals(path("trip/day1/b.jpg"), row("b").uri)
    }

    @Test fun `delete removes the subtree's rows, links and thumbnails, and nothing outside it`() = runBlocking {
        val trip = seedTree()

        repository().deleteDirectory(trip)

        assertFalse(File(root, "trip").exists())
        assertEquals(setOf(path("tripx")), directoryUris())
        assertEquals(listOf("c"), db.fileDao().getAllFiles().map { it.fileId })
        assertEquals(setOf("c"), linkedFileIds())
        verify { thumbnails.deleteThumbnail("a") }
        verify { thumbnails.deleteThumbnail("b") }
        verify(exactly = 0) { thumbnails.deleteThumbnail("c") }
    }

    @Test fun `deleting a missing folder throws and removes nothing`() = runBlocking {
        val trip = seedTree()
        File(root, "trip").deleteRecursively()
        try {
            repository().deleteDirectory(trip)
            fail("expected FileNotFoundException")
        } catch (_: java.io.FileNotFoundException) {
        }
        assertEquals(setOf("a", "b", "c"), db.fileDao().getAllFiles().map { it.fileId }.toSet())
    }
}
