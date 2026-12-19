package app.keepsake.gallery.ui.component.common

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.coerceAtLeast
import app.keepsake.gallery.utils.AppConstants
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember

/**
 * Project: Keepsake
 * File: ErrorSnackbar
 *
 * Shared hook so screens built on BaseFileSelectionViewModel can surface
 * `errorMessage` (delete/move/rename/tag failures) to the user instead of
 * only logging it.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * Remembers a [SnackbarHostState] and shows [errorMessage] in it whenever it changes,
 * calling [onErrorShown] afterwards so the same message isn't shown again on recomposition.
 *
 * Pass the returned state to Scaffold's `snackbarHost = { BottomNavSnackbarHost(it) }`.
 */
@Composable
fun rememberErrorSnackbarState(
    errorMessage: String?,
    onErrorShown: () -> Unit
): SnackbarHostState {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(errorMessage) {
        if (errorMessage != null) {
            snackbarHostState.showSnackbar(errorMessage)
            onErrorShown()
        }
    }
    return snackbarHostState
}

/**
 * SnackbarHost for screens shown above the bottom navigation bar. MainScreen does not inset its
 * content for that bar, so a screen's Scaffold puts its snackbar only above the system navigation
 * inset, which is behind the bar. This lifts it the rest of the way, to just above the bar.
 */
@Composable
fun BottomNavSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    // the screen's Scaffold already lifts the snackbar by the system navigation inset
    val systemInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val lift = (AppConstants.BOTTOM_NAV_BAR_HEIGHT + AppConstants.SNACKBAR_GAP_ABOVE_NAV - systemInset)
        .coerceAtLeast(AppConstants.SNACKBAR_GAP_ABOVE_NAV)
    SnackbarHost(hostState, modifier.padding(bottom = lift))
}
