package app.keepsake.gallery.ui.component.fileList

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.keepsake.gallery.R
import app.keepsake.gallery.data.enums.SortOrder
import app.keepsake.gallery.ui.component.common.dropdown_menus.SortOrderDropdownMenu

/**
 * Project: Keepsake
 * File: FileListToolbarActions
 *
 * Top-bar actions for FileListScreen: sort-order picker, grid/list view toggle, and
 * (while a selection is active) deselect-all. The selection actions live in SelectionToolbar.
 * Extracted from FileListScreen (IMPROVEMENTS.md #6 — oversized screen files).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun FileListToolbarActions(
    onSortOrderSelected: (SortOrder) -> Unit,
    // null until the stored choice is read: the button keeps its place without an icon
    isGridView: Boolean?,
    onToggleGridView: () -> Unit,
    isSelectionModeActive: Boolean,
    onClearSelection: () -> Unit,
) {
    var showSortMenu by remember { mutableStateOf(false) }

    // Sort order button
    IconButton(onClick = { showSortMenu = true }) {
        Icon(
            imageVector = Icons.Default.SwapVert,
            contentDescription = stringResource(R.string.sort_order)
        )
    }

    SortOrderDropdownMenu(
        expanded = showSortMenu,
        onDismissRequest = { showSortMenu = false },
        onSortOrderSelected = onSortOrderSelected
    )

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
    }
}
