package app.keepsake.gallery.ui.component.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.utils.AppConstants
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

/**
 * Project: Keepsake
 * File: DragToSelect
 *
 * Long-press-then-drag range selection for a LazyVerticalGrid ([rememberGridDragToSelectModifier]),
 * a LazyColumn ([rememberListDragToSelectModifier]) or the Folders screen's LazyColumn of folders and
 * file rows ([rememberFolderDragToSelectModifier]). Apply the
 * returned modifier to the scrolling container itself (not to its items), after any fast-scroll
 * modifier, and give the items no long-click handler of their own, since the long press is
 * detected here.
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
): Modifier = rememberDragToSelectModifier(
    key = state,
    scrollBy = { state.scrollBy(it) },
    findItemIndexAt = { state.findItemIndexAt(it) },
    onRangeSelectionStart = onRangeSelectionStart,
    onRangeSelectionChange = onRangeSelectionChange,
    onRangeSelectionEnd = onRangeSelectionEnd,
    bottomInset = bottomInset,
)

/**
 * [rememberGridDragToSelectModifier] for a LazyColumn: indices are the list's item indices. With
 * [startWidth] a long press only starts a selection that far from the left edge (on the
 * thumbnail), so long presses on the tag chips keep their own meaning.
 */
@Composable
fun rememberListDragToSelectModifier(
    state: LazyListState,
    onRangeSelectionStart: (anchorIndex: Int) -> Boolean,
    onRangeSelectionChange: (anchorIndex: Int, currentIndex: Int) -> Unit,
    onRangeSelectionEnd: () -> Unit,
    startWidth: Dp = Dp.Infinity,
    bottomInset: Dp = AppConstants.BOTTOM_NAV_CONTENT_PADDING,
): Modifier = rememberDragToSelectModifier(
    key = state,
    canStartAt = with(LocalDensity.current) { startWidth.toPx() }.let { startWidthPx ->
        { position, _ -> position.x < startWidthPx }
    },
    scrollBy = { state.scrollBy(it) },
    findItemIndexAt = { state.findItemIndexAt(it) },
    onRangeSelectionStart = onRangeSelectionStart,
    onRangeSelectionChange = onRangeSelectionChange,
    onRangeSelectionEnd = onRangeSelectionEnd,
    bottomInset = bottomInset,
)

/**
 * Drag-to-select for the Folders screen: a LazyColumn whose rows are [entries], with
 * [filesPerRow] equal cells in a row of files. The range runs in reading order over every listed
 * file, on screen or not, so it can span several open folders and keeps the files that auto-scroll
 * has already moved out of view. Files of [selectedDirectoryUris] take no part.
 */
@Composable
fun rememberFolderDragToSelectModifier(
    state: LazyListState,
    entries: List<FolderEntry>,
    filesPerRow: Int,
    onRangeSelectionStart: (anchor: FileEntity) -> Unit,
    onRangeSelectionChange: (rangeFiles: List<FileEntity>) -> Unit,
    onRangeSelectionEnd: () -> Unit,
    selectedDirectoryUris: Set<String> = emptySet(),
    bottomInset: Dp = AppConstants.BOTTOM_NAV_CONTENT_PADDING,
): Modifier {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val drag = remember(state) { FolderSelectionDrag() }

    fun fileUnder(position: Offset): FileEntity? {
        val files = state.findItemIndexAt(position)?.let(entries::getOrNull)?.files.orEmpty()
        val width = state.layoutInfo.viewportSize.width
        if (files.isEmpty() || width <= 0) return null
        val fraction = (position.x / width).coerceIn(0f, 1f)
        val column = ((if (isRtl) 1f - fraction else fraction) * filesPerRow).toInt().coerceAtMost(filesPerRow - 1)
        return files.getOrNull(column)
    }

    return rememberDragToSelectModifier(
        key = state,
        scrollBy = { state.scrollBy(it) },
        findItemIndexAt = { position ->
            fileUnder(position)?.let { file ->
                // the long press that may start a gesture takes a fresh order; it then stays fixed, so
                // the gesture's indices keep meaning the same files if a folder reloads meanwhile
                if (!drag.isRunning) drag.order = FolderSelectionOrder(entries, selectedDirectoryUris)
                drag.order?.indexOf(file)
            }
        },
        onRangeSelectionStart = { anchorIndex ->
            val anchor = drag.order?.fileAt(anchorIndex)
            if (anchor != null) {
                drag.isRunning = true
                onRangeSelectionStart(anchor)
            }
            anchor != null
        },
        onRangeSelectionChange = { anchorIndex, currentIndex ->
            drag.order?.let { onRangeSelectionChange(it.filesBetween(anchorIndex, currentIndex)) }
        },
        onRangeSelectionEnd = {
            drag.isRunning = false
            drag.order = null
            onRangeSelectionEnd()
        },
        bottomInset = bottomInset,
    )
}

