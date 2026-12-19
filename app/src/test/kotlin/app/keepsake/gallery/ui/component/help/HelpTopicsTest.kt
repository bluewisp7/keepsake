package app.keepsake.gallery.ui.component.help

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The real topic list against the real string resources. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HelpTopicsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val topics = HelpTopics.all

    @Test fun `topic ids are unique, non-blank and route-safe`() {
        val ids = topics.map { it.id }
        assertEquals("duplicate ids in $ids", ids.size, ids.toSet().size)
        ids.forEach { assertTrue("bad id '$it'", it.matches(Regex("[a-z0-9-]+"))) }
    }

    @Test fun `every topic has blocks and every step list has steps`() {
        topics.forEach { topic ->
            assertTrue("${topic.id} has no blocks", topic.blocks.isNotEmpty())
            topic.blocks.filterIsInstance<HelpBlock.Steps>().forEach {
                assertTrue("${topic.id} has an empty step list", it.stepRes.isNotEmpty())
            }
        }
    }

    @Test fun `every text of every topic resolves to a non-blank string`() {
        topics.forEach { topic ->
            topic.textResources.forEach { res ->
                assertTrue("${topic.id}: blank string $res", context.getString(res).isNotBlank())
            }
        }
    }

    @Test fun `every category has a topic and byId finds each one`() {
        HelpCategory.entries.forEach { category ->
            assertTrue("$category is empty", topics.any { it.category == category })
        }
        topics.forEach { assertNotNull(HelpTopics.byId(it.id)) }
        assertEquals(null, HelpTopics.byId("no-such-topic"))
    }

    @Test fun `search finds topics by words from their pages`() {
        val ids = { query: String -> HelpSearch.filter(topics, query, context::getString).map { it.id } }
        assertEquals("content-fingerprint", ids("fingerprint").first())
        assertTrue(ids("megabyte").contains("content-fingerprint"))
        assertTrue(ids("keep both").contains("moving-files"))
        assertTrue(ids("pin").containsAll(listOf("tag-backups", "privacy-lock")))
        assertTrue(ids("zzzz-nothing").isEmpty())
    }
}
