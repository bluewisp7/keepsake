package app.keepsake.gallery.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.dataOrDefaults
import app.keepsake.gallery.utils.editOrLog
import app.keepsake.gallery.utils.matchesHiddenPattern
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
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

    private val gson = Gson()

    // nullable fields: Gson fills missing ones with null even for non-null Kotlin types
    private data class StoredSearch(
        val id: String?,
        val name: String?,
        val includeTerms: List<String?>?,
        val excludeTerms: List<String?>?,
        val matchAll: Boolean?,
    )

    private val storedListType = object : TypeToken<List<StoredSearch?>>() {}.type

    /** Corrupt, old or foreign JSON gives an empty list (or skips the bad entries), never a crash. */
    fun decode(json: String?): List<SavedSearch> {
        if (json.isNullOrBlank()) return emptyList()
        val stored: List<StoredSearch?> = try {
            gson.fromJson<List<StoredSearch?>>(json, storedListType).orEmpty()
        } catch (e: RuntimeException) {
            // JsonSyntaxException, or IllegalStateException for JSON of another shape
            return emptyList()
        }
        return stored.mapNotNull { entry ->
            val id = entry?.id?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = entry.name?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val include = cleanTerms(entry.includeTerms)
            if (include.isEmpty()) return@mapNotNull null
            SavedSearch(id, name, include, cleanTerms(entry.excludeTerms), entry.matchAll ?: false)
        }.distinctBy { it.id }.take(MAX_SAVED_SEARCHES)
    }

    fun encode(searches: List<SavedSearch>): String = gson.toJson(searches)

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

    private fun cleanTerms(terms: List<String?>?): List<String> =
        terms.orEmpty().mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }.distinct()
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
