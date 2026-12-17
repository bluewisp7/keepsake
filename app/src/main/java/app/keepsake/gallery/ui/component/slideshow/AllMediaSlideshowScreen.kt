package app.keepsake.gallery.ui.component.slideshow

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController

/**
 * Entry point for the library-wide slideshow. Loads every non-hidden image and video, then
 * hands off to [SlideshowScreen], which owns the setup dialog and playback.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AllMediaSlideshowScreen(
    navController: NavController,
    viewModel: AllMediaSlideshowViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()

    when (val currentState = state) {
        AllMediaSlideshowState.Loading -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            LoadingIndicator()
        }

        is AllMediaSlideshowState.Loaded -> SlideshowScreen(
            mediaUris = currentState.mediaUris,
            navController = navController
        )
    }
}
