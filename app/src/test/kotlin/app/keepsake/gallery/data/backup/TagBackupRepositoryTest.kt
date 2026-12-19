package app.keepsake.gallery.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.repository.TagRepository
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Backup bytes → restore against an in-memory Room: groups come back, and a wrong PIN, a
 * damaged file or an unknown format never reach the database.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TagBackupRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var tags: TagRepository
    private lateinit var backups: TagBackupRepository
    private val now = Instant.parse("2026-12-19T10:30:00Z")

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        tags = TagRepository(db.fileDao(), db.tagDao(), db.fileTagCrossRefDao(), db.tagGroupDao())
        backups = TagBackupRepository(context, db.tagBackupDao())
        runBlocking {
            db.fileDao().insertFiles(listOf("a", "b", "c").map { id ->
                FileEntity(id, "/r/$id.jpg", "$id.jpg", "image/jpeg", "/r", "$id.jpg", 1, 1, 1)
            })
            tags.addTagToFile("a", "beach")
            tags.addTagToFile("b", "mountains")
            tags.addTagToFile("c", "hidden_private")
            val places = tags.getOrCreateCategoryTag("places")
            tags.addTagToCategory(places.tagId, db.tagDao().getTagByName("beach")!!.tagId)
            tags.addTagToCategory(places.tagId, db.tagDao().getTagByName("mountains")!!.tagId)
        }
    }

    @After fun tearDown() = db.close()

    private suspend fun state() = db.tagBackupDao().snapshot().let { data ->
        Triple(
            data.tags.map { Triple(it.tagName, it.isHidden, it.isCategory) }.toSet(),
            data.fileTagCrossRefs.toSet(),
            data.tagGroupCrossRefs.toSet()
        )
    }

    private suspend fun wipeAndRetag() {
        db.tagBackupDao().replaceAll(TagBackupData(emptyList(), emptyList(), emptyList()))
        tags.addTagToFile("a", "something else")
    }

    private suspend fun restoreFrom(bytes: ByteArray, pin: String?) =
        backups.restore(backups.decodeBackup(bytes, pin?.toCharArray()))

    private suspend inline fun <reified T : TagBackupException> assertRestoreFails(bytes: ByteArray, pin: String?) {
        val before = state()
        try {
            restoreFrom(bytes, pin)
            fail("expected ${T::class.simpleName}")
        } catch (e: TagBackupException) {
            if (e !is T) throw e
        }
        assertEquals(before, state())
    }

    @Test fun `a plain backup restores tags, links, flags and groups`() = runBlocking {
        val original = state()
        val bytes = backups.encodeCurrentTags(now, pin = null)
        wipeAndRetag()
        restoreFrom(bytes, null)
        assertEquals(original, state())
        val places = db.tagDao().getTagByName("places")!!
        assertEquals(setOf("beach", "mountains"), tags.getCategoryMembers(places.tagId).first().map { it.tagName }.toSet())
    }

    @Test fun `a PIN backup restores with its PIN`() = runBlocking {
        val original = state()
        val bytes = backups.encodeCurrentTags(now, "8642".toCharArray())
        assertTrue(TagBackupCrypto.isEncrypted(bytes))
        wipeAndRetag()
        restoreFrom(bytes, "8642")
        assertEquals(original, state())
    }

    @Test fun `a wrong PIN changes nothing`() = runBlocking {
        val bytes = backups.encodeCurrentTags(now, "8642".toCharArray())
        wipeAndRetag()
        assertRestoreFails<TagBackupException.WrongPin>(bytes, "8643")
    }

    @Test fun `a PIN backup without a PIN asks for one and changes nothing`() = runBlocking {
        val bytes = backups.encodeCurrentTags(now, "8642".toCharArray())
        wipeAndRetag()
        assertRestoreFails<TagBackupException.PinRequired>(bytes, null)
    }

    @Test fun `a tampered PIN backup changes nothing`() = runBlocking {
        val bytes = backups.encodeCurrentTags(now, "8642".toCharArray())
        bytes[bytes.size / 2] = (bytes[bytes.size / 2].toInt() xor 0x40).toByte()
        wipeAndRetag()
        assertRestoreFails<TagBackupException.WrongPin>(bytes, "8642")
    }

    @Test fun `a truncated plain backup changes nothing`() = runBlocking {
        val bytes = backups.encodeCurrentTags(now, pin = null)
        wipeAndRetag()
        assertRestoreFails<TagBackupException.NotABackup>(bytes.copyOf(bytes.size - 5), null)
    }

    @Test fun `an old two-file backup restores its tags and links, without groups`() = runBlocking {
        val gson = com.google.gson.Gson()
        val snapshot = db.tagBackupDao().snapshot()
        val legacy = TagBackupFormat.decodeLegacy(gson.toJson(snapshot.tags), gson.toJson(snapshot.fileTagCrossRefs))
        wipeAndRetag()
        backups.restore(legacy)
        val restored = db.tagBackupDao().snapshot()
        assertEquals(snapshot.tags.toSet(), restored.tags.toSet())
        assertEquals(snapshot.fileTagCrossRefs.toSet(), restored.fileTagCrossRefs.toSet())
        assertTrue(restored.tagGroupCrossRefs.isEmpty())
    }
}
