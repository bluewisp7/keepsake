package app.keepsake.gallery.utils

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import app.keepsake.gallery.utils.AppLog as Log
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach

/**
 * Project: Keepsake
 *
 * Screen preferences (grid view, sort orders) that must never crash a screen: a read or write
 * error of the preferences file is logged and the screen goes on with what it has.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * [DataStore.data] that does not fail on a read error: a first read that fails emits empty
 * preferences (every default); a later one ends the flow, so what was read before stays.
 */
fun DataStore<Preferences>.dataOrDefaults(logTag: String): Flow<Preferences> = flow {
    var hasEmitted = false
    data.onEach { hasEmitted = true }
        .catch { e ->
            if (e !is IOException) throw e
            Log.e(logTag, "Could not read preferences")
            if (!hasEmitted) emit(emptyPreferences())
        }
        .collect { emit(it) }
}

/** [edit] that logs a write error instead of throwing; the stored value then stays as it was. */
suspend fun DataStore<Preferences>.editOrLog(logTag: String, transform: suspend (MutablePreferences) -> Unit) {
    try {
        edit(transform)
    } catch (e: IOException) {
        Log.e(logTag, "Could not save a preference")
    }
}
