package app.keepsake.gallery.ui.component.viewer

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.ThumbnailsUtility
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.EnabledZoomGestures
import me.saket.telephoto.zoomable.ZoomableContentLocation
import me.saket.telephoto.zoomable.ZoomableState
import me.saket.telephoto.zoomable.zoomable
import kotlin.math.roundToInt

/**
 * Project: Keepsake
 * File: ViewerVideoPage
 *
 * One video in the viewer. The shared [ViewerPlayer] draws into this page only while it is the
 * settled page; otherwise (and until the first frame arrives) the thumbnail stands in, in the
 * video's real shape. Gestures, Telegram style:
 * - tap shows/hides the bars and controls
 * - double tap on the left/right third seeks back/forward, in the middle zooms
 * - press and hold plays at 2x until released
 * - pinch zooms and pans like a photo
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@OptIn(UnstableApi::class)
@Composable
fun ViewerVideoPage(
    item: ViewerItem,
    player: ViewerPlayer,
    isActive: Boolean,
    zoomState: ZoomableState,
    onTap: () -> Unit,
    /** A tap in [TapZone.Start]/[TapZone.End]; returns true when it continued a running seek. */
    onSideTap: (TapZone) -> Boolean,
    onSeekDoubleTap: (TapZone) -> Unit
) {
    val context = LocalContext.current
    val thumbnailFile = remember(item.fileId) {
        ThumbnailsUtility.getThumbnailFile(context, item.fileId).takeIf { it.exists() }
    }
    val resolvedRatio by produceState(MediaAspectRatios.cached(item), item) {
        value = MediaAspectRatios.resolve(item)
    }
    val isPlayingHere = isActive && player.currentUri == item.uri
    val aspectRatio = (if (isPlayingHere) player.videoAspectRatio else null) ?: resolvedRatio

    LaunchedEffect(zoomState, aspectRatio) {
        val ratio = aspectRatio
        zoomState.setContentLocation(
            if (ratio != null) {
                FittedContentLocation(ratio)
            } else {
                ZoomableContentLocation.SameAsLayoutBounds
            }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val currentWidth by rememberUpdatedState(widthPx)
        val currentOnSideTap by rememberUpdatedState(onSideTap)
        val currentOnSeekDoubleTap by rememberUpdatedState(onSeekDoubleTap)
        val currentIsPlayingHere by rememberUpdatedState(isPlayingHere)
        val zoomOnDoubleTap = remember {
            DoubleClickToZoomListener.cycle(maxZoomFactor = AppConstants.VIEWER_DOUBLE_TAP_ZOOM)
        }
        val doubleTapListener = remember(zoomOnDoubleTap) {
            DoubleClickToZoomListener { state, centroid ->
                val zone = ViewerTransition.tapZone(centroid.x, currentWidth)
                if (zone == TapZone.Middle || state.isZoomedIn || !currentIsPlayingHere) {
                    zoomOnDoubleTap.onDoubleClick(state, centroid)
                } else {
                    currentOnSeekDoubleTap(zone)
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                // watches for the finger lifting after a hold, without consuming anything
                .pointerInput(player) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (player.isSpeedHeld && event.changes.none { it.pressed }) {
                                player.holdSpeed(false)
                            }
                        }
                    }
                }
                .zoomable(
                    state = zoomState,
                    gestures = EnabledZoomGestures.ZoomAndPan,
                    onClick = { tap ->
                        val zone = ViewerTransition.tapZone(tap.x, currentWidth)
                        val continuedSeek = zone != TapZone.Middle && !zoomState.isZoomedIn &&
                            currentIsPlayingHere && currentOnSideTap(zone)
                        if (!continuedSeek) onTap()
                    },
                    onLongClick = {
                        if (currentIsPlayingHere && !zoomState.isZoomedIn) player.holdSpeed(true)
                    },
                    onDoubleClick = doubleTapListener
                )
        ) {
            val ratio = aspectRatio
            if (ratio != null) {
                val container = Rect(Offset.Zero, Size(widthPx, heightPx))
                val fitted = ViewerTransition.fitRect(ratio, container)
                val density = LocalDensity.current
                val fittedModifier = Modifier
                    .offset { IntOffset(fitted.left.roundToInt(), fitted.top.roundToInt()) }
                    .size(with(density) { fitted.width.toDp() }, with(density) { fitted.height.toDp() })
                if (isPlayingHere) {
                    PlayerSurface(
                        player = player.exoPlayer,
                        surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                        modifier = fittedModifier
                    )
                }
                if ((!isPlayingHere || !player.hasRenderedFirstFrame) && thumbnailFile != null) {
                    FittedPlaceholder(model = thumbnailFile, aspectRatio = ratio)
                }
            }
        }
    }
}

/**
 * The video is already drawn fitted and centred (full quality, no upscaling), so telephoto is told
 * exactly that rect. Fitted content needs no base zoom, so 1x is the fitted video and pinch can
 * never shrink it below that.
 */
private data class FittedContentLocation(val aspectRatio: Float) : ZoomableContentLocation {
    override fun location(layoutSize: Size, direction: LayoutDirection): Rect =
        ViewerTransition.fitRect(aspectRatio, Rect(Offset.Zero, layoutSize))
}
