package app.keepsake.gallery.ui.navigation

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.hilt.navigation.compose.hiltViewModel
import app.keepsake.gallery.ui.component.databaseReBuilding.ScreenFileLoading
import app.keepsake.gallery.ui.component.encrypted.EncryptedFoldersScreen
import app.keepsake.gallery.ui.component.folders.FoldersScreen
import app.keepsake.gallery.ui.component.fileList.FileListScreen
import app.keepsake.gallery.ui.component.help.HelpScreen
import app.keepsake.gallery.ui.component.help.HelpTopicScreen
import app.keepsake.gallery.ui.component.menu.LIBRARY_REBUILT_KEY
import app.keepsake.gallery.ui.component.menu.MenuScreen
import app.keepsake.gallery.ui.component.settings.SettingsScreen
import app.keepsake.gallery.ui.component.slideshow.AllMediaSlideshowScreen
import app.keepsake.gallery.ui.component.slideshow.SelectedMediaSlideshowViewModel
import app.keepsake.gallery.ui.component.slideshow.SlideshowScreen
import app.keepsake.gallery.ui.component.tags.search.TagsSearchScreen
import app.keepsake.gallery.ui.component.tags.manager.TagManagerScreen
import app.keepsake.gallery.ui.component.tags.tagger.TaggerScreen
import app.keepsake.gallery.utils.AppConstants

/**
 * Sealed class representing different screens/routes in the app.
 */
sealed class Screen(val route: String) {
    object FileList : Screen("file_list")

    object Tags : Screen("screen_tags?initialTag={initialTag}") {
        /** Base route for bottom nav and selection — use this when no initialTag is passed. */
        const val baseRoute = "screen_tags"

        fun createRoute(initialTag: String? = null): String {
            return if (initialTag != null) {
                "screen_tags?initialTag=${Uri.encode(initialTag)}"
            } else {
                baseRoute
            }
        }
    }

    object FileLoading : Screen("file_loading")
    // the Menu's rebuild: the same screen, which closes back to the Menu once the rebuild ends
    object FileLoadingFromMenu : Screen("file_loading_from_menu")
    object Folders : Screen("folders")
    object EncryptedFolders : Screen("encrypted_folders")
    object Menu : Screen("menu")
    object Settings : Screen("settings")
    // the media list comes from SlideshowMediaHolder (see navigateToSlideshow), not from the route
    object Slideshow : Screen("slideshow?showBottomNav={showBottomNav}") {
        fun createRoute(showBottomNav: Boolean): String = "slideshow?showBottomNav=$showBottomNav"
    }
    object SlideshowAll : Screen("slideshow_all")
    object Tagger : Screen("tagger")
    object TagManager : Screen("screen_tag_manager")
    object Help : Screen("help")
    object HelpTopic : Screen("help/{topicId}") {
        fun createRoute(topicId: String): String = "help/${Uri.encode(topicId)}"
    }
}

/**
 * Composable function to define the navigation graph.
 */
@Composable
fun NavGraph(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    startDestination: String = Screen.FileList.route,
    onThemeChanged: (String) -> Unit,
    onBottomNavVisibilityChanged: ((Boolean) -> Unit)? = null
) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
        // going back uses the same pair
        enterTransition = { fadeIn(tween(AppConstants.SCREEN_FADE_MS)) },
        exitTransition = { fadeOut(tween(AppConstants.SCREEN_FADE_MS)) }
    ) {
        composable(Screen.FileList.route) {
            FileListScreen(navController = navController)
        }

        // Updated composable for ScreenTwo to accept initialTag
        composable(
            route = Screen.Tags.route,
            arguments = listOf(navArgument("initialTag") {
                type = NavType.StringType
                defaultValue = ""
                nullable = true
            })
        ) { backStackEntry ->
            val initialTag = backStackEntry.arguments?.getString("initialTag") ?: ""
            TagsSearchScreen(navController = navController, initialTag = initialTag)
        }

        // Added separate Tagger composable
        composable(Screen.Tagger.route) {
            TaggerScreen(navController = navController)
        }

        composable(Screen.FileLoading.route) {
            ScreenFileLoading()
        }
        composable(Screen.FileLoadingFromMenu.route) {
            ScreenFileLoading(onRebuildFinished = {
                navController.previousBackStackEntry?.savedStateHandle?.set(LIBRARY_REBUILT_KEY, true)
                navController.popBackStack()
            })
        }
        composable(Screen.Folders.route) {
            FoldersScreen(navController = navController)
        }
        composable(Screen.EncryptedFolders.route) {
            EncryptedFoldersScreen(
                onBack = { navController.popBackStack() },
                onEncryptCancelled = navController::returnFromEncrypt
            )
        }
        composable(
            route = Screen.Slideshow.route,
            arguments = listOf(
                navArgument("showBottomNav") {
                    type = NavType.BoolType
                    defaultValue = false
                }
            )
        ) { backStackEntry ->
            val showBottomNav = backStackEntry.arguments?.getBoolean("showBottomNav") ?: false

            // Notify parent about bottom navigation visibility
            onBottomNavVisibilityChanged?.invoke(showBottomNav)

            val selectedMediaViewModel: SelectedMediaSlideshowViewModel = hiltViewModel()
            SlideshowScreen(
                mediaUris = selectedMediaViewModel.mediaUris,
                navController = navController
            )

            DisposableEffect(Unit) {
                onDispose {
                    onBottomNavVisibilityChanged?.invoke(true)
                }
            }
        }
        composable(Screen.SlideshowAll.route) {
            onBottomNavVisibilityChanged?.invoke(false)

            AllMediaSlideshowScreen(navController = navController)

            DisposableEffect(Unit) {
                onDispose {
                    onBottomNavVisibilityChanged?.invoke(true)
                }
            }
        }
        composable(Screen.Menu.route) {
            MenuScreen(navController, savedStateHandle = it.savedStateHandle)
        }
        composable(Screen.Settings.route) {
            SettingsScreen(navController = navController, onThemeChanged = onThemeChanged)
        }
        composable(Screen.TagManager.route) {
            TagManagerScreen(navController = navController)
        }
        composable(Screen.Help.route) {
            HelpScreen(
                onBack = { navController.popBackStack() },
                onTopicClick = { topicId ->
                    navController.navigate(Screen.HelpTopic.createRoute(topicId)) { launchSingleTop = true }
                },
            )
        }
        composable(
            route = Screen.HelpTopic.route,
            arguments = listOf(navArgument("topicId") { type = NavType.StringType })
        ) { backStackEntry ->
            HelpTopicScreen(
                topicId = backStackEntry.arguments?.getString("topicId").orEmpty(),
                onBack = { navController.popBackStack() },
            )
        }
    }
}
