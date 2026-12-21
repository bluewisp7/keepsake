package app.keepsake.gallery.ui.icons

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Project: Keepsake
 * File: KeepsakeIconBuilder
 *
 * The few drawing tools every icon in [KeepsakeIcons] is made of, so stroke, caps and grid
 * cannot differ between icons. Colours are placeholders: Icon() tints the whole shape.
 */
internal class KeepsakeIconBuilder(name: String, autoMirror: Boolean) {

    private val brush = SolidColor(Color.Black)
    private val vector = ImageVector.Builder(
        name = name,
        defaultWidth = ICON_GRID.dp,
        defaultHeight = ICON_GRID.dp,
        viewportWidth = ICON_GRID,
        viewportHeight = ICON_GRID,
        autoMirror = autoMirror,
    )

    /** An outline along [pathData]. */
    fun line(pathData: String) = addShape(pathData, fill = null, stroke = brush)

    /**
     * A filled shape with the same outline as [line], so a filled twin has the exact silhouette
     * of its outlined icon. A nested subpath is a hole, narrowed by half a stroke on every side.
     */
    fun solid(pathData: String) = addShape(pathData, fill = brush, stroke = brush)

    /** An outlined circle, [radius] measured to the middle of the stroke. */
    fun ring(centerX: Float, centerY: Float, radius: Float) = line(circle(centerX, centerY, radius))

    /** A filled circle, [radius] measured to its edge; no stroke, which tears on circles this small. */
    fun dot(centerX: Float, centerY: Float, radius: Float) =
        addShape(circle(centerX, centerY, radius), fill = brush, stroke = null)

    fun build(): ImageVector = vector.build()

    private fun addShape(pathData: String, fill: Brush?, stroke: Brush?) {
        vector.addPath(
            pathData = addPathNodes(pathData),
            pathFillType = PathFillType.EvenOdd,
            fill = fill,
            stroke = stroke,
            strokeLineWidth = ICON_STROKE,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }

    private fun circle(centerX: Float, centerY: Float, radius: Float): String {
        val diameter = radius * 2
        return "M${centerX - radius} ${centerY}a$radius $radius 0 1 0 $diameter 0a$radius $radius 0 1 0 -$diameter 0z"
    }
}

private const val ICON_GRID = 24f
private const val ICON_STROKE = 2f

/** Built on first use and kept: `val Folder by keepsakeIcon("Folder") { line("M…") }`. */
internal fun keepsakeIcon(
    name: String,
    autoMirror: Boolean = false,
    draw: KeepsakeIconBuilder.() -> Unit,
): Lazy<ImageVector> = lazy(LazyThreadSafetyMode.PUBLICATION) {
    KeepsakeIconBuilder(name, autoMirror).apply(draw).build()
}
