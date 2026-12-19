package app.keepsake.gallery.ui.component.menu

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import app.keepsake.gallery.R
import app.keepsake.gallery.data.repository.SavedSearch
import app.keepsake.gallery.ui.component.common.GroupedSectionHeader
import app.keepsake.gallery.ui.component.common.dropdown_menus.CompactDropdownMenuItem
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
        // header and chips sit closer than the other sections' header and cards: the Menu must fit one screen
        Column {
            GroupedSectionHeader(stringResource(R.string.menu_section_saved_searches))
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SavedSearchChip(
    search: SavedSearch,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = { menuExpanded = true },
            ),
        ) {
            Row(
                modifier = Modifier
                    .height(AppConstants.SAVED_SEARCH_CHIP_HEIGHT)
                    .padding(start = 10.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = search.name,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = AppConstants.SAVED_SEARCH_CHIP_MAX_TEXT_WIDTH),
                )
            }
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            CompactDropdownMenuItem(
                text = { Text(stringResource(R.string.rename)) },
                onClick = { menuExpanded = false; onRename() },
            )
            CompactDropdownMenuItem(
                text = { Text(stringResource(R.string.delete)) },
                onClick = { menuExpanded = false; onDelete() },
            )
        }
    }
}