private class FolderSelectionDrag {
    var order: FolderSelectionOrder? = null
    var isRunning = false
}

/**
 * The gesture itself, shared by the variants above. [findItemIndexAt] maps a position in the
 * container's own coordinates to an item index; [scrollBy] scrolls the container for auto-scroll.
 */
@Composable
private fun rememberDragToSelectModifier(
    key: Any,
    canStartAt: (position: Offset, containerWidth: Int) -> Boolean = { _, _ -> true },
    scrollBy: suspend (Float) -> Unit,
    findItemIndexAt: (Offset) -> Int?,
    onRangeSelectionStart: (anchorIndex: Int) -> Boolean,
    onRangeSelectionChange: (anchorIndex: Int, currentIndex: Int) -> Unit,
    onRangeSelectionEnd: () -> Unit,
    bottomInset: Dp,
): Modifier {
    val currentScrollBy by rememberUpdatedState(scrollBy)
    val currentFindItemIndexAt by rememberUpdatedState(findItemIndexAt)
    val currentCanStartAt by rememberUpdatedState(canStartAt)
    val hapticFeedback = LocalHapticFeedback.current
    val currentOnRangeSelectionStart by rememberUpdatedState(onRangeSelectionStart)
    val currentOnRangeSelectionChange by rememberUpdatedState(onRangeSelectionChange)
    val currentOnRangeSelectionEnd by rememberUpdatedState(onRangeSelectionEnd)

    val density = LocalDensity.current
    val autoScrollEdgePx = with(density) { AppConstants.DRAG_SELECT_AUTO_SCROLL_EDGE.toPx() }
    val autoScrollMaxStepPx = with(density) { AppConstants.DRAG_SELECT_AUTO_SCROLL_MAX_STEP.toPx() }
    val bottomInsetPx = with(density) { bottomInset.toPx() }

    val selectionDrag = remember(key) { SelectionDrag() }

    fun selectItemUnderPointer() {
        val index = currentFindItemIndexAt(selectionDrag.pointerPosition) ?: return
        if (index != selectionDrag.currentIndex) {
            selectionDrag.currentIndex = index
            currentOnRangeSelectionChange(selectionDrag.anchorIndex, index)
        }
    }

    LaunchedEffect(key, selectionDrag) {
        snapshotFlow { selectionDrag.autoScrollStepPx != 0f }.collectLatest { isAutoScrolling ->
            while (isAutoScrolling) {
                withFrameNanos { }
                currentScrollBy(selectionDrag.autoScrollStepPx)
                // items move under a still finger, so the range has to follow the scroll too
                selectItemUnderPointer()
            }
        }
    }

    // remembered so a recomposition mid-drag (the selection changes on every new item) never hands
    // pointerInput a new block, which could restart the gesture on some Compose versions
    return remember(key, selectionDrag, hapticFeedback, autoScrollEdgePx, autoScrollMaxStepPx, bottomInsetPx) {
        Modifier.pointerInput(key) {
            awaitEachGesture {
                // listens in the Initial pass so the press is seen before the items' click handling
                // consumes it; a press already consumed by an outer fast-scroll thumb is skipped
                val down = awaitFirstDown(pass = PointerEventPass.Initial)
                val longPress = awaitLongPressInInitialPass(down) ?: return@awaitEachGesture
                if (!currentCanStartAt(longPress.position, size.width)) return@awaitEachGesture
                val anchorIndex = currentFindItemIndexAt(longPress.position) ?: return@awaitEachGesture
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

/** Index of the list item under [position] (in the list's own coordinates), or null over empty space. */
private fun LazyListState.findItemIndexAt(position: Offset): Int? {
    val layoutInfo = layoutInfo
    val y = position.y.roundToInt() + layoutInfo.viewportStartOffset
    return layoutInfo.visibleItemsInfo.firstOrNull { item ->
        y >= item.offset && y < item.offset + item.size
    }?.index
}
