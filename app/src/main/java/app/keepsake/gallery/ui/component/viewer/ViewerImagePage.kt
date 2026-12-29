package app.keepsake.gallery.ui.component.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import coil.request.ImageRequest
import app.keepsake.gallery.utils.AppConstants
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.EnabledZoomGestures
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.ZoomableState
import me.saket.telephoto.zoomable.ZoomableImage
import me.saket.telephoto.zoomable.coil.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import kotlin.math.roundToInt

/**
 * Project: Keepsake
 * File: ViewerImagePage
 *
 * One photo in the viewer: pinch / double-tap zoom with fling and rubber-band edges, panning that
 * hands over to the pager at the image's edge, and large photos loaded in tiles (telephoto). The
 * grid's thumbnail is drawn in the photo's real shape until the full image is on screen, so the
 * open animation never shows an empty page.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** Zoom state of a viewer page; the overlay reads it to allow swipe-to-dismiss only at 1x. */
@Composable
fun rememberViewerZoomState(): ZoomableState =
    rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = AppConstants.VIEWER_MAX_ZOOM))

/** True when the page is zoomed in past its fitted size. */
val ZoomableState.isZoomedIn: Boolean
    get() = (zoomFraction ?: 0f) > ZOOMED_IN_EPSILON

private const val ZOOMED_IN_EPSILON = 0.01f

@Composable
fun ViewerImagePage(
    item: ViewerItem,
    zoomState: ZoomableState,
    onTap: () -> Unit
) {
    val context = LocalContext.current
    val imageState = rememberZoomableImageState(zoomState)
    val aspectRatio by produceState(MediaAspectRatios.cached(item), item) {
        value = MediaAspectRatios.resolve(item)
    }
    val hasThumbnail = remember(item) { hasThumbnail(context, item) }

    Box(modifier = Modifier.fillMaxSize()) {
        val ratio = aspectRatio
        if (!imageState.isImageDisplayed && hasThumbnail && ratio != null) {
            FittedPlaceholder(item = item, aspectRatio = ratio)
        }
        val doubleTapZoom = DoubleClickToZoomListener.cycle(maxZoomFactor = AppConstants.VIEWER_DOUBLE_TAP_ZOOM)
        val encryptedId = item.encryptedId
        if (encryptedId != null) {
            val session = rememberEncryptedFolderSession()
            ZoomableImage(
                image = remember(encryptedId, session) { EncryptedPhotoSource(session, encryptedId) },
                contentDescription = item.name,
                gestures = EnabledZoomGestures.ZoomAndPan,
                state = imageState,
                modifier = Modifier.fillMaxSize(),
                onClick = { onTap() },
                onDoubleClick = doubleTapZoom
            )
            return@Box
        }
        ZoomableAsyncImage(
            model = ImageRequest.Builder(context)
                .data(item.uri)
                .crossfade(false)
                .build(),
            contentDescription = item.name,
            gestures = EnabledZoomGestures.ZoomAndPan,
            state = imageState,
            modifier = Modifier.fillMaxSize(),
            onClick = { onTap() },
            onDoubleClick = doubleTapZoom
        )
    }
}

/**
 * The thumbnail bitmap (aspect-preserving, or a squashed square if old) stretched to the media's
 * real shape, fitted and centred like the full image will be.
 */
@Composable
internal fun FittedPlaceholder(item: ViewerItem, aspectRatio: Float) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val container = Rect(Offset.Zero, Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()))
        val fitted = ViewerTransition.fitRect(aspectRatio, container)
        ViewerThumbnail(
            item = item,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .offset { IntOffset(fitted.left.roundToInt(), fitted.top.roundToInt()) }
                .size(with(density) { fitted.width.toDp() }, with(density) { fitted.height.toDp() })
        )
    }
}
