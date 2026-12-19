package app.keepsake.gallery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.rememberNavController
import app.keepsake.gallery.ui.component.firstRun.FirstRunScreen
import app.keepsake.gallery.ui.component.firstRun.FirstRunViewModel
import app.keepsake.gallery.ui.component.settings.SettingsViewModel
import app.keepsake.gallery.ui.component.viewer.ViewerOverlay
import app.keepsake.gallery.ui.component.whatsNew.WhatsNewDialog
import app.keepsake.gallery.ui.component.whatsNew.WhatsNewViewModel
import app.keepsake.gallery.ui.navigation.BottomNavItem
import app.keepsake.gallery.ui.navigation.BottomNavigationBar
import app.keepsake.gallery.ui.navigation.NavGraph
import app.keepsake.gallery.ui.navigation.Screen
import app.keepsake.gallery.ui.theme.AppTheme
import app.keepsake.gallery.utils.AppConstants.THEME_DARK
import app.keepsake.gallery.utils.AppConstants.THEME_SYSTEM_DEFAULT

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Composable
fun MainScreen() {
    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val themePreference by settingsViewModel.themePreference.collectAsState(initial = THEME_DARK)

    var showBottomNavigation by remember { mutableStateOf(true) }

    val isDarkTheme =
        themePreference == THEME_DARK || (themePreference == THEME_SYSTEM_DEFAULT && isSystemInDarkTheme())

    val whatsNewViewModel: WhatsNewViewModel = hiltViewModel()
    LaunchedEffect(Unit) { whatsNewViewModel.checkOnStart() }

    val firstRunViewModel: FirstRunViewModel = hiltViewModel()
    val firstRunState by firstRunViewModel.state.collectAsState()
    // a folder card can be put back, or the permission granted, while the app is in the background
    LifecycleResumeEffect(Unit) {
        firstRunViewModel.refresh()
        onPauseOrDispose {}
    }

    AppTheme(darkTheme = isDarkTheme) {
        if (!firstRunState.checked) {
            Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
            return@AppTheme
        }
        if (firstRunState.needsSetup) {
            Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                FirstRunScreen(
                    state = firstRunState,
                    onRetry = { firstRunViewModel.refresh() },
                    onFolderPicked = { firstRunViewModel.onFolderPicked(it) }
                )
            }
            return@AppTheme
        }
        val navController = rememberNavController()
        val bottomNavItems = listOf(
            BottomNavItem(Screen.FileList.route, Icons.Filled.Home),
            BottomNavItem(Screen.Tags.baseRoute, Icons.AutoMirrored.Filled.Label),
            BottomNavItem(Screen.Menu.route, Icons.Filled.Menu),
            BottomNavItem(Screen.Settings.route, Icons.Filled.Settings)
        )

        // the viewer overlay sits above the Scaffold (bottom nav included) so the screen behind it
        // stays composed: it shows through while the viewer is swiped away
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                bottomBar = {
                    if (showBottomNavigation) {
                        BottomNavigationBar(navController, bottomNavItems)
                    }
                }
            ) { _ ->
                Box(modifier = Modifier.fillMaxSize()) {
                    NavGraph(
                        navController = navController,
                        onThemeChanged = { newTheme ->
                            settingsViewModel.changeTheme(newTheme)
                        },
                        onBottomNavVisibilityChanged = { isVisible ->
                            showBottomNavigation = isVisible
                        }
                    )
                }
            }

            ViewerOverlay()
        }

        // MainScreen is composed only behind the unlocked auth gate, and this point only once setup is done
        val whatsNewContent by whatsNewViewModel.content.collectAsState()
        whatsNewContent?.let { content ->
            WhatsNewDialog(content = content, onDismiss = whatsNewViewModel::dismiss)
        }
    }
}
