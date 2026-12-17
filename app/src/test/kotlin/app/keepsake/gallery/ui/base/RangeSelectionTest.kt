package app.keepsake.gallery.ui.base

import org.junit.Assert.assertEquals
import org.junit.Test

class RangeSelectionTest {

    @Test
    fun selectingRangeKeepsEarlierSelectionAndAddsRangeOnce() {
        val result = applyRangeSelection(listOf("a", "x"), listOf("x", "b", "c"), isSelecting = true)
        assertEquals(listOf("a", "x", "b", "c"), result)
    }

    @Test
    fun shrinkingRangeRestoresStateFromBeforeGesture() {
        val before = listOf("x")
        val wide = applyRangeSelection(before, listOf("a", "b", "c"), isSelecting = true)
        assertEquals(listOf("x", "a", "b", "c"), wide)

        // recomputed from the snapshot, not from the wide result
        val narrowed = applyRangeSelection(before, listOf("a"), isSelecting = true)
        assertEquals(listOf("x", "a"), narrowed)
    }

    @Test
    fun deselectingRangeRemovesOnlyRangeItems() {
        val result = applyRangeSelection(listOf("a", "b", "c", "d"), listOf("b", "c"), isSelecting = false)
        assertEquals(listOf("a", "d"), result)
    }

    @Test
    fun emptyRangeLeavesSelectionUnchanged() {
        assertEquals(listOf("a"), applyRangeSelection(listOf("a"), emptyList(), isSelecting = true))
        assertEquals(listOf("a"), applyRangeSelection(listOf("a"), emptyList(), isSelecting = false))
    }
}
