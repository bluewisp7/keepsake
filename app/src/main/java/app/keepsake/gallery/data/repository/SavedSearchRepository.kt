package app.keepsake.gallery.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.dataOrDefaults
import app.keepsake.gallery.utils.editOrLog
import app.keepsake.gallery.utils.matchesHiddenPattern
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Project: Keepsake
 *
 * Saved tag searches: a named tag query the Menu offers as a one-tap shortcut into tag search.
 * Kept in DataStore as a small JSON list, not in Room, so they need no schema change. The terms are
 * tag (or category) names, exactly what TagRepository.searchFilesByTags takes; a term whose tag was
 * deleted simply matches nothing, as it would when typed.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** One saved query; [matchAll] is the search screen's AND mode, false its OR mode. */
data class SavedSearch(
    val id: String,
    val name: String,
    val includeTerms: List<String>,
    val excludeTerms: List<String>,
    val matchAll: Boolean,
)

/** Outcome of saving a search under a name. */
sealed class SaveSearchResult {
    data object Saved : SaveSearchResult()
    /** A search with the same name (case ignored) existed; its query was replaced. */
    data object Replaced : SaveSearchResult()
    /** The list is full ([SavedSearches.MAX_SAVED_SEARCHES]); nothing was saved. */
    data object LimitReached : SaveSearchResult()
}

/** Pure list logic and JSON (de)serialisation, kept apart from DataStore so it can be unit-tested. */
object SavedSearches {

    const val MAX_SAVED_SEARCHES = 20

    // The JSON is read and written by hand, not through Gson reflection: R8 renames the fields of our
    // own classes and drops classes only Gson creates, which made release builds crash on a saved search.
    private const val KEY_ID = "id"
    private const val KEY_NAME = "name"
    private const val KEY_INCLUDE = "includeTerms"
    private const val KEY_EXCLUDE = "excludeTerms"
    private const val KEY_MATCH_ALL = "matchAll"

    /** The names R8 gave the fields in release 0.4.0; searches saved with it are still stored that way. */
    private val shrunkKeys =
        mapOf(KEY_ID to "a", KEY_NAME to "b", KEY_INCLUDE to "c", KEY_EXCLUDE to "d", KEY_MATCH_ALL to "e")

    /** Corrupt, old or foreign JSON gives an empty list (or skips the bad entries), never a crash. */
    fun decode(json: String?): List<SavedSearch> {
        if (json.isNullOrBlank()) return emptyList()
        val stored = try {
            JsonParser.parseString(json) as? JsonArray
        } catch (_: JsonParseException) {
            null
        }
        return (stored?.asList() ?: emptyList()).mapNotNull { (it as? JsonObject)?.let(::decodeSearch) }
            .distinctBy { it.id }.take(MAX_SAVED_SEARCHES)
    }

    private fun decodeSearch(entry: JsonObject): SavedSearch? {
        fun field(key: String): JsonElement? = entry.get(key) ?: entry.get(shrunkKeys.getValue(key))
        val id = field(KEY_ID).stringOrNull()?.takeIf { it.isNotBlank() } ?: return null
        val name = field(KEY_NAME).stringOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val include = decodeTerms(field(KEY_INCLUDE))
        if (include.isEmpty()) return null
        val matchAll = (field(KEY_MATCH_ALL) as? JsonPrimitive)?.takeIf { it.isBoolean }?.asBoolean ?: false
        return SavedSearch(id, name, include, decodeTerms(field(KEY_EXCLUDE)), matchAll)
    }

    private fun decodeTerms(element: JsonElement?): List<String> = ((element as? JsonArray)?.asList() ?: emptyList())
        .mapNotNull { it.stringOrNull()?.trim()?.takeIf(String::isNotEmpty) }.distinct()

    private fun JsonElement?.stringOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.asString

    fun encode(searches: List<SavedSearch>): String = JsonArray().apply {
        searches.forEach { search ->
            add(JsonObject().apply {
                addProperty(KEY_ID, search.id)
                addProperty(KEY_NAME, search.name)
                add(KEY_INCLUDE, encodeTerms(search.includeTerms))
                add(KEY_EXCLUDE, encodeTerms(search.excludeTerms))
                addProperty(KEY_MATCH_ALL, search.matchAll)
            })
        }
    }.toString()

