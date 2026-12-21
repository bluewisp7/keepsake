package app.keepsake.gallery.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.cache.CacheManager
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileHashCacheEntity
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagEntity
import io.mockk.coEvery
import io.mockk.mockk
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

/**
 * Deleting one of several byte-identical files, which share one fileId and one row, on real files
 * in a temp folder against an in-memory Room.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeleteWithCopiesTest {

    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var root: File
    private val thumbnails = mockk<ThumbnailRepository>(relaxed = true)
    private val scanFolderResolver = mockk<ScanFolderResolver>()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        root = tmp.newFolder("scan")
        coEvery { scanFolderResolver.getScanFolderPath() } returns root.absolutePath
    }

    @After fun tearDown() = db.close()

    private fun finder() = FileCopyFinder(db.fileHashCacheDao(), db.fileDao(), scanFolderResolver)

    private fun files() = FileRepository(
        db.fileDao(), db.directoryDao(), db.syncDao(), db.fileTagCrossRefDao(), thumbnails, mockk(relaxed = true),
        mockk<CacheManager>(relaxed = true), scanFolderResolver, finder(), mockk<Context>(relaxed = true)
    )

    private fun folders() = DirectoryRepository(
        db.fileDao(), db.directoryDao(), thumbnails, mockk<CacheManager>(relaxed = true), scanFolderResolver, finder()
    )

    /** A scanned file: on disk and in the hash cache. Only one copy of a content gets a row, see [addRow]. */
    private suspend fun scanned(relative: String, fileId: String = "same", modified: Long = 5_000, base: File = root): File {
        val file = File(base, relative).apply { parentFile!!.mkdirs(); writeText(fileId); setLastModified(modified) }
        db.fileHashCacheDao().insertHash(FileHashCacheEntity("${file.absolutePath}-${file.lastModified()}", fileId))
        return file
    }

    /** The library row for [file], tagged. */
    private suspend fun addRow(file: File, fileId: String = "same"): FileEntity {
        val row = buildFileEntity(file, root.absolutePath, fileId)
        db.fileDao().insertFiles(listOf(row))
        val tagId = db.tagDao().getTagByName("trip")?.tagId ?: db.tagDao().insertTag(TagEntity(tagName = "trip"))
        db.fileTagCrossRefDao().insertFileTagCrossRef(FileTagCrossRef(fileId, tagId))
        return row
    }

    private suspend fun folder(relative: String): DirectoryEntity {
        val row = buildDirectoryEntity(File(root, relative).apply { mkdirs() })
        db.directoryDao().insertDirectories(listOf(row))
        return row
    }

    private suspend fun row(fileId: String = "same") = db.fileDao().getFilesByIds(listOf(fileId)).singleOrNull()
    private suspend fun taggedIds() = db.fileTagCrossRefDao().getAllFileTagCrossRefs().first().map { it.fileId }.toSet()

    private suspend fun assertRowIsAt(file: File, fileId: String = "same") {
        assertEquals(buildFileEntity(file, root.absolutePath, fileId), row(fileId))
        assertTrue(fileId in taggedIds())
        verify(exactly = 0) { thumbnails.deleteThumbnail(fileId) }
    }

    private suspend fun assertForgotten(fileId: String = "same") {
        assertNull(row(fileId))
        assertFalse(fileId in taggedIds())
        verify { thumbnails.deleteThumbnail(fileId) }
    }

    // ====== single files ======

    @Test fun `the row, tags and thumbnail move to the copy that is left`() = runBlocking {
        val deleted = scanned("a.jpg")
        val copy = scanned("Holidays/b.png", modified = 9_000)
        val row = addRow(deleted)

        assertEquals(copy.absolutePath, files().deleteFile(row)?.uri)

        assertFalse(deleted.exists())
        assertTrue(copy.exists())
        assertRowIsAt(copy)
    }

    @Test fun `of several copies the first path is taken`() = runBlocking {
        val row = addRow(scanned("a.jpg"))
        scanned("z.jpg")
        val first = scanned("b.jpg")
        files().deleteFile(row)
        assertRowIsAt(first)
    }

    @Test fun `without another copy everything goes`() = runBlocking {
        val row = addRow(scanned("a.jpg"))
        assertNull(files().deleteFile(row))
        assertForgotten()
    }

    @Test fun `a copy that changed or disappeared since the scan does not count`() = runBlocking {
        val row = addRow(scanned("a.jpg"))
        scanned("changed.jpg").setLastModified(8_000)
        scanned("gone.jpg").delete()
        assertNull(files().deleteFile(row))
        assertForgotten()
    }

    @Test fun `a copy outside the scan folder does not count, even next to a look-alike name`() = runBlocking {
        val row = addRow(scanned("a.jpg"))
        scanned("scan-old/a.jpg", base = root.parentFile!!)
        assertNull(files().deleteFile(row))
        assertForgotten()
    }

    @Test fun `a path that another row holds is not taken over`() = runBlocking {
        val row = addRow(scanned("a.jpg"))
        val taken = scanned("b.jpg")
        val other = addRow(taken, fileId = "other")
        assertNull(files().deleteFile(row))
        assertForgotten()
        assertEquals(other, row("other"))
    }

    @Test fun `a failed disk delete leaves the row on the file that is still there`() = runBlocking {
        val kept = scanned("locked/a.jpg")
        scanned("b.jpg")
        val row = addRow(kept)
        kept.parentFile!!.setWritable(false)
        try {
            files().deleteFile(row)
            fail("expected the delete to fail")
        } catch (_: Exception) {
        } finally {
            kept.parentFile!!.setWritable(true)
        }
        assertTrue(kept.exists())
        assertRowIsAt(kept)
    }

    @Test fun `a batch larger than one lookup keeps each file's own copy`() = runBlocking {
        val rows = (1..600).map { addRow(scanned("in/$it.jpg", "id$it"), "id$it") }
        val copy = scanned("copies/600.jpg", "id600")
        assertEquals(listOf(copy.absolutePath), files().deleteFiles(rows).map { it.uri })
        assertEquals(listOf("id600"), db.fileDao().getAllFiles().map { it.fileId })
        assertEquals(setOf("id600"), taggedIds())
    }

    // ====== folders ======

    @Test fun `deleting a folder moves the row to a copy outside it`() = runBlocking {
        val trip = folder("trip")
        addRow(scanned("trip/day1/a.jpg"))
        scanned("trip/b.jpg")
        val outside = scanned("tripx/c.jpg")

        assertEquals(listOf(outside.absolutePath), folders().deleteDirectory(trip).map { it.uri })

        assertRowIsAt(outside)
    }

    @Test fun `deleting a folder that holds every copy forgets the file`() = runBlocking {
        val trip = folder("trip")
        addRow(scanned("trip/a.jpg"))
        scanned("trip/day1/b.jpg")
        assertEquals(emptyList<FileEntity>(), folders().deleteDirectory(trip))
        assertForgotten()
    }

    @Test fun `deleting a file and the folder with its copy forgets the file`() = runBlocking {
        val trip = folder("trip")
        val row = addRow(scanned("a.jpg"))
        scanned("trip/b.jpg")
        files().deleteFiles(listOf(row))
        folders().deleteDirectory(trip)
        assertForgotten()
    }

    @Test fun `a partly deleted folder keeps the rows of what is left`() = runBlocking {
        val trip = folder("trip")
        val left = scanned("trip/locked/left.jpg", "left")
        addRow(left, "left")
        scanned("left-copy.jpg", "left")
        addRow(scanned("trip/a.jpg"))
        val copy = scanned("b.jpg")
        left.parentFile!!.setWritable(false)
        try {
            folders().deleteDirectory(trip)
            fail("expected a partial failure")
        } catch (_: Exception) {
        } finally {
            left.parentFile!!.setWritable(true)
        }
        assertRowIsAt(left, "left")
        assertRowIsAt(copy)
    }

    // ====== replace on move ======

    @Test fun `replacing a file keeps its tags on its other copy`() = runBlocking {
        val incoming = addRow(scanned("in/a.jpg", "incoming"), "incoming")
        addRow(scanned("dest/a.jpg"))
        val copy = scanned("other/b.jpg")
        val destination = File(root, "dest").absolutePath
        assertEquals(0, files().countTagsLostByReplacing(incoming, destination, "a.jpg"))

        files().replaceFile(incoming, destination, "a.jpg")

        assertRowIsAt(copy)
        assertEquals(File(destination, "a.jpg").absolutePath, row("incoming")!!.uri)
        assertEquals("incoming", File(destination, "a.jpg").readText())
    }

    // ====== cache keys ======

    @Test fun `cache keys split at the last dash and allow a negative time`() {
        fun parse(key: String) = FileCopyFinder.parseCacheKey(key).map { it.path to it.lastModified }
        assertEquals(listOf("/r/my-trip/a-1.jpg" to 5L), parse("/r/my-trip/a-1.jpg-5"))
        assertEquals(listOf("/r/a.jpg" to -5L, "/r/a.jpg-" to 5L), parse("/r/a.jpg--5"))
        assertEquals(emptyList<Pair<String, Long>>(), parse("/r/a.jpg"))
    }
}
