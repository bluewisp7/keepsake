package app.keepsake.gallery.ui.component.viewer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerTransitionTest {

    private val screen = Rect(0f, 0f, 1000f, 2000f)
    private val tolerance = 0.01f

    @Test
    fun `landscape media fits the width, centred vertically`() {
        val fitted = ViewerTransition.fitRect(2f, screen)

        assertEquals(Rect(0f, 750f, 1000f, 1250f), fitted)
    }

    @Test
    fun `wide media covers a square container, overflowing sideways`() {
        val square = Rect(0f, 0f, 100f, 100f)

        assertEquals(Rect(-50f, 0f, 150f, 100f), ViewerTransition.coverRect(2f, square))
    }

    @Test
    fun `tall media covers a square container, overflowing vertically`() {
        val square = Rect(0f, 0f, 100f, 100f)

        assertEquals(Rect(0f, -50f, 100f, 150f), ViewerTransition.coverRect(0.5f, square))
    }

    @Test
    fun `equal ratio cover returns the container`() {
        val square = Rect(10f, 20f, 110f, 120f)

        assertEquals(square, ViewerTransition.coverRect(1f, square))
    }

    @Test
    fun `tall media fits the height, centred horizontally`() {
        val fitted = ViewerTransition.fitRect(0.25f, screen)

        assertEquals(Rect(250f, 0f, 750f, 2000f), fitted)
    }

    @Test
    fun `layer transform maps the laid out rect onto the target`() {
        val laidOut = ViewerTransition.fitRect(2f, screen)
        val target = Rect(100f, 300f, 200f, 400f)

        val transform = ViewerTransition.layerTransform(laidOut, target, Size(screen.width, screen.height))

        // a corner of the laid out rect, drawn through the layer (pivot at the layer centre)
        val pivot = Offset(500f, 1000f)
        fun drawn(point: Offset) = Offset(
            pivot.x + (point.x - pivot.x) * transform.scaleX + transform.translationX,
            pivot.y + (point.y - pivot.y) * transform.scaleY + transform.translationY
        )
        val topLeft = drawn(laidOut.topLeft)
        val bottomRight = drawn(laidOut.bottomRight)
        assertEquals(target.left, topLeft.x, tolerance)
        assertEquals(target.top, topLeft.y, tolerance)
        assertEquals(target.right, bottomRight.x, tolerance)
        assertEquals(target.bottom, bottomRight.y, tolerance)
    }

    @Test
    fun `layer transform is identity when the target is the laid out rect`() {
        val laidOut = ViewerTransition.fitRect(0.5f, screen)

        assertEquals(LayerTransform(), ViewerTransition.layerTransform(laidOut, laidOut, Size(1000f, 2000f)))
    }

    @Test
    fun `lerp hits both ends`() {
        val start = Rect(0f, 0f, 10f, 10f)
        val stop = Rect(100f, 200f, 300f, 400f)

        assertEquals(start, ViewerTransition.lerp(start, stop, 0f))
        assertEquals(stop, ViewerTransition.lerp(start, stop, 1f))
    }

    @Test
    fun `dismiss needs a long drag or a fling in the drag direction`() {
        val minFling = 1000f
        assertFalse(ViewerTransition.shouldDismiss(100f, 0f, 2000f, minFling))
        assertTrue(ViewerTransition.shouldDismiss(400f, 0f, 2000f, minFling))
        assertTrue(ViewerTransition.shouldDismiss(-400f, 0f, 2000f, minFling))
        assertTrue(ViewerTransition.shouldDismiss(100f, 2000f, 2000f, minFling))
        assertFalse(ViewerTransition.shouldDismiss(100f, -2000f, 2000f, minFling))
    }

    @Test
    fun `background fades with the drag but never fully`() {
        assertEquals(1f, ViewerTransition.dismissBackgroundAlpha(0f, 2000f), tolerance)
        assertEquals(0.5f, ViewerTransition.dismissBackgroundAlpha(500f, 2000f), tolerance)
        assertEquals(0.15f, ViewerTransition.dismissBackgroundAlpha(-5000f, 2000f), tolerance)
    }

    @Test
    fun `tap zones split the width in thirds`() {
        assertEquals(TapZone.Start, ViewerTransition.tapZone(100f, 900f))
        assertEquals(TapZone.Middle, ViewerTransition.tapZone(450f, 900f))
        assertEquals(TapZone.End, ViewerTransition.tapZone(800f, 900f))
    }

    @Test
    fun `strip centres the current thumbnail and spaces the rest around its wider size`() {
        val width = 30f
        val expanded = 50f
        val gap = 2f
        assertEquals(0f, ViewerTransition.stripItemCenter(3, 3f, width, expanded, gap), tolerance)
        // next one: half the expanded one + gap + half its own width
        assertEquals(expanded / 2 + gap + width / 2, ViewerTransition.stripItemCenter(4, 3f, width, expanded, gap), tolerance)
        assertEquals(-(expanded / 2 + gap + width / 2), ViewerTransition.stripItemCenter(2, 3f, width, expanded, gap), tolerance)
        assertEquals(expanded, ViewerTransition.stripItemWidth(3, 3f, width, expanded), tolerance)
        assertEquals((width + expanded) / 2, ViewerTransition.stripItemWidth(4, 3.5f, width, expanded), tolerance)
    }

    @Test
    fun `strip halfway between two thumbnails keeps them touching with one gap`() {
        val width = 30f
        val expanded = 50f
        val gap = 2f
        val position = 3.5f
        val left = ViewerTransition.stripItemCenter(3, position, width, expanded, gap)
        val right = ViewerTransition.stripItemCenter(4, position, width, expanded, gap)
        val leftWidth = ViewerTransition.stripItemWidth(3, position, width, expanded)
        val rightWidth = ViewerTransition.stripItemWidth(4, position, width, expanded)
        assertEquals(gap, (right - rightWidth / 2) - (left + leftWidth / 2), tolerance)
    }

    @Test
    fun `playback time formats minutes and hours`() {
        assertEquals("0:00", formatPlaybackTime(0))
        assertEquals("1:05", formatPlaybackTime(65_000))
        assertEquals("1:01:01", formatPlaybackTime(3_661_000))
    }
}
