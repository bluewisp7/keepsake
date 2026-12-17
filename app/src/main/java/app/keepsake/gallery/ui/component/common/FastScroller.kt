package app.keepsake.gallery.ui.component.common

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import app.keepsake.gallery.utils.AppConstants
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * Project: Keepsake
 * File: FastScroller
 *
 * Draggable scroll thumb on the right edge of a lazy grid or list, applied as a modifier on
 * the grid/list itself. The thumb fades in while the content scrolls and fades out after
 * [AppConstants.FAST_SCROLL_HIDE_DELAY_MS] idle; dragging it scrolls the content
 * proportionally. Its track ends `bottomInset` above the bottom so it never runs under
 * the bottom navigation bar.
 *
 * The thumb is drawn, not composed: scroll position is read only in the draw phase, so
 * scrolling never recomposes anything. A press on the visible thumb is consumed in the
 * Initial pass, before the content's own scrolling and click handling. A press anywhere else
 * in the right edge strip is left unconsumed and only turns into a fast-scroll once the finger
 * moves vertically past touch slop, whether or not the thumb is visible.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun rememberLazyGridFastScrollModifier(
    state: LazyGridState,
    bottomInset: Dp = AppConstants.BOTTOM_NAV_CONTENT_PADDING,
): Modifier {
    val scrollSource = remember(state) { GridFastScrollSource(state) }
    return rememberFastScrollModifier(scrollSource, bottomInset)
}

/** [rememberLazyGridFastScrollModifier] for a LazyColumn. */
@Composable
fun rememberLazyListFastScrollModifier(
    state: LazyListState,
    bottomInset: Dp = AppConstants.BOTTOM_NAV_CONTENT_PADDING,
): Modifier {
    val scrollSource = remember(state) { ListFastScrollSource(state) }
    return rememberFastScrollModifier(scrollSource, bottomInset)
}

/**
 * Scroll position estimated as if all rows were [rowHeightPx] tall (measured from the visible
 * items); exact for the uniform file grid, approximate for lists with uneven rows.
 */
private class FastScrollMetrics(
    val scrolledPx: Float,
    val scrollRangePx: Float,
    val itemsPerRow: Int,
    val rowHeightPx: Float,
    val totalItems: Int,
)

private interface FastScrollSource {
    val isScrollInProgress: Boolean
    val canScroll: Boolean

    /** Null while nothing is laid out or the content fits without scrolling. */
    fun readScrollMetrics(): FastScrollMetrics?
    suspend fun scrollToItem(index: Int, scrollOffsetPx: Int)
}

private class GridFastScrollSource(private val state: LazyGridState) : FastScrollSource {
    override val isScrollInProgress get() = state.isScrollInProgress
    override val canScroll get() = state.canScrollForward || state.canScrollBackward

    override fun readScrollMetrics(): FastScrollMetrics? {
        val layoutInfo = state.layoutInfo
        val visibleItems = layoutInfo.visibleItemsInfo
        val totalItems = layoutInfo.totalItemsCount
        if (visibleItems.isEmpty() || totalItems == 0) return null
        val itemsPerRow = visibleItems.maxOf { it.column } + 1
        val rowHeightPx = (visibleItems.first().size.height + layoutInfo.mainAxisItemSpacing).toFloat()
        val totalRows = ceil(totalItems / itemsPerRow.toFloat())
        val contentHeightPx = totalRows * rowHeightPx - layoutInfo.mainAxisItemSpacing +
            layoutInfo.beforeContentPadding + layoutInfo.afterContentPadding
        val scrollRangePx = contentHeightPx - layoutInfo.viewportSize.height
        if (scrollRangePx <= 0f || rowHeightPx <= 0f) return null
        val firstRow = state.firstVisibleItemIndex / itemsPerRow
        val scrolledPx = firstRow * rowHeightPx + state.firstVisibleItemScrollOffset
        return FastScrollMetrics(scrolledPx, scrollRangePx, itemsPerRow, rowHeightPx, totalItems)
    }

    override suspend fun scrollToItem(index: Int, scrollOffsetPx: Int) = state.scrollToItem(index, scrollOffsetPx)
}

private class ListFastScrollSource(private val state: LazyListState) : FastScrollSource {
    override val isScrollInProgress get() = state.isScrollInProgress
    override val canScroll get() = state.canScrollForward || state.canScrollBackward

    override fun readScrollMetrics(): FastScrollMetrics? {
        val layoutInfo = state.layoutInfo
        val visibleItems = layoutInfo.visibleItemsInfo
        val totalItems = layoutInfo.totalItemsCount
        if (visibleItems.isEmpty() || totalItems == 0) return null
        val rowHeightPx = visibleItems.sumOf { it.size } / visibleItems.size.toFloat() + layoutInfo.mainAxisItemSpacing
        val contentHeightPx = totalItems * rowHeightPx - layoutInfo.mainAxisItemSpacing +
            layoutInfo.beforeContentPadding + layoutInfo.afterContentPadding
        val scrollRangePx = contentHeightPx - layoutInfo.viewportSize.height
        if (scrollRangePx <= 0f || rowHeightPx <= 0f) return null
        val scrolledPx = state.firstVisibleItemIndex * rowHeightPx + state.firstVisibleItemScrollOffset
        return FastScrollMetrics(scrolledPx, scrollRangePx, 1, rowHeightPx, totalItems)
    }

    override suspend fun scrollToItem(index: Int, scrollOffsetPx: Int) = state.scrollToItem(index, scrollOffsetPx)
}

private fun FastScrollSource.readScrollFraction(): Float {
    val metrics = readScrollMetrics() ?: return 0f
    return (metrics.scrolledPx / metrics.scrollRangePx).coerceIn(0f, 1f)
}

