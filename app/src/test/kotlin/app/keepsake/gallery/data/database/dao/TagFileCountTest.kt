package app.keepsake.gallery.data.database.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.repository.sync.SyncPlan
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tag links outlive their file's row on purpose; the counts must only see files in the library. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TagFileCountTest {

    private lateinit var db: AppDatabase
    private var beach = 0L
    private var trip = 0L

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        beach = db.tagDao().insertTag(TagEntity(tagName = "beach"))
        trip = db.tagDao().insertTag(TagEntity(tagName = "trip"))
        db.tagDao().insertTag(TagEntity(tagName = "never used"))
        db.fileDao().insertFiles(listOf(file("a"), file("b"), file("c")))
        db.fileTagCrossRefDao().insertFileTagCrossRefs(
            listOf(FileTagCrossRef("a", beach), FileTagCrossRef("b", beach), FileTagCrossRef("c", trip))
        )
    }

    @After fun tearDown() = db.close()

    private fun file(id: String) = FileEntity(id, "/r/$id.jpg", "$id.jpg", "image/jpg", "/r", "$id.jpg", 1, 1, 1)

    private suspend fun sync(inserts: List<FileEntity> = emptyList(), removed: List<String> = emptyList()) =
        db.syncDao().applySync(SyncPlan(inserts, emptyList(), emptyList(), removed, emptyList(), emptyList(), 0, false))

    private suspend fun counts() = db.fileTagCrossRefDao().getFileCountPerTag().first().associate { it.tagId to it.fileCount }
    private suspend fun absentCounts() =
        db.fileTagCrossRefDao().getFileCountPerTag().first().associate { it.tagId to it.absentFileCount }
    private suspend fun mostUsed() = db.tagDao().getMostUsedVisibleTags(10).first().map { it.tagName }
    private suspend fun linkCount() = db.fileTagCrossRefDao().getCrossRefCount()

    @Test fun `the count drops with a file's row, its link stays, and both are back with the file`() = runBlocking {
        assertEquals(mapOf(beach to 2, trip to 1), counts())
        assertEquals(listOf("beach", "trip"), mostUsed())

        sync(removed = listOf("a", "b"))
        // linked but out of reach is 0, never linked is absent
        assertEquals(mapOf(beach to 0, trip to 1), counts())
        assertEquals(mapOf(beach to 2, trip to 0), absentCounts())
        assertEquals(listOf("trip"), mostUsed())
        assertEquals(3, linkCount())
        assertEquals(listOf("beach", "never used", "trip"), db.tagDao().getAllTags().first().map { it.tagName }.sorted())

        sync(inserts = listOf(file("a"), file("b")))
        assertEquals(mapOf(beach to 2, trip to 1), counts())
        assertEquals(listOf("beach", "trip"), mostUsed())
    }

    @Test fun `a running flow follows changes to the files alone`() = runBlocking {
        val seen = Channel<Int?>(Channel.UNLIMITED)
        val collecting = launch {
            db.fileTagCrossRefDao().getFileCountPerTag().collect { counts -> seen.send(counts.find { it.tagId == beach }?.fileCount) }
        }
        suspend fun awaitCount(expected: Int) = withTimeout(10_000) { while (seen.receive() != expected) Unit }
        awaitCount(2)
        sync(removed = listOf("a"))
        awaitCount(1)
        sync(inserts = listOf(file("a")))
        awaitCount(2)
        collecting.cancel()
    }
}
