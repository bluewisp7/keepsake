package app.keepsake.gallery.ui.component.menu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import app.keepsake.gallery.data.repository.SavedSearch
import app.keepsake.gallery.ui.component.tags.search.SavedSearchChip
import app.keepsake.gallery.ui.component.tags.search.SavedSearchEditDialogs
import app.keepsake.gallery.ui.component.tags.search.SavedSearchesViewModel
import app.keepsake.gallery.utils.AppConstants

/**
 * Project: Keepsake
 * File: SavedSearchesMenuSection
 *
 * The Menu's "Saved searches" section: one horizontally scrolling row of chips, one per saved tag
 * search. Tap runs it in tag search, long press offers rename and delete. Shows nothing at all,
 * header included, while there are no saved searches.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun SavedSearchesMenuSection(
    onOpenSavedSearch: () -> Unit,
    viewModel: SavedSearchesViewModel = hiltViewModel(),
) {
    val savedSearches by viewModel.savedSearches.collectAsState()
    var renaming by remember { mutableStateOf<SavedSearch?>(null) }
    var deleting by remember { mutableStateOf<SavedSearch?>(null) }

    if (savedSearches.isNotEmpty()) {
        // no section header: the chips (each with a search icon) sit right under the Tags cards, so the
        // Menu still fits one screen
        Column {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(AppConstants.SAVED_SEARCH_CHIP_SPACING)) {
                items(savedSearches, key = { it.id }) { search ->
                    SavedSearchChip(
                        search = search,
                        onClick = {
                            viewModel.open(search)
                            onOpenSavedSearch()
                        },
                        onRename = { renaming = search },
                        onDelete = { deleting = search },
                    )
                }
            }
        }
    }

    SavedSearchEditDialogs(
        renaming = renaming,
        deleting = deleting,
        onRename = viewModel::rename,
        onDelete = viewModel::delete,
        onDismissRename = { renaming = null },
        onDismissDelete = { deleting = null },
    )
}
