package app.keepsake.gallery.ui.component.common

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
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
 * Pass the returned state to Scaffold's `snackbarHost = { SnackbarHost(it) }`.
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
