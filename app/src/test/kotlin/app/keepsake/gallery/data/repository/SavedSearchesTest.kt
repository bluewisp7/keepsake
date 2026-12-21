package app.keepsake.gallery.data.repository

import app.keepsake.gallery.testing.FakePreferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedSearchesTest {

    private fun search(id: String, name: String = id, include: List<String> = listOf("sunset")) =
        SavedSearch(id, name, include, listOf("blurry"), matchAll = true)

    @Test fun `encode then decode gives the same list`() {
        val list = listOf(search("a"), search("b", include = listOf("dog", "cat")).copy(matchAll = false))
        assertEquals(list, SavedSearches.decode(SavedSearches.encode(list)))
    }

    @Test fun `searches saved by release 0_4_0 with shrunk field names are read and rewritten`() {
        val shrunk = """[{"a":"1","b":"trip","c":["sunset"],"d":["blurry"],"e":true}]"""
        val expected = listOf(SavedSearch("1", "trip", listOf("sunset"), listOf("blurry"), matchAll = true))
        assertEquals(expected, SavedSearches.decode(shrunk))
        assertEquals(
            """[{"id":"1","name":"trip","includeTerms":["sunset"],"excludeTerms":["blurry"],"matchAll":true}]""",
            SavedSearches.encode(SavedSearches.decode(shrunk))
        )
    }

    @Test fun `missing, corrupt or foreign json gives an empty list`() {
        assertTrue(SavedSearches.decode(null).isEmpty())
        assertTrue(SavedSearches.decode("").isEmpty())
        assertTrue(SavedSearches.decode("{not json").isEmpty())
        assertTrue(SavedSearches.decode("""{"id":"a"}""").isEmpty())
        assertTrue(SavedSearches.decode("42").isEmpty())
        assertTrue(SavedSearches.decode("""["sunset","dog"]""").isEmpty())
    }

    @Test fun `entries without id, name or include terms are skipped, missing fields get defaults`() {
        val json = """[
            {"name":"no id","includeTerms":["a"]},
            {"id":"1","includeTerms":["a"]},
            {"id":"2","name":"nothing to include","includeTerms":[]},
            {"id":"3","name":" kept ","includeTerms":[" a ","",null,"a"]},
            null
        ]"""
        assertEquals(listOf(SavedSearch("3", "kept", listOf("a"), emptyList(), matchAll = false)), SavedSearches.decode(json))
    }

    @Test fun `adding appends, a same name replaces the query in place`() {
        val (added, result) = SavedSearches.add(listOf(search("a")), search("b"))
        assertEquals(SaveSearchResult.Saved, result)
        assertEquals(listOf("a", "b"), added.map { it.id })

        val (replaced, replacedResult) = SavedSearches.add(added, search("new", name = "A", include = listOf("dog")))
        assertEquals(SaveSearchResult.Replaced, replacedResult)
        assertEquals(listOf("a", "b"), replaced.map { it.id })
        assertEquals(listOf("dog"), replaced[0].includeTerms)
        assertEquals("A", replaced[0].name)
    }

    @Test fun `a full list refuses a new name but still replaces an existing one`() {
        val full = listOf(search("a"), search("b"))
        val (unchanged, result) = SavedSearches.add(full, search("c"), max = 2)
        assertEquals(SaveSearchResult.LimitReached, result)
        assertEquals(full, unchanged)
        assertEquals(SaveSearchResult.Replaced, SavedSearches.add(full, search("x", name = "b"), max = 2).second)
    }

    @Test fun `rename and delete touch only the given id, a blank name is ignored`() {
        val list = listOf(search("a"), search("b"))
        assertEquals(listOf("a", "renamed"), SavedSearches.rename(list, "b", " renamed ").map { it.name })
        assertEquals(list, SavedSearches.rename(list, "b", "  "))
        assertEquals(listOf("b"), SavedSearches.delete(list, "a").map { it.id })
    }

    @Test fun `a tag rename follows into include and exclude terms`() {
        val list = listOf(SavedSearch("a", "a", listOf("sunset", "beach"), listOf("blurry"), true))
        val renamed = SavedSearches.renameTerm(list, "blurry", "out of focus")
        assertEquals(listOf("out of focus"), renamed[0].excludeTerms)
        assertEquals(listOf("sunset", "beach"), renamed[0].includeTerms)
        // a rename onto a term already in the query does not list it twice
        assertEquals(listOf("sunset"), SavedSearches.renameTerm(list, "beach", "sunset")[0].includeTerms)
    }

    private val notLabel: (String) -> String = { "not $it" }

    @Test fun `the default name joins the terms and leaves hidden tags out`() {
        assertEquals("sunset, not blurry", SavedSearches.defaultName(listOf("sunset"), listOf("blurry"), notLabel))
        assertEquals("sunset", SavedSearches.defaultName(listOf("hidden_trip", "sunset"), listOf("Hidden"), notLabel))
        assertEquals("", SavedSearches.defaultName(listOf("hidden2"), emptyList(), notLabel))
    }

    @Test fun `the repository saves, renames, follows tag renames and deletes`() = runBlocking {
        val repository = SavedSearchRepository(FakePreferencesDataStore())
        assertEquals(SaveSearchResult.Saved, repository.save(" Evenings ", listOf("sunset"), listOf("blurry"), true))
        val saved = repository.savedSearches.first().single()
        assertEquals("Evenings", saved.name)

        repository.rename(saved.id, "Golden hour")
        repository.renameTerm("sunset", "dusk")
        val updated = repository.savedSearches.first().single()
        assertEquals("Golden hour", updated.name)
        assertEquals(listOf("dusk"), updated.includeTerms)

        repository.delete(saved.id)
        assertTrue(repository.savedSearches.first().isEmpty())
    }
}