    private fun encodeTerms(terms: List<String>) = JsonArray().apply { terms.forEach { add(it) } }

    /**
     * Adds [search] at the end, or replaces the query of the one with the same name (case ignored),
     * keeping that one's id and place. Refused once the list holds [max] searches.
     */
    fun add(
        searches: List<SavedSearch>,
        search: SavedSearch,
        max: Int = MAX_SAVED_SEARCHES,
    ): Pair<List<SavedSearch>, SaveSearchResult> {
        val sameName = searches.indexOfFirst { it.name.equals(search.name, ignoreCase = true) }
        if (sameName >= 0) {
            val replaced = searches.toMutableList()
            replaced[sameName] = search.copy(id = searches[sameName].id)
            return replaced to SaveSearchResult.Replaced
        }
        if (searches.size >= max) return searches to SaveSearchResult.LimitReached
        return (searches + search) to SaveSearchResult.Saved
    }

    fun rename(searches: List<SavedSearch>, id: String, newName: String): List<SavedSearch> {
        val name = newName.trim()
        if (name.isEmpty()) return searches
        return searches.map { if (it.id == id) it.copy(name = name) else it }
    }

    fun delete(searches: List<SavedSearch>, id: String): List<SavedSearch> =
        searches.filterNot { it.id == id }

    /** Follows a tag rename: every term equal to [oldName] becomes [newName] (names match exactly, as in Room). */
    fun renameTerm(searches: List<SavedSearch>, oldName: String, newName: String): List<SavedSearch> {
        if (oldName == newName) return searches
        fun List<String>.renamed() = map { if (it == oldName) newName else it }.distinct()
        return searches.map { it.copy(includeTerms = it.includeTerms.renamed(), excludeTerms = it.excludeTerms.renamed()) }
    }

    /**
     * Name offered in the save dialog, e.g. "sunset, not blurry" ([excludedLabel] words an excluded
     * term, from strings). Hidden tag names are left out, so saving does not put one on the Menu
     * by default.
     */
    fun defaultName(includeTerms: List<String>, excludeTerms: List<String>, excludedLabel: (String) -> String): String =
        (includeTerms.filterNot { it.matchesHiddenPattern() } +
            excludeTerms.filterNot { it.matchesHiddenPattern() }.map(excludedLabel))
            .joinToString(", ")

    fun newId(): String = UUID.randomUUID().toString()
}

@Singleton
class SavedSearchRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    private val savedSearchesKey = stringPreferencesKey(AppConstants.SAVED_SEARCHES_PREFERENCE)

    val savedSearches: Flow<List<SavedSearch>> = dataStore.dataOrDefaults(LOG_TAG)
        .map { SavedSearches.decode(it[savedSearchesKey]) }

    /** Null when the preferences could not be written (logged by editOrLog). */
    suspend fun save(
        name: String,
        includeTerms: List<String>,
        excludeTerms: List<String>,
        matchAll: Boolean,
    ): SaveSearchResult? {
        var result: SaveSearchResult? = null
        val search = SavedSearch(SavedSearches.newId(), name.trim(), includeTerms, excludeTerms, matchAll)
        dataStore.editOrLog(LOG_TAG) { preferences ->
            val (updated, outcome) = SavedSearches.add(SavedSearches.decode(preferences[savedSearchesKey]), search)
            if (outcome != SaveSearchResult.LimitReached) preferences[savedSearchesKey] = SavedSearches.encode(updated)
            result = outcome
        }
        return result
    }

    suspend fun rename(id: String, newName: String) = update { SavedSearches.rename(it, id, newName) }

    suspend fun delete(id: String) = update { SavedSearches.delete(it, id) }

    suspend fun renameTerm(oldName: String, newName: String) =
        update { SavedSearches.renameTerm(it, oldName, newName) }

    private suspend fun update(transform: (List<SavedSearch>) -> List<SavedSearch>) {
        dataStore.editOrLog(LOG_TAG) { preferences ->
            val current = SavedSearches.decode(preferences[savedSearchesKey])
            val updated = transform(current)
            if (updated != current) preferences[savedSearchesKey] = SavedSearches.encode(updated)
        }
    }

    private companion object {
        const val LOG_TAG = "SavedSearchRepository"
    }
}
