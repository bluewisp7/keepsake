package app.keepsake.gallery.ui.component.tags.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.data.repository.SaveSearchResult
import app.keepsake.gallery.data.repository.SavedSearch
import app.keepsake.gallery.data.repository.SavedSearchRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Project: Keepsake
 * File: SavedSearchesViewModel
 *
 * The saved tag searches for the Menu's chip row and tag search's save and manage dialogs: list,
 * save, rename, delete, and open (hands the search to the tag search screen).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@HiltViewModel
class SavedSearchesViewModel @Inject constructor(
    private val savedSearchRepository: SavedSearchRepository,
    private val handOver: SavedSearchHandOver,
) : ViewModel() {

    val savedSearches: StateFlow<List<SavedSearch>> = savedSearchRepository.savedSearches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _saveResult = MutableStateFlow<SaveSearchResult?>(null)

    /** Outcome of the last save, for a snackbar; cleared with [clearSaveResult]. */
    val saveResult: StateFlow<SaveSearchResult?> = _saveResult.asStateFlow()

    fun save(name: String, query: SavedSearchQuery) {
        viewModelScope.launch {
            _saveResult.value = savedSearchRepository.save(
                name, query.includeTerms, query.excludeTerms, query.matchAll
            )
        }
    }

    fun clearSaveResult() {
        _saveResult.value = null
    }

    fun rename(search: SavedSearch, newName: String) {
        viewModelScope.launch { savedSearchRepository.rename(search.id, newName) }
    }

    fun delete(search: SavedSearch) {
        viewModelScope.launch { savedSearchRepository.delete(search.id) }
    }

    /** Hands [search] to tag search; the caller then navigates there (navigateToSavedSearch). */
    fun open(search: SavedSearch) = handOver.handOver(search)
}

/** The tag search screen's current query, in the shape a saved search stores. */
data class SavedSearchQuery(
    val includeTerms: List<String>,
    val excludeTerms: List<String>,
    val matchAll: Boolean,
)
