package app.keepsake.gallery.ui.component.slideshow.slides

import org.junit.Assert.assertEquals
import org.junit.Test

class UpcomingImageIndicesTest {

    private fun upcoming(kinds: String, current: Int, count: Int = 2, lookAhead: Int = 5) =
        upcomingImageIndices(kinds.length, current, count, lookAhead) { kinds[it] == 'i' }

    @Test
    fun `takes the next photos after the current slide`() {
        assertEquals(listOf(1, 2), upcoming("iiiii", current = 0))
    }

    @Test
    fun `skips videos`() {
        assertEquals(listOf(2, 4), upcoming("ivivi", current = 0))
    }

    @Test
    fun `wraps around at the end like the slideshow`() {
        assertEquals(listOf(4, 0), upcoming("iiiii", current = 3))
    }

    @Test
    fun `never returns the current slide`() {
        assertEquals(listOf(1), upcoming("ii", current = 0))
        assertEquals(emptyList<Int>(), upcoming("i", current = 0))
    }

    @Test
    fun `a long run of videos ends the search`() {
        assertEquals(emptyList<Int>(), upcoming("ivvvvvvi", current = 0, lookAhead = 5))
    }

    @Test
    fun `count zero prefetches nothing`() {
        assertEquals(emptyList<Int>(), upcoming("iiii", current = 0, count = 0))
    }
}
