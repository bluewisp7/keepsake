package app.keepsake.gallery.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TagRepositoryCommonTagsTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: TagRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repository = TagRepository(db.fileDao(), db.tagDao(), db.fileTagCrossRefDao(), db.tagGroupDao())
    }

    @After fun tearDown() = db.close()

    private suspend fun tag(name: String, isHidden: Boolean = false): Long =
        db.tagDao().insertTag(TagEntity(tagName = name, isHidden = isHidden))

    private suspend fun link(tagId: Long, vararg fileIds: String) =
        db.fileTagCrossRefDao().insertFileTagCrossRefs(fileIds.map { FileTagCrossRef(it, tagId) })

    @Test fun `lists the tags all files share, without hidden ones`() = runBlocking {
        val beach = tag("beach")
        val family = tag("family")
        val secret = tag("secret", isHidden = true)
        link(beach, "a", "b")
        link(family, "a")
        link(secret, "a", "b")

        assertEquals(listOf("beach", "family"), repository.getVisibleTagsCommonToFiles(listOf("a")).map { it.tagName })
        assertEquals(listOf("beach"), repository.getVisibleTagsCommonToFiles(listOf("a", "b")).map { it.tagName })
        assertEquals(emptyList<String>(), repository.getVisibleTagsCommonToFiles(listOf("a", "untagged")).map { it.tagName })
        assertEquals(emptyList<String>(), repository.getVisibleTagsCommonToFiles(emptyList()).map { it.tagName })
    }

    @Test fun `a selection larger than one query chunk is covered in full`() = runBlocking {
        val everywhere = tag("everywhere")
        val allButLast = tag("all but last")
        val fileIds = (0 until 1200).map { "file$it" }
        link(everywhere, *fileIds.toTypedArray())
        link(allButLast, *fileIds.dropLast(1).toTypedArray())

        assertEquals(listOf("everywhere"), repository.getVisibleTagsCommonToFiles(fileIds).map { it.tagName })
    }
}
