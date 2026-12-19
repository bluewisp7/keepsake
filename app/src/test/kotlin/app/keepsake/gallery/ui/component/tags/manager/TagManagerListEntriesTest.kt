package app.keepsake.gallery.ui.component.tags.manager

import app.keepsake.gallery.data.database.entity.TagEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TagManagerListEntriesTest {

    private fun tag(id: Long, name: String, isCategory: Boolean = false) =
        TagEntity(tagId = id, tagName = name, isCategory = isCategory)

    private fun describe(entries: List<TagManagerListEntry>): List<String> = entries.map {
        when (it) {
            is TagManagerListEntry.Header -> "header ${it.section}"
            is TagManagerListEntry.Row -> "${it.tag.tagName} ${it.position}"
        }
    }

    @Test
    fun `groups come first under headers, each section keeping the sorted order`() {
        val sorted = listOf(tag(1, "zoo"), tag(2, "trips", isCategory = true), tag(3, "beach"), tag(4, "family", isCategory = true), tag(5, "cats"))

        assertEquals(
            listOf(
                "header GROUPS", "trips FIRST", "family LAST",
                "header TAGS", "zoo FIRST", "beach MIDDLE", "cats LAST"
            ),
            describe(buildTagManagerEntries(sorted))
        )
    }

    @Test
    fun `one kind only gives one card without a header`() {
        assertEquals(
            listOf("a FIRST", "b MIDDLE", "c LAST"),
            describe(buildTagManagerEntries(listOf(tag(1, "a"), tag(2, "b"), tag(3, "c"))))
        )
        assertEquals(listOf("g ONLY"), describe(buildTagManagerEntries(listOf(tag(1, "g", isCategory = true)))))
    }

    @Test
    fun `no tags give no entries`() {
        assertTrue(buildTagManagerEntries(emptyList()).isEmpty())
    }

    @Test
    fun `keys are stable and distinct`() {
        val entries = buildTagManagerEntries(listOf(tag(7, "a"), tag(8, "g", isCategory = true)))

        assertEquals(entries.size, entries.map { it.key }.toSet().size)
        assertEquals(7L, (entries.last() as TagManagerListEntry.Row).key)
    }

    @Test
    fun `a range skips headers and works in either direction`() {
        val entries = buildTagManagerEntries(
            listOf(tag(1, "g1", isCategory = true), tag(2, "g2", isCategory = true), tag(3, "t1"), tag(4, "t2"))
        )
        // indices: 0 header, 1 g1, 2 g2, 3 header, 4 t1, 5 t2

        assertEquals(listOf(2L, 3L), entries.tagIdsBetween(2, 4))
        assertEquals(listOf(2L, 3L), entries.tagIdsBetween(4, 2))
        assertEquals(listOf(1L, 2L, 3L, 4L), entries.tagIdsBetween(-3, 99))
    }

    @Test
    fun `a badge colour depends only on the name, ignoring case`() {
        val index = tagBadgeColorIndex("Holiday", 3)

        assertEquals(index, tagBadgeColorIndex("holiday", 3))
        assertTrue(index in 0..2)
        assertTrue((0 until 200).map { tagBadgeColorIndex("tag$it", 3) }.toSet().size == 3)
    }
}
