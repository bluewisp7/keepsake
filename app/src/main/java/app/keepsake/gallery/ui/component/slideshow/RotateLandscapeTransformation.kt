package app.keepsake.gallery.ui.component.slideshow

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import androidx.core.graphics.createBitmap
import coil.size.Size
import coil.transform.Transformation

/**
 * Coil transformation that rotates landscape images (width > height) 90° (clockwise,
 * or counter-clockwise when [clockwise] is false) so they fill a portrait screen. Only applies when [enabled] is true.
 */
class RotateLandscapeTransformation(
    private val enabled: Boolean,
    private val clockwise: Boolean = true
) : Transformation {

    override val cacheKey: String = "RotateLandscapeTransformation(enabled=$enabled,clockwise=$clockwise)"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        if (!enabled || input.width <= input.height) {
            return input
        }
        // CW: (0,0)-(w,h) maps to (h,0)-(0,w), so translate by (h,0) to fit output.
        // CCW: (0,0)-(w,h) maps to (0,0)-(h,-w), so translate by (0,w) to fit output.
        val matrix = Matrix().apply {
            if (clockwise) {
                postRotate(90f)
                postTranslate(input.height.toFloat(), 0f)
            } else {
                postRotate(-90f)
                postTranslate(0f, input.width.toFloat())
            }
        }
        val config = input.config ?: Bitmap.Config.ARGB_8888
        val rotated = createBitmap(input.height, input.width, config)
        Canvas(rotated).drawBitmap(input, matrix, null)
        return rotated
    }

    override fun equals(other: Any?): Boolean =
        other is RotateLandscapeTransformation &&
            other.enabled == enabled && other.clockwise == clockwise

    override fun hashCode(): Int = 31 * enabled.hashCode() + clockwise.hashCode()
}
