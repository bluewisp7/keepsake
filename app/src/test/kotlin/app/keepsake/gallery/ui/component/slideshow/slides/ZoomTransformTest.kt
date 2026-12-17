package app.keepsake.gallery.ui.component.slideshow.slides

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import app.keepsake.gallery.utils.AppConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ZoomTransformTest {

    private val containerSize = IntSize(1000, 2000)
    private val tolerance = 0.001f

    @Test
    fun `zoom is clamped between 1x and the max zoom`() {
        assertEquals(1f, ZoomTransform().zoomedAndPanned(0.5f, Offset.Zero, containerSize).scale, tolerance)
        assertEquals(
            AppConstants.VIEWER_MAX_ZOOM,
            ZoomTransform().zoomedAndPanned(100f, Offset.Zero, containerSize).scale,
            tolerance
        )
    }

    @Test
    fun `pan is kept within the zoomed image bounds`() {
        val zoomed = ZoomTransform(scale = 2f).zoomedAndPanned(1f, Offset(5000f, -5000f), containerSize)

        assertEquals(500f, zoomed.offsetX, tolerance)
        assertEquals(-1000f, zoomed.offsetY, tolerance)
    }

    @Test
    fun `no pan at 1x`() {
        val panned = ZoomTransform().zoomedAndPanned(1f, Offset(300f, 300f), containerSize)

        assertEquals(0f, panned.offsetX, tolerance)
        assertEquals(0f, panned.offsetY, tolerance)
    }

    @Test
    fun `double tap zooms in around the tap and back out`() {
        val zoomedIn = ZoomTransform().toggledDoubleTapZoom(Offset(600f, 1000f), containerSize)

        assertEquals(AppConstants.VIEWER_DOUBLE_TAP_ZOOM, zoomedIn.scale, tolerance)
        // tap 100px right of centre: offset moves the image left so that point stays under the finger
        assertEquals(-100f * (AppConstants.VIEWER_DOUBLE_TAP_ZOOM - 1f), zoomedIn.offsetX, tolerance)
        assertEquals(0f, zoomedIn.offsetY, tolerance)

        val zoomedOut = zoomedIn.toggledDoubleTapZoom(Offset(600f, 1000f), containerSize)
        assertFalse(zoomedOut.isZoomed)
        assertEquals(1f, zoomedOut.scale, tolerance)
        assertEquals(0f, zoomedOut.offsetX, tolerance)
        assertEquals(0f, zoomedOut.offsetY, tolerance)
    }
}
