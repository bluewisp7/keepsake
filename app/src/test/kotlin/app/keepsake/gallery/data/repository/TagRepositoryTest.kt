package app.keepsake.gallery.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.entity.FileEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** TagRepository against an in-memory Room: tag CRUD, links, merge, categories and search. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TagRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: TagRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repository = TagRepository(db.fileDao(), db.tagDao(), db.fileTagCrossRefDao(), db.tagGroupDao())
        runBlocking {
            db.fileDao().insertFiles(listOf("a", "b", "c", "d").map { id ->
                FileEntity(id, "/r/$id.jpg", "$id.jpg", "image/jpeg", "/r", "$id.jpg", 1, 1, 1)
            })
        }
    }

    @After fun tearDown() = db.close()

    private suspend fun tagId(name: String) = db.tagDao().getTagByName(name)!!.tagId

    private suspend fun links(): Set<Pair<String, String>> {
        val names = db.tagDao().getAllTags().first().associate { it.tagId to it.tagName }
        return db.fileTagCrossRefDao().getAllFileTagCrossRefs().first().map { it.fileId to names.getValue(it.tagId) }.toSet()
    }

    private suspend fun search(include: List<String>, exclude: List<String> = emptyList(), all: Boolean = true) =
        repository.searchFilesByTags(include, exclude, all).map { it.fileId }.toSet()

    // ====== tags and links ======

    @Test fun `adding a tag creates it once and links every file`() = runBlocking {
        repository.addTagToFile("a", "trip")
        repository.addTagToFile("b", "trip")
        repository.addTagToFile("a", "trip")
        assertEquals(1, db.tagDao().getAllTags().first().size)
        assertEquals(setOf("a" to "trip", "b" to "trip"), links())
    }

    @Test fun `a tag named like the hidden pattern is created hidden, and a rename recomputes it`() = runBlocking {
        repository.addTagToFile("a", "hidden_private")
        assertTrue(db.tagDao().getTagByName("hidden_private")!!.isHidden)
        repository.renameTag(tagId("hidden_private"), "private")
        assertFalse(db.tagDao().getTagByName("private")!!.isHidden)
    }

    @Test fun `removing a tag from a file keeps the tag and its other links`() = runBlocking {
        repository.addTagToFile("a", "trip")
        repository.addTagToFile("b", "trip")
        repository.removeTagFromFile("a", tagId("trip"))
        assertEquals(setOf("b" to "trip"), links())
    }

    @Test fun `adding tags to many files creates each tag once and keeps existing links`() = runBlocking {
        repository.addTagToFile("a", "trip")
        val trip = tagId("trip")
        repository.addTagsToFiles(listOf("a", "b", "b"), listOf("trip", "beach", "beach"))
        assertEquals(trip, tagId("trip"))
        assertEquals(2, db.tagDao().getAllTags().first().size)
        assertEquals(setOf("a" to "trip", "b" to "trip", "a" to "beach", "b" to "beach"), links())
    }

    @Test fun `a new tag from a bulk add is hidden by its name like a single one`() = runBlocking {
        repository.addTagsToFiles(listOf("a"), listOf("hidden_private", "trip"))
        assertTrue(db.tagDao().getTagByName("hidden_private")!!.isHidden)
        assertFalse(db.tagDao().getTagByName("trip")!!.isHidden)
    }

    @Test fun `a bulk add to no files creates no tag`() = runBlocking {
        repository.addTagsToFiles(emptyList(), listOf("trip"))
        assertNull(db.tagDao().getTagByName("trip"))
    }

    @Test fun `bulk add and remove work past one chunk and one statement's variables`() = runBlocking {
        val fileIds = (1..40_000).map { "file-$it" }
        repository.addTagsToFiles(fileIds, listOf("trip", "beach"))
        assertEquals(80_000, db.fileTagCrossRefDao().getCrossRefCount())
        repository.removeTagFromFiles(fileIds.drop(1), tagId("trip"))
        assertEquals(listOf("file-1"), db.fileTagCrossRefDao().getFileIdsByTagId(tagId("trip")))
        assertEquals(40_000, db.fileTagCrossRefDao().getFileIdsByTagId(tagId("beach")).size)
    }

    @Test fun `a bulk add that fails half way changes nothing`() = runBlocking {
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_on_c BEFORE INSERT ON file_tag_cross_ref WHEN NEW.fileId = 'c' " +
                "BEGIN SELECT RAISE(ABORT, 'boom'); END"
        )
        try {
            repository.addTagsToFiles(listOf("a", "b", "c"), listOf("trip"))
            fail("expected the insert to fail")
        } catch (_: android.database.sqlite.SQLiteException) {
        }
        assertNull(db.tagDao().getTagByName("trip"))
        assertEquals(emptySet<Pair<String, String>>(), links())
    }

    @Test fun `deleting a tag removes it and all its links`() = runBlocking {
        repository.addTagToFile("a", "trip")
        repository.addTagToFile("a", "beach")
        repository.deleteTagEntirely(db.tagDao().getTagByName("trip")!!)
        assertNull(db.tagDao().getTagByName("trip"))
        assertEquals(setOf("a" to "beach"), links())
    }

    @Test fun `merging moves every link to the target without duplicates and deletes the source`() = runBlocking {
        repository.addTagToFile("a", "holiday")
        repository.addTagToFile("b", "holiday")
        repository.addTagToFile("b", "trip")
        repository.mergeTags(listOf(tagId("holiday")), tagId("trip"))
        assertNull(db.tagDao().getTagByName("holiday"))
        assertEquals(setOf("a" to "trip", "b" to "trip"), links())
    }

    @Test fun `merging several tags keeps the target even when it is one of them`() = runBlocking {
        repository.addTagToFile("a", "holiday")
        repository.addTagToFile("b", "vacation")
        repository.addTagToFile("c", "trip")
        repository.mergeTags(listOf(tagId("holiday"), tagId("trip"), tagId("vacation")), tagId("trip"))
        assertEquals(listOf("trip"), db.tagDao().getAllTags().first().map { it.tagName })
        assertEquals(setOf("a" to "trip", "b" to "trip", "c" to "trip"), links())
    }

    @Test fun `a merge that fails halfway changes nothing`() = runBlocking {
        repository.addTagToFile("a", "holiday")
        repository.addTagToFile("b", "vacation")
        repository.addTagToFile("c", "trip")
        val before = links()
        // the first tag merges, then deleting the second one fails
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_merge BEFORE DELETE ON tags WHEN OLD.tagName = 'vacation' " +
                "BEGIN SELECT RAISE(ABORT, 'boom'); END"
        )
        try {
            repository.mergeTags(listOf(tagId("holiday"), tagId("vacation")), tagId("trip"))
            fail("expected the merge to fail")
        } catch (_: android.database.SQLException) {
        }
        assertEquals(before, links())
        assertEquals(setOf("holiday", "vacation", "trip"), db.tagDao().getAllTags().first().map { it.tagName }.toSet())
    }

    @Test fun `merging into a tag that is gone deletes nothing`() = runBlocking {
        repository.getOrCreateCategoryTag("unused")
        try {
            repository.mergeTags(listOf(tagId("unused")), 999)
            fail("expected a refusal")
        } catch (_: IllegalArgumentException) {
        }
        assertEquals(1, db.tagDao().getAllTags().first().size)
    }

    // ====== categories ======

    @Test fun `a category name that exists is promoted, not duplicated`() = runBlocking {
        repository.addTagToFile("a", "animals")
        val category = repository.getOrCreateCategoryTag("animals")
        assertTrue(category.isCategory)
        assertEquals(1, db.tagDao().getAllTags().first().size)
        assertTrue(db.tagDao().getTagByName("animals")!!.isCategory)
    }

    @Test fun `a tag cannot join itself or create a category cycle`() = runBlocking {
        val animals = repository.getOrCreateCategoryTag("animals").tagId
        val pets = repository.getOrCreateCategoryTag("pets").tagId
        repository.addTagToCategory(animals, pets)
        try {
            repository.addTagToCategory(animals, animals)
            fail("expected a self-membership refusal")
        } catch (_: IllegalArgumentException) {
        }
        try {
            repository.addTagToCategory(pets, animals)
            fail("expected a cycle refusal")
        } catch (_: IllegalArgumentException) {
        }
        assertEquals(listOf(pets), db.tagGroupDao().getMemberTagIds(animals))
        assertEquals(emptyList<Long>(), db.tagGroupDao().getMemberTagIds(pets))
    }

    // ====== search ======

    @Test fun `search combines terms with and or or, and subtracts excluded terms`() = runBlocking {
        repository.addTagToFile("a", "trip")
        repository.addTagToFile("a", "beach")
        repository.addTagToFile("b", "trip")
        repository.addTagToFile("c", "beach")
        assertEquals(setOf("a"), search(listOf("trip", "beach"), all = true))
        assertEquals(setOf("a", "b", "c"), search(listOf("trip", "beach"), all = false))
        assertEquals(setOf("b"), search(listOf("trip"), exclude = listOf("beach")))
        assertEquals(emptySet<String>(), search(listOf("trip", "unknown"), all = true))
        assertEquals(setOf("a", "b"), search(listOf("trip", "unknown"), all = false))
        assertEquals(emptySet<String>(), search(emptyList()))
    }

    @Test fun `a category term matches its nested members`() = runBlocking {
        repository.addTagToFile("a", "dogs")
        repository.addTagToFile("b", "cats")
        repository.addTagToFile("c", "trip")
        val animals = repository.getOrCreateCategoryTag("animals").tagId
        val pets = repository.getOrCreateCategoryTag("pets").tagId
        repository.addTagToCategory(animals, pets)
        repository.addTagToCategory(pets, tagId("dogs"))
        repository.addTagToCategory(animals, tagId("cats"))
        assertEquals(setOf("a", "b"), search(listOf("animals")))
        assertEquals(setOf("b"), search(listOf("animals"), exclude = listOf("pets")))
    }

    @Test fun `files with a hidden tag stay out unless that tag is searched for`() = runBlocking {
        repository.addTagToFile("a", "trip")
        repository.addTagToFile("b", "trip")
        repository.addTagToFile("b", "hidden")
        assertEquals(setOf("a"), search(listOf("trip")))
        assertEquals(setOf("b"), search(listOf("trip", "hidden"), all = true))
        assertEquals(setOf("b"), search(listOf("hidden")))
    }
}
