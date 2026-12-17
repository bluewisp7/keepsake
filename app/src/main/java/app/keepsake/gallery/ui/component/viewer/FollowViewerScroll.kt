package app.keepsake.gallery.ui.component.viewer

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import app.keepsake.gallery.utils.AppConstants
import kotlinx.coroutines.flow.filterNotNull

/**
 * Project: Keepsake
 * File: FollowViewerScroll
 *
 * Keeps a file grid/list scrolled to the item the viewer shows while it pages, so closing the
 * viewer always flies back into a visible thumbnail. Scrolls only when the item is not already
 * fully visible (above the bottom nav bar), and jumps rather than animates: the grid is behind
 * the opaque viewer.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun FollowViewerScroll(
    isGridView: Boolean,
    gridState: LazyGridState,
    listState: LazyListState,
    /** Index of the file in the grid/list, or -1 when it is not there. */
    indexOfFileId: (String) -> Int
) {
    val controller = rememberViewerController()
    val currentIndexOf by rememberUpdatedState(indexOfFileId)
    val currentIsGridView by rememberUpdatedState(isGridView)
    val bottomInset = with(LocalDensity.current) { AppConstants.BOTTOM_NAV_CONTENT_PADDING.roundToPx() }

    LaunchedEffect(controller, gridState, listState) {
        controller.currentFileId.filterNotNull().collect { fileId ->
            // the tapped item itself: leave the grid still while the viewer grows out of it
            if (!controller.hasPlayedOpenAnimation) return@collect
            val index = currentIndexOf(fileId)
            if (index < 0) return@collect
            if (currentIsGridView) {
                val layoutInfo = gridState.layoutInfo
                val visibleEnd = layoutInfo.viewportEndOffset - bottomInset
                val isFullyVisible = layoutInfo.visibleItemsInfo.any {
                    it.index == index && it.offset.y >= layoutInfo.viewportStartOffset &&
                        it.offset.y + it.size.height <= visibleEnd
                }
                if (!isFullyVisible) {
                    val itemsInView = layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
                    gridState.scrollToItem((index - itemsInView / 2).coerceAtLeast(0))
                }
            } else {
                val layoutInfo = listState.layoutInfo
                val visibleEnd = layoutInfo.viewportEndOffset - bottomInset
                val isFullyVisible = layoutInfo.visibleItemsInfo.any {
                    it.index == index && it.offset >= layoutInfo.viewportStartOffset &&
                        it.offset + it.size <= visibleEnd
                }
                if (!isFullyVisible) {
                    listState.scrollToItem((index - 1).coerceAtLeast(0))
                }
            }
        }
    }
}
