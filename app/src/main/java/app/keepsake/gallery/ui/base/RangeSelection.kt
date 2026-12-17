package app.keepsake.gallery.ui.base

/**
 * Project: Keepsake
 * File: RangeSelection
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * Selection while a drag-to-select gesture covers [range]: [selectionBeforeGesture] with every
 * item of [range] added, or removed when [isSelecting] is false. Recomputing from the snapshot
 * on every change is what lets dragging back shrink the range — items that leave it return to
 * whatever state they had before the gesture.
 */
fun <T> applyRangeSelection(selectionBeforeGesture: List<T>, range: List<T>, isSelecting: Boolean): List<T> {
    if (isSelecting) {
        val alreadyIncluded = selectionBeforeGesture.toHashSet()
        return selectionBeforeGesture + range.filter { alreadyIncluded.add(it) }
    }
    val deselected = range.toHashSet()
    return selectionBeforeGesture.filterNot { it in deselected }
}
