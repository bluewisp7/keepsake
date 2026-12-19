package app.keepsake.gallery.data.database.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.backup.TagBackupData
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.database.entity.TagGroupCrossRef
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** replaceAll is one transaction: it replaces all three tables or, on any failure, none. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TagBackupDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: TagBackupDao

    private val original = TagBackupData(
        tags = listOf(TagEntity(1, "trip"), TagEntity(2, "places", isCategory = true)),
        fileTagCrossRefs = listOf(FileTagCrossRef("a", 1)),
        tagGroupCrossRefs = listOf(TagGroupCrossRef(2, 1)),
    )

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        dao = db.tagBackupDao()
        runBlocking { dao.replaceAll(original) }
    }

    @After fun tearDown() = db.close()

    private fun sorted(data: TagBackupData) = TagBackupData(
        data.tags.sortedBy { it.tagId },
        data.fileTagCrossRefs.sortedWith(compareBy({ it.fileId }, { it.tagId })),
        data.tagGroupCrossRefs.sortedWith(compareBy({ it.categoryTagId }, { it.memberTagId })),
    )

    @Test fun `snapshot reads all three tables`() = runBlocking {
        assertEquals(sorted(original), sorted(dao.snapshot()))
    }

    @Test fun `replaceAll swaps everything, ids kept`() = runBlocking {
        val replacement = TagBackupData(
            tags = listOf(TagEntity(40, "beach"), TagEntity(41, "sea"), TagEntity(42, "holiday", isCategory = true)),
            fileTagCrossRefs = listOf(FileTagCrossRef("b", 40), FileTagCrossRef("c", 41)),
            tagGroupCrossRefs = listOf(TagGroupCrossRef(42, 40), TagGroupCrossRef(42, 41)),
        )
        dao.replaceAll(replacement)
        assertEquals(sorted(replacement), sorted(dao.snapshot()))
    }

    @Test fun `a link to a missing tag rolls everything back`() = runBlocking {
        val broken = TagBackupData(listOf(TagEntity(40, "beach")), listOf(FileTagCrossRef("b", 99)), emptyList())
        try {
            dao.replaceAll(broken)
            fail("expected a constraint failure")
        } catch (_: android.database.sqlite.SQLiteConstraintException) {
        }
        assertEquals(sorted(original), sorted(dao.snapshot()))
    }

    @Test fun `a duplicate tag id rolls everything back`() = runBlocking {
        val broken = TagBackupData(listOf(TagEntity(40, "beach"), TagEntity(40, "sea")), emptyList(), emptyList())
        try {
            dao.replaceAll(broken)
            fail("expected a constraint failure")
        } catch (_: android.database.sqlite.SQLiteConstraintException) {
        }
        assertEquals(sorted(original), sorted(dao.snapshot()))
    }

    @Test fun `a group to a missing tag rolls everything back`() = runBlocking {
        val broken = TagBackupData(listOf(TagEntity(40, "beach")), emptyList(), listOf(TagGroupCrossRef(40, 77)))
        try {
            dao.replaceAll(broken)
            fail("expected a constraint failure")
        } catch (_: android.database.sqlite.SQLiteConstraintException) {
        }
        assertEquals(sorted(original), sorted(dao.snapshot()))
    }
}
