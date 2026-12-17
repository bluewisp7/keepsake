package app.keepsake.gallery.ui.navigation.handlers

/**
 * Project: Keepsake
 * File: SelectionBackHandler
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable

/**
 * A composable that handles back button presses when in selection mode.
 * When back is pressed and selection mode is active, it clears the selection instead of navigating back.
 *
 * @param isSelectionModeActive Whether selection mode is currently active
 * @param onClearSelection Callback to clear the current selection
 */
@Composable
fun SelectionBackHandler(
    isSelectionModeActive: Boolean,
    onClearSelection: () -> Unit
) {
    BackHandler(enabled = isSelectionModeActive) {
        // When back is pressed while in selection mode, clear selection instead of navigating back
        onClearSelection()
    }
}
