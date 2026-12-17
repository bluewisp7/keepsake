package app.keepsake.gallery.ui.component.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.utils.AppConstants
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

/**
 * Project: Keepsake
 * File: DragToSelect
 *
 * Long-press-then-drag range selection for a LazyVerticalGrid ([rememberGridDragToSelectModifier]),
 * a LazyColumn ([rememberListDragToSelectModifier]) or a plain scrolling column of file cells such
 * as the folder screens ([rememberScrollDragToSelectModifier] with [DragSelectTargets]). Apply the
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
 * [startsOnLeftHalfOnly] a long press only starts a selection on the left half of a row (the
 * thumbnail), so long presses on the right half (tag chips) keep their own meaning.
 */
@Composable
fun rememberListDragToSelectModifier(
    state: LazyListState,
    onRangeSelectionStart: (anchorIndex: Int) -> Boolean,
    onRangeSelectionChange: (anchorIndex: Int, currentIndex: Int) -> Unit,
    onRangeSelectionEnd: () -> Unit,
    startsOnLeftHalfOnly: Boolean = false,
    bottomInset: Dp = AppConstants.BOTTOM_NAV_CONTENT_PADDING,
): Modifier = rememberDragToSelectModifier(
    key = state,
    canStartAt = { position, width -> !startsOnLeftHalfOnly || position.x < width / 2f },
    scrollBy = { state.scrollBy(it) },
    findItemIndexAt = { state.findItemIndexAt(it) },
    onRangeSelectionStart = onRangeSelectionStart,
    onRangeSelectionChange = onRangeSelectionChange,
    onRangeSelectionEnd = onRangeSelectionEnd,
    bottomInset = bottomInset,
)

/**
 * Drag-to-select for a non-lazy column scrolled by [scrollState] whose file cells carry
 * [Modifier.dragSelectTarget] with the same [targets]. The range runs in reading order (top to
 * bottom, then left to right) over the cells on screen when the gesture starts, so it can span
 * several open folders. Apply it to the scrolling column, before verticalScroll.
 */
@Composable
fun rememberScrollDragToSelectModifier(
    scrollState: ScrollState,
    targets: DragSelectTargets,
    onRangeSelectionStart: (anchor: FileEntity) -> Unit,
    onRangeSelectionChange: (rangeFiles: List<FileEntity>) -> Unit,
    onRangeSelectionEnd: () -> Unit,
    bottomInset: Dp = AppConstants.BOTTOM_NAV_CONTENT_PADDING,
): Modifier = rememberDragToSelectModifier(
    key = targets,
    scrollBy = { scrollState.scrollBy(it) },
    findItemIndexAt = { targets.indexAt(it) },
    onRangeSelectionStart = { anchorIndex ->
        val anchor = targets.fileAt(anchorIndex)
        if (anchor != null) {
            targets.isGestureRunning = true
            onRangeSelectionStart(anchor)
        }
        anchor != null
    },
    onRangeSelectionChange = { anchorIndex, currentIndex ->
        onRangeSelectionChange(targets.filesBetween(anchorIndex, currentIndex))
    },
    onRangeSelectionEnd = {
        targets.isGestureRunning = false
        onRangeSelectionEnd()
    },
    bottomInset = bottomInset,
).then(Modifier.onGloballyPositioned { targets.containerCoordinates = it })

/**
 * Where the file cells of a non-lazy scrolling column are on screen, for
 * [rememberScrollDragToSelectModifier]. Cells report themselves with [Modifier.dragSelectTarget].
 */
class DragSelectTargets {
    private class Target(val file: FileEntity, var visibleBounds: Rect, var position: Offset)

    private val targets = LinkedHashMap<String, Target>()
    // reading-order snapshot taken when a gesture starts; indices of the gesture refer to it
    private var ordered: List<Target> = emptyList()
    internal var containerCoordinates: LayoutCoordinates? = null
    // while true the snapshot stays fixed, so the gesture's indices keep meaning the same cells
    internal var isGestureRunning = false

    internal fun update(file: FileEntity, coordinates: LayoutCoordinates) {
        val visibleBounds = coordinates.boundsInRoot()
        val position = coordinates.positionInRoot()
        val target = targets[file.fileId]
        if (target == null || target.file != file) {
            targets[file.fileId] = Target(file, visibleBounds, position)
        } else {
            target.visibleBounds = visibleBounds
            target.position = position
        }
    }

    internal fun remove(file: FileEntity) {
        if (targets[file.fileId]?.file == file) targets.remove(file.fileId)
    }

    private fun snapshotOrder() {
        ordered = targets.values.sortedWith(compareBy({ it.position.y }, { it.position.x }))
    }

    /** Index in the snapshot of the cell under [localPosition] (in the container's coordinates). */
    internal fun indexAt(localPosition: Offset): Int? {
        val container = containerCoordinates?.takeIf { it.isAttached } ?: return null
        val rootPosition = container.localToRoot(localPosition)
        // the long press that may start a gesture looks in a fresh snapshot of the cells
        if (!isGestureRunning) snapshotOrder()
        return ordered.indexOfFirst { it.visibleBounds.contains(rootPosition) }.takeIf { it >= 0 }
    }

    internal fun fileAt(index: Int): FileEntity? = ordered.getOrNull(index)?.file

    internal fun filesBetween(fromIndex: Int, toIndex: Int): List<FileEntity> {
        if (ordered.isEmpty()) return emptyList()
        val first = minOf(fromIndex, toIndex).coerceAtLeast(0)
        val last = maxOf(fromIndex, toIndex).coerceAtMost(ordered.lastIndex)
        return if (first > last) emptyList() else ordered.subList(first, last + 1).map { it.file }
    }
}

/** Marks a file cell as a drag-to-select target of [targets] (see [rememberScrollDragToSelectModifier]). */
@Composable
fun Modifier.dragSelectTarget(targets: DragSelectTargets?, file: FileEntity): Modifier {
    if (targets == null) return this
    DisposableEffect(targets, file) {
        onDispose { targets.remove(file) }
    }
    return this.onGloballyPositioned { targets.update(file, it) }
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
