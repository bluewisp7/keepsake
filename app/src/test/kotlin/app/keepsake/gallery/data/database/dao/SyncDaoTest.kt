package app.keepsake.gallery.data.database.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.repository.sync.SyncPlan
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncDaoTest {

    private lateinit var db: AppDatabase

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() = db.close()

    private fun file(id: String, parent: String, name: String, mtime: Long = 1) = FileEntity(
        fileId = id, uri = "$parent/$name", name = name, mimeType = "image/jpg", parentUri = parent,
        relativePath = "$parent/$name".removePrefix("/r/"), createdTime = mtime, modifiedTime = mtime, size = 10
    )

    private fun plan(
        inserts: List<FileEntity> = emptyList(), moves: List<FileEntity> = emptyList(),
        updates: List<FileEntity> = emptyList(), removed: List<String> = emptyList(),
        dirs: List<DirectoryEntity> = emptyList()
    ) = SyncPlan(inserts, moves, updates, removed, dirs, emptyList(), 0, false)

    private fun dir(uri: String) = DirectoryEntity(uri, uri.substringAfterLast('/'), uri.substringBeforeLast('/'), 1, 1, 0)

    @Test fun `apply keeps tag links, moves rows in place and replaces directories`() = runBlocking {
        val tagId = db.tagDao().insertTag(TagEntity(tagName = "t"))
        db.fileDao().insertFiles(listOf(file("a", "/r/x", "a.jpg"), file("b", "/r/x", "b.jpg"), file("c", "/r/x", "c.jpg")))
        db.fileTagCrossRefDao().insertFileTagCrossRefs(listOf("a", "b", "c").map { FileTagCrossRef(it, tagId) })
        db.directoryDao().insertDirectories(listOf(dir("/r/old")))

        db.syncDao().applySync(
            plan(
                inserts = listOf(file("d", "/r/y", "d.jpg")),
                moves = listOf(file("a", "/r/y", "a2.jpg")),
                updates = listOf(file("c", "/r/x", "c.jpg", mtime = 9)),
                removed = listOf("b"),
                dirs = listOf(dir("/r/x"), dir("/r/y"))
            )
        )

        val rows = db.fileDao().getAllFiles().associateBy { it.fileId }
        assertEquals(setOf("a", "c", "d"), rows.keys)
        assertEquals("/r/y/a2.jpg", rows.getValue("a").uri)
        assertEquals(9L, rows.getValue("c").modifiedTime)
        // tag links survive for every file, including the removed one (same as a rebuild)
        assertEquals(setOf("a", "b", "c"), db.fileTagCrossRefDao().getAllFileTagCrossRefs().first().map { it.fileId }.toSet())
        assertEquals(setOf("/r/x", "/r/y"), db.directoryDao().getAllDirectories().map { it.uri }.toSet())
    }

    @Test fun `delete runs before move so a row can take over a removed rows path`() = runBlocking {
        db.fileDao().insertFiles(listOf(file("a", "/r", "a.jpg"), file("b", "/r", "b.jpg")))
        // a's content now sits at b's old path; b's old row is replaced content
        db.syncDao().applySync(plan(moves = listOf(file("a", "/r", "b.jpg", mtime = 2)), removed = listOf("b")))
        val rows = db.fileDao().getAllFiles()
        assertEquals(listOf("a"), rows.map { it.fileId })
        assertEquals("/r/b.jpg", rows.single().uri)
    }

    @Test fun `a failing plan rolls back everything`() = runBlocking {
        db.fileDao().insertFiles(listOf(file("a", "/r", "a.jpg"), file("b", "/r", "b.jpg"), file("x", "/r", "x.jpg")))
        db.directoryDao().insertDirectories(listOf(dir("/r/keep")))
        try {
            // removal of x succeeds first, then moving a onto b's live path violates the unique index
            db.syncDao().applySync(
                plan(moves = listOf(file("a", "/r", "b.jpg")), removed = listOf("x"), dirs = listOf(dir("/r/new")))
            )
            fail("expected a constraint failure")
        } catch (e: Exception) {
            // expected
        }
        assertEquals(setOf("a", "b", "x"), db.fileDao().getAllFiles().map { it.fileId }.toSet())
        assertEquals("/r/a.jpg", db.fileDao().getAllFiles().first { it.fileId == "a" }.uri)
        assertTrue(db.directoryDao().getAllDirectories().map { it.uri } == listOf("/r/keep"))
    }
}
