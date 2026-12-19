package app.keepsake.gallery.ui.component.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.utils.AppConstants
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Project: Keepsake
 * File: PagingLoadingOverlay
 *
 * A loading ring over a paged grid/list, for the moment after a fast-scroll jump when the rows in
 * view are still placeholders. It sits in a [Box] above the content and takes no touches, so the
 * fast-scroll thumb keeps dragging underneath. It only appears once the wait has lasted
 * [AppConstants.PAGING_LOADING_SHOW_DELAY_MS], so a page that loads at once never flashes it,
 * and it fades out as soon as the rows are there.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PagingLoadingOverlay(
    // read inside a snapshotFlow, so it may read scroll state without recomposing the screen
    isWaiting: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    var visible by remember { mutableStateOf(false) }
    val currentIsWaiting by rememberUpdatedState(isWaiting)

    LaunchedEffect(Unit) {
        snapshotFlow { currentIsWaiting() }.collectLatest { waiting ->
            if (waiting) {
                delay(AppConstants.PAGING_LOADING_SHOW_DELAY_MS)
                visible = true
            } else {
                visible = false
            }
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + scaleIn(initialScale = 0.8f),
            exit = fadeOut() + scaleOut(targetScale = 0.8f),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 6.dp,
            ) {
                LoadingIndicator(
                    modifier = Modifier
                        .padding(14.dp)
                        .size(AppConstants.PAGING_LOADING_INDICATOR_SIZE),
                )
            }
        }
    }
}
