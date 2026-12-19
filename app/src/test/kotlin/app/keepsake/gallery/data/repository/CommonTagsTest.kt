package app.keepsake.gallery.data.repository

import app.keepsake.gallery.data.database.entity.FileTagLink
import app.keepsake.gallery.data.database.entity.TagEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class CommonTagsTest {

    private val beach = TagEntity(tagId = 1, tagName = "beach")
    private val summer = TagEntity(tagId = 2, tagName = "Summer")
    private val family = TagEntity(tagId = 3, tagName = "family")

    private fun links(vararg pairs: Pair<String, TagEntity>) = pairs.map { (fileId, tag) -> FileTagLink(fileId, tag) }

    @Test
    fun `one file gets all its tags, sorted by name ignoring case`() {
        val result = commonTagsOf(listOf("a"), links("a" to summer, "a" to beach, "a" to family))

        assertEquals(listOf("beach", "family", "Summer"), result.map { it.tagName })
    }

    @Test
    fun `several files get only the tags they all carry`() {
        val result = commonTagsOf(
            listOf("a", "b", "c"),
            links("a" to beach, "a" to summer, "b" to beach, "b" to summer, "b" to family, "c" to summer, "c" to beach)
        )

        assertEquals(listOf("beach", "Summer"), result.map { it.tagName })
    }

    @Test
    fun `a file without tags leaves nothing in common`() {
        val result = commonTagsOf(listOf("a", "b"), links("a" to beach))

        assertEquals(emptyList<TagEntity>(), result)
    }

    @Test
    fun `no files give no tags`() {
        assertEquals(emptyList<TagEntity>(), commonTagsOf(emptyList(), links("a" to beach)))
    }

    @Test
    fun `a repeated file id counts once`() {
        val result = commonTagsOf(listOf("a", "a", "b"), links("a" to beach, "b" to beach))

        assertEquals(listOf("beach"), result.map { it.tagName })
    }

    @Test
    fun `links of other files are ignored`() {
        val result = commonTagsOf(listOf("a"), links("a" to beach, "z" to family))

        assertEquals(listOf("beach"), result.map { it.tagName })
    }

    @Test
    fun `intersecting keeps the first list's order and drops what the second lacks`() {
        assertEquals(listOf(beach, family), intersectTags(listOf(beach, summer, family), listOf(family, beach)))
    }
}