private suspend fun FastScrollSource.scrollToFraction(fraction: Float) {
    val metrics = readScrollMetrics() ?: return
    val targetPx = fraction.coerceIn(0f, 1f) * metrics.scrollRangePx
    val lastRow = (metrics.totalItems - 1) / metrics.itemsPerRow
    val targetRow = (targetPx / metrics.rowHeightPx).toInt().coerceIn(0, lastRow)
    val rowOffsetPx = (targetPx - targetRow * metrics.rowHeightPx).roundToInt()
    scrollToItem(targetRow * metrics.itemsPerRow, rowOffsetPx)
}

@Composable
private fun rememberFastScrollModifier(scrollSource: FastScrollSource, bottomInset: Dp): Modifier {
    val density = LocalDensity.current
    val thumbWidthPx = with(density) { AppConstants.FAST_SCROLL_THUMB_WIDTH.toPx() }
    val thumbHeightPx = with(density) { AppConstants.FAST_SCROLL_THUMB_HEIGHT.toPx() }
    val thumbEndPaddingPx = with(density) { AppConstants.FAST_SCROLL_THUMB_END_PADDING.toPx() }
    val touchWidthPx = with(density) { AppConstants.FAST_SCROLL_TOUCH_WIDTH.toPx() }
    val bottomInsetPx = with(density) { bottomInset.toPx() }
    val thumbColor = MaterialTheme.colorScheme.primary

    // NaN while the thumb is not being dragged
    var draggedFraction by remember(scrollSource) { mutableFloatStateOf(Float.NaN) }
    val thumbAlpha = remember(scrollSource) { Animatable(0f) }

    fun readTrackLengthPx(containerHeightPx: Float) = (containerHeightPx - bottomInsetPx - thumbHeightPx).coerceAtLeast(0f)

    fun readThumbTopPx(containerHeightPx: Float): Float {
        val fraction = if (draggedFraction.isNaN()) scrollSource.readScrollFraction() else draggedFraction
        return fraction * readTrackLengthPx(containerHeightPx)
    }

    LaunchedEffect(scrollSource) {
        snapshotFlow { (scrollSource.isScrollInProgress || !draggedFraction.isNaN()) && scrollSource.canScroll }
            .distinctUntilChanged()
            .collectLatest { isActive ->
                if (isActive) {
                    thumbAlpha.animateTo(1f)
                } else {
                    delay(AppConstants.FAST_SCROLL_HIDE_DELAY_MS)
                    thumbAlpha.animateTo(0f)
                }
            }
    }

    // snapshotFlow conflates, so a fast drag only ever scrolls to the latest thumb position
    LaunchedEffect(scrollSource) {
        snapshotFlow { draggedFraction }
            .filter { !it.isNaN() }
            .collect { fraction -> scrollSource.scrollToFraction(fraction) }
    }

    // remembered so recompositions never hand pointerInput a new block mid-drag, which could
    // restart the gesture on some Compose versions
    return remember(scrollSource, thumbColor, thumbWidthPx, thumbHeightPx, thumbEndPaddingPx, touchWidthPx, bottomInsetPx) {
        Modifier
            .pointerInput(scrollSource) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val containerHeightPx = size.height.toFloat()
                    val inStrip = down.position.x >= size.width - touchWidthPx &&
                        down.position.y < containerHeightPx - bottomInsetPx
                    if (!inStrip || !scrollSource.canScroll) return@awaitEachGesture
                    val trackLengthPx = readTrackLengthPx(containerHeightPx)
                    if (trackLengthPx <= 0f) return@awaitEachGesture

                    val thumbTopPx = readThumbTopPx(containerHeightPx)
                    val isOnVisibleThumb = thumbAlpha.value > 0f &&
                        down.position.y in thumbTopPx..(thumbTopPx + thumbHeightPx)

                    // Anywhere else in the strip the down is left unconsumed, so taps and long-presses on the
                    // item underneath still work; the drag only starts once the finger moves mostly vertically
                    var startFraction: Float
                    if (isOnVisibleThumb) {
                        down.consume()
                        startFraction = thumbTopPx / trackLengthPx
                    } else {
                        val slop = viewConfiguration.touchSlop
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                            if (change.isConsumed || !change.pressed) return@awaitEachGesture
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            if (kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) >= kotlin.math.abs(dy)) return@awaitEachGesture
                            if (kotlin.math.abs(dy) > slop) {
                                change.consume()
                                // thumb centre under the finger
                                startFraction = ((change.position.y - thumbHeightPx / 2f) / trackLengthPx).coerceIn(0f, 1f)
                                break
                            }
                        }
                    }

                    var draggedDistancePx = 0f
                    val startTopPx = startFraction * trackLengthPx
                    draggedFraction = startFraction
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            event.changes.forEach { it.consume() }
                            if (!change.pressed) break
                            draggedDistancePx += change.position.y - change.previousPosition.y
                            draggedFraction = ((startTopPx + draggedDistancePx) / trackLengthPx).coerceIn(0f, 1f)
                        }
                    } finally {
                        draggedFraction = Float.NaN
                    }
                }
            }
            .drawWithContent {
                drawContent()
                val alpha = thumbAlpha.value
                if (alpha > 0f) {
                    drawRoundRect(
                        color = thumbColor,
                        topLeft = Offset(size.width - thumbEndPaddingPx - thumbWidthPx, readThumbTopPx(size.height)),
                        size = Size(thumbWidthPx, thumbHeightPx),
                        cornerRadius = CornerRadius(thumbWidthPx / 2f),
                        alpha = alpha,
                    )
                }
            }
    }
}
