package app.keepsake.gallery.ui.component.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import app.keepsake.gallery.utils.AppConstants
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

/**
 * Project: Keepsake
 * File: DragToSelect
 *
 * Long-press-then-drag range selection for a LazyVerticalGrid. Apply the returned modifier
 * to the grid itself (not to its items), after any fast-scroll modifier, and give the items
 * no long-click handler of their own, since the long press is detected here.
 *
 * Gesture: a long press on an item calls [onRangeSelectionStart] with its index (returning
 * false aborts, e.g. for a footer item) and ticks haptic feedback. From then on the gesture
 * owns the pointer — every event is consumed in the Initial pass, before the grid's own
 * scrolling and the items' click handling see it, so the grid does not scroll with the
 * finger and lifting it does not also count as a tap. Each time the finger crosses onto
 * another item [onRangeSelectionChange] gets the anchor and current index; near the top
 * or bottom edge the grid auto-scrolls. Moving before the long-press timeout lets the grid
 * scroll as usual and cancels the long press, so plain scrolling is unaffected.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun rememberGridDragToSelectModifier(
    state: LazyGridState,
    onRangeSelectionStart: (anchorIndex: Int) -> Boolean,
    onRangeSelectionChange: (anchorIndex: Int, currentIndex: Int) -> Unit,
    onRangeSelectionEnd: () -> Unit,
    bottomInset: Dp = AppConstants.BOTTOM_NAV_CONTENT_PADDING,
): Modifier {
    val hapticFeedback = LocalHapticFeedback.current
    val currentOnRangeSelectionStart by rememberUpdatedState(onRangeSelectionStart)
    val currentOnRangeSelectionChange by rememberUpdatedState(onRangeSelectionChange)
    val currentOnRangeSelectionEnd by rememberUpdatedState(onRangeSelectionEnd)

    val density = LocalDensity.current
    val autoScrollEdgePx = with(density) { AppConstants.DRAG_SELECT_AUTO_SCROLL_EDGE.toPx() }
    val autoScrollMaxStepPx = with(density) { AppConstants.DRAG_SELECT_AUTO_SCROLL_MAX_STEP.toPx() }
    val bottomInsetPx = with(density) { bottomInset.toPx() }

    val selectionDrag = remember(state) { SelectionDrag() }

    fun selectItemUnderPointer() {
        val index = state.findItemIndexAt(selectionDrag.pointerPosition) ?: return
        if (index != selectionDrag.currentIndex) {
            selectionDrag.currentIndex = index
            currentOnRangeSelectionChange(selectionDrag.anchorIndex, index)
        }
    }

    LaunchedEffect(state, selectionDrag) {
        snapshotFlow { selectionDrag.autoScrollStepPx != 0f }.collectLatest { isAutoScrolling ->
            while (isAutoScrolling) {
                withFrameNanos { }
                state.scrollBy(selectionDrag.autoScrollStepPx)
                // items move under a still finger, so the range has to follow the scroll too
                selectItemUnderPointer()
            }
        }
    }

    // remembered so a recomposition mid-drag (the selection changes on every new item) never hands
    // pointerInput a new block, which could restart the gesture on some Compose versions
    return remember(state, selectionDrag, hapticFeedback, autoScrollEdgePx, autoScrollMaxStepPx, bottomInsetPx) {
        Modifier.pointerInput(state) {
            awaitEachGesture {
                // listens in the Initial pass so the press is seen before the items' click handling
                // consumes it; a press already consumed by an outer fast-scroll thumb is skipped
                val down = awaitFirstDown(pass = PointerEventPass.Initial)
                val longPress = awaitLongPressInInitialPass(down) ?: return@awaitEachGesture
                val anchorIndex = state.findItemIndexAt(longPress.position) ?: return@awaitEachGesture
                if (!currentOnRangeSelectionStart(anchorIndex)) return@awaitEachGesture
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                selectionDrag.anchorIndex = anchorIndex
                selectionDrag.currentIndex = anchorIndex
                selectionDrag.pointerPosition = longPress.position
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == longPress.id } ?: break
                        event.changes.forEach { it.consume() }
                        if (!change.pressed) break
                        selectionDrag.pointerPosition = change.position
                        selectionDrag.autoScrollStepPx = calculateAutoScrollStep(
                            pointerY = change.position.y,
                            visibleTopPx = 0f,
                            visibleBottomPx = size.height - bottomInsetPx,
                            edgePx = autoScrollEdgePx,
                            maxStepPx = autoScrollMaxStepPx,
                        )
                        selectItemUnderPointer()
                    }
                } finally {
                    selectionDrag.autoScrollStepPx = 0f
                    currentOnRangeSelectionEnd()
                }
            }
        }
    }
}

/**
 * Waits out the long-press timeout for [down] in the Initial pass and returns the pointer's last
 * change if it is still held near where it went down, or null if it lifted, moved past touch slop
 * or a second finger came down. awaitLongPressOrCancellation can't be used here: it reads the
 * Main pass, where the item's own click handler has already consumed the press, so it cancelled
 * every long press and the lift opened the file instead of selecting it.
 */
private suspend fun AwaitPointerEventScope.awaitLongPressInInitialPass(down: PointerInputChange): PointerInputChange? {
    var lastChange = down
    val touchSlop = viewConfiguration.touchSlop
    // non-null (Unit) when the press ended early; null when the timeout ran out with it still held
    val endedEarly = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        var isStillHeld = true
        while (isStillHeld) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id }
            isStillHeld = event.changes.size == 1 && change != null && change.pressed &&
                (change.position - down.position).getDistance() <= touchSlop
            if (change != null) lastChange = change
        }
    }
    return if (endedEarly == null) lastChange else null
}

private class SelectionDrag {
    var anchorIndex = -1
    var currentIndex = -1
    var pointerPosition = Offset.Zero
    var autoScrollStepPx by mutableFloatStateOf(0f)
}

/** Scroll step for this frame: grows linearly from 0 at the inner edge of the zone to [maxStepPx] at the edge itself. */
private fun calculateAutoScrollStep(
    pointerY: Float,
    visibleTopPx: Float,
    visibleBottomPx: Float,
    edgePx: Float,
    maxStepPx: Float,
): Float {
    val topZoneEnd = visibleTopPx + edgePx
    val bottomZoneStart = visibleBottomPx - edgePx
    return when {
        pointerY < topZoneEnd -> -maxStepPx * ((topZoneEnd - pointerY) / edgePx).coerceAtMost(1f)
        pointerY > bottomZoneStart -> maxStepPx * ((pointerY - bottomZoneStart) / edgePx).coerceAtMost(1f)
        else -> 0f
    }
}

/** Index of the item under [position] (in the grid's own coordinates), or null over a gap or empty space. */
private fun LazyGridState.findItemIndexAt(position: Offset): Int? {
    val layoutInfo = layoutInfo
    // item offsets are relative to the viewport start, which sits before any top content padding
    val x = position.x.roundToInt()
    val y = position.y.roundToInt() + layoutInfo.viewportStartOffset
    return layoutInfo.visibleItemsInfo.firstOrNull { item ->
        x >= item.offset.x && x < item.offset.x + item.size.width &&
            y >= item.offset.y && y < item.offset.y + item.size.height
    }?.index
}
