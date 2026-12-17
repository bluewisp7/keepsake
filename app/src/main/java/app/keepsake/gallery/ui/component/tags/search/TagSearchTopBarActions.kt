package app.keepsake.gallery.ui.component.tags.search

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.FilterListOff
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.keepsake.gallery.R

/**
 * Project: Keepsake
 * File: TagSearchTopBarActions
 *
 * Top-bar actions for TagsSearchScreen: search-mode (AND/OR) toggle, sort-order
 * toggle, grid/list view toggle, and (while a selection is active) deselect-all.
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
    isGridView: Boolean,
    onToggleGridView: () -> Unit,
    isSelectionModeActive: Boolean,
    onClearSelection: () -> Unit,
) {
    // Toggle search mode button
    IconButton(onClick = onToggleSearchMode) {
        Icon(
            imageVector = if (isExclusiveSearch)
                Icons.Default.FilterList else Icons.Default.FilterListOff,
            contentDescription = if (isExclusiveSearch)
                "(AND)" else "(OR)"
        )
    }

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
    IconButton(onClick = onToggleGridView) {
        Icon(
            imageVector = if (isGridView) Icons.AutoMirrored.Filled.List else Icons.Default.Apps,
            contentDescription = if (isGridView)
                stringResource(R.string.switch_to_list_view)
            else
                stringResource(R.string.switch_to_grid_view)
        )
    }

    if (isSelectionModeActive) {
        // Deselect all action
        IconButton(onClick = onClearSelection) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.deselect_all)
            )
        }
    }
}
