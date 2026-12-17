package app.keepsake.gallery.ui.component.viewer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import app.keepsake.gallery.utils.AppConstants
import kotlin.math.abs
import kotlin.math.sign

/**
 * Project: Keepsake
 * File: ViewerTransition
 *
 * Geometry behind the viewer's open/close and swipe-to-dismiss motion. Kept free of Compose
 * runtime so it can be unit-tested.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** Scale and translation a graphicsLayer (pivot at its centre) needs to move content. */
data class LayerTransform(
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val translationX: Float = 0f,
    val translationY: Float = 0f
)

/** Where a double tap on a video lands: the outer thirds seek, the middle one zooms. */
enum class TapZone { Start, Middle, End }

object ViewerTransition {

    /** The rect media of [aspectRatio] (width / height) takes when fitted and centred in [container]. */
    fun fitRect(aspectRatio: Float, container: Rect): Rect {
        if (aspectRatio <= 0f || container.width <= 0f || container.height <= 0f) return container
        val containerRatio = container.width / container.height
        val size = if (aspectRatio > containerRatio) {
            Size(container.width, container.width / aspectRatio)
        } else {
            Size(container.height * aspectRatio, container.height)
        }
        return Rect(
            offset = Offset(
                container.center.x - size.width / 2f,
                container.center.y - size.height / 2f
            ),
            size = size
        )
    }

    /** The rect of [aspectRatio] (width / height), centred on [container], that just covers it (crop geometry). */
    fun coverRect(aspectRatio: Float, container: Rect): Rect {
        if (aspectRatio <= 0f || container.width <= 0f || container.height <= 0f) return container
        val containerRatio = container.width / container.height
        val size = if (aspectRatio > containerRatio) {
            Size(container.height * aspectRatio, container.height)
        } else {
            Size(container.width, container.width / aspectRatio)
        }
        return Rect(
            offset = Offset(
                container.center.x - size.width / 2f,
                container.center.y - size.height / 2f
            ),
            size = size
        )
    }

    fun lerp(start: Rect, stop: Rect, fraction: Float): Rect = Rect(
        left = start.left + (stop.left - start.left) * fraction,
        top = start.top + (stop.top - start.top) * fraction,
        right = start.right + (stop.right - start.right) * fraction,
        bottom = start.bottom + (stop.bottom - start.bottom) * fraction
    )

    /**
     * The layer transform that draws content laid out at [laidOutRect] (the full-screen fitted
     * media) inside [targetRect] instead, for a layer of [layerSize] scaled around its centre.
     */
    fun layerTransform(laidOutRect: Rect, targetRect: Rect, layerSize: Size): LayerTransform {
        if (laidOutRect.width <= 0f || laidOutRect.height <= 0f) return LayerTransform()
        val scaleX = targetRect.width / laidOutRect.width
        val scaleY = targetRect.height / laidOutRect.height
        val pivot = Offset(layerSize.width / 2f, layerSize.height / 2f)
        // a point p of the layer is drawn at pivot + (p - pivot) * scale + translation
        return LayerTransform(
            scaleX = scaleX,
            scaleY = scaleY,
            translationX = targetRect.center.x - pivot.x - (laidOutRect.center.x - pivot.x) * scaleX,
            translationY = targetRect.center.y - pivot.y - (laidOutRect.center.y - pivot.y) * scaleY
        )
    }

    /** Background opacity while the media is dragged [offsetY] px away in a viewport [height] px tall. */
    fun dismissBackgroundAlpha(offsetY: Float, height: Float): Float {
        if (height <= 0f) return 1f
        val fadeDistance = height * AppConstants.VIEWER_DISMISS_FADE_DISTANCE_FRACTION
        return (1f - abs(offsetY) / fadeDistance).coerceIn(AppConstants.VIEWER_DISMISS_MIN_BACKGROUND_ALPHA, 1f)
    }

    /**
     * Whether releasing a dismiss drag at [offsetY] with [velocityY] (px/s) closes the viewer: far
     * enough, or flung fast in the direction it was dragged.
     */
    fun shouldDismiss(offsetY: Float, velocityY: Float, height: Float, minFlingVelocity: Float): Boolean {
        if (abs(offsetY) > height * AppConstants.VIEWER_DISMISS_DISTANCE_FRACTION) return true
        val flungAway = abs(velocityY) > minFlingVelocity && (offsetY == 0f || sign(velocityY) == sign(offsetY))
        return flungAway
    }

    fun tapZone(x: Float, width: Float): TapZone = when {
        width <= 0f -> TapZone.Middle
        x < width / 3f -> TapZone.Start
        x > width * 2f / 3f -> TapZone.End
        else -> TapZone.Middle
    }

    /**
     * Horizontal centre (relative to the strip's centre line) of thumbnail [index] in the bottom
     * strip when the pager is at fractional [position]. The thumbnail nearest [position] widens
     * from [itemWidth] to [expandedWidth], and the others make room for it.
     */
    fun stripItemCenter(
        index: Int,
        position: Float,
        itemWidth: Float,
        expandedWidth: Float,
        gap: Float
    ): Float {
        val distance = index - position
        val expansionShift = (expandedWidth - itemWidth) / 2f * abs(distance).coerceAtMost(1f)
        return distance * (itemWidth + gap) + sign(distance) * expansionShift
    }

    /** Width of strip thumbnail [index] at fractional pager [position]. */
    fun stripItemWidth(index: Int, position: Float, itemWidth: Float, expandedWidth: Float): Float {
        val expansion = (1f - abs(index - position)).coerceIn(0f, 1f)
        return itemWidth + (expandedWidth - itemWidth) * expansion
    }
}
