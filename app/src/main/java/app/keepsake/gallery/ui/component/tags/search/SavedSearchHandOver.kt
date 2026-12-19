package app.keepsake.gallery.ui.component.tags.search

import app.keepsake.gallery.data.repository.SavedSearch
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

/**
 * Project: Keepsake
 * File: SavedSearchHandOver
 *
 * Carries a saved search from where it was tapped (a Menu chip, the saved-searches dialog) to the
 * tag search screen's view model, which applies it once. Not a route argument: the tags tab is
 * restored from its saved state, where a new argument would not reach the existing entry. Memory
 * only, so after process death a pending search is simply dropped.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Singleton
class SavedSearchHandOver @Inject constructor() {

    private val _pending = MutableStateFlow<SavedSearch?>(null)
    val pending: StateFlow<SavedSearch?> = _pending.asStateFlow()

    fun handOver(search: SavedSearch) {
        _pending.value = search
    }

    /** Returns the pending search and clears it, so it is applied only once. */
    fun take(): SavedSearch? = _pending.getAndUpdate { null }
}
