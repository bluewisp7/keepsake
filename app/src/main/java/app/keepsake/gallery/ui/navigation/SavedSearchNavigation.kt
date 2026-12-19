package app.keepsake.gallery.ui.navigation

import androidx.navigation.NavController

/**
 * Project: Keepsake
 * File: SavedSearchNavigation
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * Switches to the tags tab the way its bottom-nav item does, after the saved search was handed
 * over (SavedSearchesViewModel.open); the tag search view model applies it. Anything left on top
 * of the tag search screen in that tab (a slideshow) is popped, so the results are what shows.
 */
fun NavController.navigateToSavedSearch() {
    navigate(Screen.Tags.baseRoute) {
        launchSingleTop = true
        restoreState = true
        popUpTo(graph.startDestinationId) { saveState = true }
    }
    popBackStack(Screen.Tags.route, inclusive = false)
}
