package app.keepsake.gallery.ui.component.slideshow.slides

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.IntSize
import app.keepsake.gallery.utils.AppConstants

/**
 * Project: Keepsake
 * File: ViewerZoomGestures
 *
 * Pinch / double-tap zoom and zoomed panning for [ImageSlide] when it is shown in the in-app
 * viewer, where zooming must work directly instead of behind the slideshow's long-press pause.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** Zoom level and pan offset (in px, relative to the centred image) of a zoomable image. */
internal data class ZoomTransform(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
) {
    val isZoomed: Boolean get() = scale > 1f

    fun zoomedAndPanned(zoom: Float, pan: Offset, containerSize: IntSize): ZoomTransform {
        val newScale = (scale * zoom).coerceIn(1f, AppConstants.VIEWER_MAX_ZOOM)
        return copy(scale = newScale).withPan(offsetX + pan.x, offsetY + pan.y, containerSize)
    }

    /** Zooms in around [tap] when at 1x, otherwise resets to 1x. */
    fun toggledDoubleTapZoom(tap: Offset, containerSize: IntSize): ZoomTransform {
        if (isZoomed) return ZoomTransform()
        val newScale = AppConstants.VIEWER_DOUBLE_TAP_ZOOM
        // graphicsLayer scales around the centre, so this offset keeps the tapped point under the finger
        val fromCentreX = tap.x - containerSize.width / 2f
        val fromCentreY = tap.y - containerSize.height / 2f
        return ZoomTransform(scale = newScale)
            .withPan(-fromCentreX * (newScale - 1f), -fromCentreY * (newScale - 1f), containerSize)
    }

    private fun withPan(x: Float, y: Float, containerSize: IntSize): ZoomTransform {
        val maxOffsetX = (containerSize.width * (scale - 1f)) / 2f
        val maxOffsetY = (containerSize.height * (scale - 1f)) / 2f
        return copy(
            offsetX = x.coerceIn(-maxOffsetX, maxOffsetX),
            offsetY = y.coerceIn(-maxOffsetY, maxOffsetY)
        )
    }
}

/**
 * Pinch zoom, zoomed panning and double-tap zoom, for use after the image's graphicsLayer.
 * At 1x a single-finger drag is left unconsumed so a surrounding pager can still swipe to the
 * next item; a second finger turns it into a pinch, and once zoomed in single-finger drags pan
 * the image instead. Double tap only zooms in from 1x, so the tap point is in screen space.
 */
internal fun Modifier.viewerZoomGestures(
    readTransform: () -> ZoomTransform,
    applyTransform: (ZoomTransform) -> Unit
): Modifier = this
    .pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            do {
                val event = awaitPointerEvent()
                val isMultiTouch = event.changes.count { it.pressed } >= 2
                val transform = readTransform()
                if (isMultiTouch || transform.isZoomed) {
                    val zoom = event.calculateZoom()
                    // this runs inside the image's graphicsLayer, so pointer deltas arrive divided by
                    // the current scale; scaling them back keeps the image moving with the finger
                    val pan = event.calculatePan() * transform.scale
                    if (zoom != 1f || pan != Offset.Zero) {
                        applyTransform(transform.zoomedAndPanned(zoom, pan, size))
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }
    .pointerInput(Unit) {
        detectTapGestures(
            onDoubleTap = { tap -> applyTransform(readTransform().toggledDoubleTapZoom(tap, size)) }
        )
    }
