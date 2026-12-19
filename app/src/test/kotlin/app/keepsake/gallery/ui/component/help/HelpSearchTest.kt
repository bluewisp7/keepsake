package app.keepsake.gallery.ui.component.help

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import org.junit.Assert.assertEquals
import org.junit.Test

/** Help search over fake strings: word matching, accents, ranking. */
class HelpSearchTest {

    // fake "resources": ids are just keys into this map
    private val strings = mapOf(
        1 to "Hidden tags", 2 to "Keep files out of sight", 3 to "A tag named hidden hides its files.",
        11 to "Tag backups", 12 to "Save your tags to a file", 13 to "A PIN encrypts the backup.",
        21 to "Privacy and the lock", 22 to "What the lock protects", 23 to "The café screen hides tags in recents.",
    )
    private val resolve: (Int) -> String = { strings.getValue(it) }

    private fun topic(id: String, base: Int) = HelpTopic(
        id = id,
        titleRes = base,
        summaryRes = base + 1,
        icon = Icons.Filled.Info,
        category = HelpCategory.TAGS,
        blocks = listOf(HelpBlock.Paragraph(base + 2)),
    )

    private val hidden = topic("hidden", 1)
    private val backups = topic("backups", 11)
    private val privacy = topic("privacy", 21)
    private val topics = listOf(hidden, backups, privacy)

    private fun ids(query: String) = HelpSearch.filter(topics, query, resolve).map { it.id }

    @Test fun `blank query returns every topic in order`() {
        assertEquals(listOf("hidden", "backups", "privacy"), ids("   "))
    }

    @Test fun `matches body text, ignoring case`() {
        assertEquals(listOf("backups"), ids("ENCRYPTS"))
    }

    @Test fun `every word must match, in any order`() {
        assertEquals(listOf("backups"), ids("backup pin"))
        assertEquals(emptyList<String>(), ids("backup recents"))
    }

    @Test fun `accents are ignored on both sides`() {
        assertEquals(listOf("privacy"), ids("cafe"))
        assertEquals(listOf("privacy"), ids("Café"))
    }

    @Test fun `title matches rank before summary and body matches`() {
        // "tags": title of hidden and backups, body of privacy; "lock": title and summary of privacy only
        assertEquals(listOf("hidden", "backups", "privacy"), ids("tags"))
        // "file": summary of hidden ("files") and backups ("file"), nothing in a title
        assertEquals(listOf("hidden", "backups"), ids("file"))
        // "hides": body of hidden and privacy only; order kept
        assertEquals(listOf("hidden", "privacy"), ids("hides"))
        // "save" is in backups' summary, "backup" in its title: summary rank beats a privacy body hit
        assertEquals(listOf("backups"), ids("save"))
    }

    @Test fun `a title hit outranks an earlier topic's body hit`() {
        // "lock" is only in privacy; "encrypts" body-only in backups; combined query matches neither fully
        assertEquals(emptyList<String>(), ids("lock encrypts"))
        val reordered = HelpSearch.filter(listOf(backups, hidden), "hidden", resolve).map { it.id }
        assertEquals(listOf("hidden"), reordered)
        val ranked = HelpSearch.filter(listOf(privacy, backups), "tag", resolve).map { it.id }
        // backups has "tag" in its title, privacy only in its body
        assertEquals(listOf("backups", "privacy"), ranked)
    }

    @Test fun `a query word must start a word of the text`() {
        // "ides" is inside "hides" but starts no word
        assertEquals(emptyList<String>(), ids("ides"))
        assertEquals(listOf("hidden", "privacy"), ids("hid"))
    }

    @Test fun `punctuation in the query splits words like in the text`() {
        assertEquals(listOf("backups"), ids("pin, backup."))
    }

    @Test fun `normalize collapses whitespace and strips accents`() {
        assertEquals("cafe tags", HelpSearch.normalize("  Café \n Tags "))
    }
}
