package app.keepsake.gallery.ui.component.whatsNew

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.help.HelpBlock
import app.keepsake.gallery.ui.component.help.HelpTopics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReleaseNotesTest {

    @Test fun `entries are grouped under the title above them`() {
        assertEquals(
            listOf(ReleaseNotesGroup("New", listOf("one", "two")), ReleaseNotesGroup("Fixed", listOf("three"))),
            parseReleaseNotes("New\n• one\n• two\n\nFixed\n•three")
        )
    }

    @Test fun `entries without a title are kept and empty groups dropped`() {
        assertEquals(listOf(ReleaseNotesGroup(null, listOf("one"))), parseReleaseNotes("• one\nBetter\n"))
        assertTrue(parseReleaseNotes("").isEmpty())
    }

    @Test fun `every version in the changelog uses the known group titles`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val known = listOf(R.string.release_group_new, R.string.release_group_better, R.string.release_group_fixed)
            .map(context::getString)
        val releases = HelpTopics.byId("changelog")!!.blocks.filterIsInstance<HelpBlock.Release>()
        assertTrue(releases.isNotEmpty())
        releases.forEach { release ->
            val titles = parseReleaseNotes(context.getString(release.notesRes)).map { it.title }
            assertTrue("${release.versionName}: $titles", titles.isNotEmpty() && known.containsAll(titles))
        }
    }
}
