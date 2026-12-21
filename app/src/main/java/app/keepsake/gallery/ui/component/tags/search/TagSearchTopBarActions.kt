package app.keepsake.gallery.ui.component.tags.search

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sort
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.common.dropdown_menus.CompactDropdownMenuItem

/**
 * Project: Keepsake
 * File: TagSearchTopBarActions
 *
 * Top-bar actions for TagsSearchScreen: the AND/OR switch, sort-order toggle, grid/list view toggle, and (while a selection is active) deselect-all instead of the
 * overflow menu with "Save search" and "Saved searches".
 * The selection actions live in SelectionToolbar.
 * Extracted from TagsSearchScreen (IMPROVEMENTS.md #6 — oversized screen files).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun TagSearchTopBarActions(
    isExclusiveSearch: Boolean,
    onToggleSearchMode: () -> Unit,
    isRandomOrder: Boolean,
    onToggleSortOrder: () -> Unit,
    // null until the stored choice is read: the button keeps its place without an icon
    isGridView: Boolean?,
    onToggleGridView: () -> Unit,
    isSelectionModeActive: Boolean,
    onClearSelection: () -> Unit,
    canSaveSearch: Boolean,
    onSaveSearch: () -> Unit,
    hasSavedSearches: Boolean,
    onManageSavedSearches: () -> Unit,
) {
    SearchModeChip(isExclusiveSearch = isExclusiveSearch, onClick = onToggleSearchMode)

    // Toggle sort order button
    IconButton(onClick = onToggleSortOrder) {
        Icon(
            imageVector = if (isRandomOrder)
                Icons.Default.Shuffle else Icons.Default.Sort,
            contentDescription = stringResource(
                if (isRandomOrder) R.string.random_order else R.string.ordered_display
            )
        )
    }

    // Toggle view mode icon
    IconButton(onClick = onToggleGridView, enabled = isGridView != null) {
        if (isGridView != null) {
            Icon(
                imageVector = if (isGridView) Icons.AutoMirrored.Filled.List else Icons.Default.Apps,
                contentDescription = if (isGridView)
                    stringResource(R.string.switch_to_list_view)
                else
                    stringResource(R.string.switch_to_grid_view)
            )
        }
    }

    if (isSelectionModeActive) {
        // Deselect all action
        IconButton(onClick = onClearSelection) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.deselect_all)
            )
        }
    } else {
        var menuExpanded by remember { mutableStateOf(false) }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more_options))
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                CompactDropdownMenuItem(
                    text = { Text(stringResource(R.string.save_search)) },
                    onClick = { menuExpanded = false; onSaveSearch() },
                    enabled = canSaveSearch,
                )
                if (hasSavedSearches) {
                    CompactDropdownMenuItem(
                        text = { Text(stringResource(R.string.saved_searches)) },
                        onClick = { menuExpanded = false; onManageSavedSearches() },
                    )
                }
            }
        }
    }
}

/** Says whether every typed tag must match (AND) or any of them (OR); a tap switches. */
@Composable
private fun SearchModeChip(isExclusiveSearch: Boolean, onClick: () -> Unit) {
    val description = stringResource(if (isExclusiveSearch) R.string.search_mode_and else R.string.search_mode_or)
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.semantics { contentDescription = description }
    ) {
        Text(
            text = stringResource(if (isExclusiveSearch) R.string.and_search else R.string.or_search),
            style = MaterialTheme.typography.labelLarge,
            // the description already says it
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp).clearAndSetSemantics { }
        )
    }
}
