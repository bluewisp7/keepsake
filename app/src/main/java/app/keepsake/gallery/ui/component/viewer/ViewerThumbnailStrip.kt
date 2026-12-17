package app.keepsake.gallery.ui.component.viewer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.ThumbnailsUtility
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Project: Keepsake
 * File: ViewerThumbnailStrip
 *
 * The row of small thumbnails at the bottom of the viewer. The current item is wider and centred,
 * and the row slides along with the pager while swiping. Tap a thumbnail to jump to it, or drag
 * the row to scrub through the items. Only the thumbnails near the current one are composed, and
 * their positions are applied in the layout phase, so swiping does not recompose the row.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun ViewerThumbnailStrip(
    items: List<ViewerItem>,
    pagerState: PagerState,
    onInteraction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val currentItems by rememberUpdatedState(items)

    // while the row is dragged it leads and the pager follows; otherwise it follows the pager
    var scrubPosition by remember { mutableStateOf<Float?>(null) }
    val settleAnimation = remember { Animatable(0f) }
    var isSettling by remember { mutableStateOf(false) }

    fun pagerPosition(): Float = pagerState.currentPage + pagerState.currentPageOffsetFraction

    fun displayPosition(): Float = when {
        scrubPosition != null -> scrubPosition!!
        isSettling -> settleAnimation.value
        else -> pagerPosition()
    }

    // composed window: recomposes only when the rounded position moves by whole items
    val centreIndex by remember {
        derivedStateOf { centreIndexOf(displayPosition()).coerceIn(0, (currentItems.size - 1).coerceAtLeast(0)) }
    }
    val firstIndex = (centreIndex - AppConstants.VIEWER_STRIP_WINDOW).coerceAtLeast(0)
    val lastIndex = (centreIndex + AppConstants.VIEWER_STRIP_WINDOW).coerceAtMost(items.lastIndex)

    Layout(
        modifier = modifier
            .fillMaxWidth()
            .height(AppConstants.VIEWER_STRIP_HEIGHT)
            .clipToBounds()
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    val itemWidth = AppConstants.VIEWER_STRIP_ITEM_WIDTH.toPx()
                    val expandedWidth = AppConstants.VIEWER_STRIP_EXPANDED_WIDTH.toPx()
                    val gap = AppConstants.VIEWER_STRIP_GAP.toPx()
                    val position = displayPosition()
                    val fromCentre = tap.x - size.width / 2f
                    // nearest thumbnail to the tap, searched around the current one
                    val tapped = (centreIndexOf(position) - 30..centreIndexOf(position) + 30)
                        .filter { it in currentItems.indices }
                        .minByOrNull {
                            abs(ViewerTransition.stripItemCenter(it, position, itemWidth, expandedWidth, gap) - fromCentre)
                        }
                    onInteraction()
                    if (tapped != null) coroutineScope.launch { pagerState.animateScrollToPage(tapped) }
                }
            }
            .pointerInput(Unit) {
                val step = (AppConstants.VIEWER_STRIP_ITEM_WIDTH + AppConstants.VIEWER_STRIP_GAP).toPx()
                detectHorizontalDragGestures(
                    onDragStart = { scrubPosition = pagerPosition() },
                    onDragEnd = {
                        val target = (scrubPosition ?: pagerPosition()).roundToInt()
                            .coerceIn(0, currentItems.lastIndex)
                        val from = scrubPosition ?: pagerPosition()
                        scrubPosition = null
                        coroutineScope.launch {
                            isSettling = true
                            settleAnimation.snapTo(from)
                            pagerState.scrollToPage(target)
                            settleAnimation.animateTo(target.toFloat(), tween(150))
                            isSettling = false
                        }
                    },
                    onDragCancel = { scrubPosition = null },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        onInteraction()
                        val next = ((scrubPosition ?: pagerPosition()) - dragAmount / step)
                            .coerceIn(0f, currentItems.lastIndex.toFloat())
                        scrubPosition = next
                        val page = next.roundToInt()
                        if (page != pagerState.currentPage) {
                            coroutineScope.launch { pagerState.scrollToPage(page) }
                        }
                    }
                )
            },
        content = {
            for (index in firstIndex..lastIndex) {
                val item = items[index]
                androidx.compose.runtime.key(item.fileId) {
                    val thumbnail = remember(item.fileId) {
                        ThumbnailsUtility.getThumbnailFile(context, item.fileId).takeIf { it.exists() }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                    ) {
                        if (thumbnail != null) {
                            AsyncImage(
                                model = thumbnail,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    ) { measurables, constraints ->
        val itemWidth = AppConstants.VIEWER_STRIP_ITEM_WIDTH.toPx()
        val expandedWidth = AppConstants.VIEWER_STRIP_EXPANDED_WIDTH.toPx()
        val gap = AppConstants.VIEWER_STRIP_GAP.toPx()
        val height = constraints.maxHeight
        layout(constraints.maxWidth, height) {
            // read here (layout phase) so pager motion only re-lays out the strip
            val position = displayPosition()
            measurables.forEachIndexed { offset, measurable ->
                val index = firstIndex + offset
                val width = ViewerTransition.stripItemWidth(index, position, itemWidth, expandedWidth).roundToInt()
                val placeable = measurable.measure(Constraints.fixed(width, height))
                val centre = constraints.maxWidth / 2f +
                    ViewerTransition.stripItemCenter(index, position, itemWidth, expandedWidth, gap)
                placeable.place((centre - width / 2f).roundToInt(), 0)
            }
        }
    }
}

private fun centreIndexOf(position: Float): Int = floor(position + 0.5f).toInt()
