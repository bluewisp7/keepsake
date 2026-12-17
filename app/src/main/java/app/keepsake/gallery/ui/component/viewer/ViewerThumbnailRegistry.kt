package app.keepsake.gallery.ui.component.viewer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo

/**
 * Project: Keepsake
 * File: ViewerThumbnailRegistry
 *
 * Where each on-screen thumbnail is, so the viewer can grow media out of the tapped thumbnail and
 * fly it back into the current one on close. Thumbnails register through
 * [Modifier.viewerThumbnail]; registering only stores a reference, it does no work per frame.
 * The thumbnail of the item in view is hidden while the viewer is open, as the viewer "holds" it.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** How a thumbnail draws its media inside its own bounds. */
enum class ViewerThumbnailScale {
    /** The thumbnail bitmap is cropped to fill the bounds, as in the grids and lists. */
    Crop,

    /** The media is fitted inside the bounds with its real aspect ratio, as in the Tagger. */
    FitMedia
}

/** A thumbnail's bounds in window pixels and how it draws its media there. */
data class ViewerThumbnailBounds(val boundsInWindow: Rect, val scale: ViewerThumbnailScale)

object ViewerThumbnailRegistry {

    private val nodes = HashMap<String, ViewerThumbnailNode>()

    /** File whose thumbnail is not drawn because the open viewer shows it. */
    var hiddenFileId: String? by mutableStateOf(null)

    internal fun register(node: ViewerThumbnailNode) {
        nodes[node.fileId] = node
    }

    internal fun unregister(node: ViewerThumbnailNode) {
        if (nodes[node.fileId] === node) nodes.remove(node.fileId)
    }

    /**
     * Bounds of [fileId]'s thumbnail if at least half of it is on screen, else null (the viewer
     * then shrinks and fades instead of flying to it). Main thread only.
     */
    fun visibleBounds(fileId: String): ViewerThumbnailBounds? {
        val node = nodes[fileId] ?: return null
        val coordinates = node.coordinates?.takeIf { it.isAttached } ?: return null
        val size = coordinates.size
        if (size.width <= 0 || size.height <= 0) return null
        val full = Rect(coordinates.positionInWindow(), androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()))
        val visible = coordinates.boundsInWindow()
        val visibleArea = visible.width * visible.height
        if (visibleArea < full.width * full.height * MIN_VISIBLE_FRACTION) return null
        return ViewerThumbnailBounds(full, node.scale)
    }

    private const val MIN_VISIBLE_FRACTION = 0.5f
}

/** Registers this thumbnail of [fileId] with the viewer (see [ViewerThumbnailRegistry]). */
fun Modifier.viewerThumbnail(
    fileId: String,
    scale: ViewerThumbnailScale = ViewerThumbnailScale.Crop
): Modifier = this then ViewerThumbnailElement(fileId, scale)

private data class ViewerThumbnailElement(
    val fileId: String,
    val scale: ViewerThumbnailScale
) : ModifierNodeElement<ViewerThumbnailNode>() {
    override fun create() = ViewerThumbnailNode(fileId, scale)

    override fun update(node: ViewerThumbnailNode) {
        if (node.fileId != fileId) {
            ViewerThumbnailRegistry.unregister(node)
            node.fileId = fileId
            if (node.isAttached) ViewerThumbnailRegistry.register(node)
        }
        node.scale = scale
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "viewerThumbnail"
    }
}

internal class ViewerThumbnailNode(
    var fileId: String,
    var scale: ViewerThumbnailScale
) : Modifier.Node(), LayoutAwareModifierNode, DrawModifierNode {

    var coordinates: LayoutCoordinates? = null
        private set

    override fun onAttach() {
        ViewerThumbnailRegistry.register(this)
    }

    override fun onDetach() {
        ViewerThumbnailRegistry.unregister(this)
        coordinates = null
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
    }

    override fun ContentDrawScope.draw() {
        // reading the state here makes only this draw rerun when the viewer moves to another item
        if (ViewerThumbnailRegistry.hiddenFileId != fileId) drawContent()
    }
}
