package app.keepsake.gallery.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import app.keepsake.gallery.utils.AppConstants
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * Most-recently-used tag names and category names, newest first, persisted in DataStore. Kept out of the
 * database on purpose: a schema change would fall back to a destructive migration and
 * wipe the library index.
 */
@Singleton
class RecentTagsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    private val recentTagsKey = stringPreferencesKey(AppConstants.RECENT_TAGS_PREFERENCE)
    private val recentCategoriesKey = stringPreferencesKey(AppConstants.RECENT_CATEGORIES_PREFERENCE)
    private val gson = Gson()
    private val tagNameListType = object : TypeToken<List<String>>() {}.type

    val recentTagNames: Flow<List<String>> = dataStore.data
        .map { preferences -> decodeTagNames(preferences[recentTagsKey]) }

    /** Category names something was last grouped into, newest first. */
    val recentCategoryNames: Flow<List<String>> = dataStore.data
        .map { preferences -> decodeTagNames(preferences[recentCategoriesKey]) }

    /** Moves [tagNames] to the front (in the given order), dropping case-insensitive duplicates. */
    suspend fun recordRecentTags(tagNames: List<String>) = recordNames(recentTagsKey, tagNames)

    /** Same as [recordRecentTags] for category names; called whenever a tag is grouped into one. */
    suspend fun recordRecentCategory(categoryName: String) =
        recordNames(recentCategoriesKey, listOf(categoryName))

    private suspend fun recordNames(key: Preferences.Key<String>, names: List<String>) {
        if (names.isEmpty()) return
        dataStore.edit { preferences ->
            val existing = decodeTagNames(preferences[key])
            val merged = (names + existing)
                .distinctBy { it.lowercase() }
                .take(AppConstants.MAX_RECENT_TAGS)
            preferences[key] = gson.toJson(merged)
        }
    }

    private fun decodeTagNames(json: String?): List<String> {
        if (json.isNullOrEmpty()) return emptyList()
        return try {
            gson.fromJson<List<String>>(json, tagNameListType).orEmpty().filter { it.isNotBlank() }
        } catch (e: JsonSyntaxException) {
            emptyList()
        }
    }
}
