package app.keepsake.gallery.data.repository

import android.content.ContentResolver
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagEntity
import com.google.gson.JsonSyntaxException
import io.mockk.every
import io.mockk.mockk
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

/** TagRepository against an in-memory Room: tag CRUD, links, merge, categories, search and restore failures. */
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
        repository.mergeTags(tagId("holiday"), tagId("trip"))
        assertNull(db.tagDao().getTagByName("holiday"))
        assertEquals(setOf("a" to "trip", "b" to "trip"), links())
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

    // ====== restore ======

    private val treeUri = "content://com.android.externalstorage.documents/tree/primary%3ABackups"

    private fun contextServing(files: Map<String, String?>): Context {
        val resolver = mockk<ContentResolver>()
        every { resolver.openInputStream(any()) } answers {
            val path = firstArg<android.net.Uri>().toString()
            files.entries.firstOrNull { path.endsWith(it.key) }?.value?.byteInputStream()
        }
        return mockk<Context> { every { contentResolver } returns resolver }
    }

    private suspend fun seedTags() {
        repository.addTagToFile("a", "trip")
        repository.addTagToFile("b", "beach")
    }

    @Test fun `restore without a backup folder returns false and touches nothing`() = runBlocking {
        seedTags()
        assertFalse(repository.restoreTagsAndCrossRefs(contextServing(emptyMap()), null))
        assertEquals(setOf("a" to "trip", "b" to "beach"), links())
    }

    @Test fun `restore with missing files returns false and touches nothing`() = runBlocking {
        seedTags()
        assertFalse(repository.restoreTagsAndCrossRefs(contextServing(emptyMap()), treeUri))
        assertEquals(setOf("a" to "trip", "b" to "beach"), links())
    }

    @Test fun `a corrupt backup throws before anything is cleared`() = runBlocking {
        seedTags()
        val context = contextServing(mapOf("tags_backup.json" to "not json", "cross_refs_backup.json" to "[]"))
        try {
            repository.restoreTagsAndCrossRefs(context, treeUri)
            fail("expected a JsonSyntaxException")
        } catch (_: JsonSyntaxException) {
        }
        assertEquals(setOf("a" to "trip", "b" to "beach"), links())
    }

    @Test fun `a valid backup replaces tags and links with the backed-up ones`() = runBlocking {
        seedTags()
        val gson = com.google.gson.Gson()
        val context = contextServing(
            mapOf(
                "tags_backup.json" to gson.toJson(listOf(TagEntity(tagId = 40, tagName = "restored"))),
                "cross_refs_backup.json" to gson.toJson(listOf(FileTagCrossRef("c", 40), FileTagCrossRef("d", 40)))
            )
        )
        assertTrue(repository.restoreTagsAndCrossRefs(context, treeUri))
        assertEquals(setOf("c" to "restored", "d" to "restored"), links())
        assertEquals(40L, tagId("restored"))
    }

    @Test fun `backup without a backup folder returns false`() = runBlocking {
        assertFalse(repository.backupTagsAndCrossRefs(contextServing(emptyMap()), null))
    }
}
