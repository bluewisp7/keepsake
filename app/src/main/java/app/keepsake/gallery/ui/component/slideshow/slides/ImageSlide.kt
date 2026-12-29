package app.keepsake.gallery.ui.component.slideshow.slides

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.asImageBitmap
import app.keepsake.gallery.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import app.keepsake.gallery.data.encrypted.EncryptedMediaUri
import coil.compose.AsyncImage

/**
 * Project: Keepsake
 * File: ImageSlide
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * Composable to display an image with zoom and pan functionality.
 * Uses long press to toggle pause/unpause for auto-advance.
 * Shows 5% zoom when entering zoom mode for visual feedback.
 * When [rotateLandscapeMedia] is true, landscape images are rotated 90° to fill portrait screens.
 * [onTap] receives single taps; when null (the default) single taps are ignored as before.
 * When [zoomableWithoutPause] is true (in-app viewer), pinch and double-tap zoom work directly,
 * without the long-press pause step; pass isPaused = false with it.
 */
@Composable
fun ImageSlide(
    uri: String,
    isPaused: Boolean,
    onTogglePause: () -> Unit,
    rotateLandscapeMedia: Boolean = true,
    rotateClockwise: Boolean = true,
    onTap: (() -> Unit)? = null,
    zoomableWithoutPause: Boolean = false
) {
    val currentOnTap by rememberUpdatedState(onTap)
    val hasTapHandler = onTap != null
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    // React to pause state changes - add 5% zoom when entering zoom mode
    LaunchedEffect(isPaused) {
        if (isPaused) {
            // Enter zoom mode: apply 5% zoom for visual feedback
            scale = 1.05f
            offsetX = 0f
            offsetY = 0f
        } else {
            // Exit zoom mode: reset to normal
            scale = 1f
            offsetX = 0f
            offsetY = 0f
        }
    }

    val context = LocalContext.current
    val maxSide = remember(context) { slideshowImageMaxSide(context) }
    val slideModifier = Modifier
        .fillMaxSize()
        .graphicsLayer(
            scaleX = scale,
            scaleY = scale,
            translationX = offsetX,
            translationY = offsetY
        )
        // Handle zoom and pan when paused
        .pointerInput(isPaused) {
            if (isPaused) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1.05f, 5f) // Min is now 1.05f (5%)
                    scale = newScale

                    // Better boundary calculations
                    val maxOffsetX = (size.width * (newScale - 1f)) / 2f
                    val maxOffsetY = (size.height * (newScale - 1f)) / 2f

                    offsetX = (offsetX + pan.x).coerceIn(-maxOffsetX, maxOffsetX)
                    offsetY = (offsetY + pan.y).coerceIn(-maxOffsetY, maxOffsetY)
                }
            }
        }
        // Handle long press for pause/unpause toggle
        .pointerInput(hasTapHandler) {
            detectTapGestures(
                onTap = if (hasTapHandler) { _ -> currentOnTap?.invoke() } else null,
                onLongPress = {
                    onTogglePause()
                }
            )
        }
        // innermost so its double tap sees the down before the long-press detector above consumes it
        .then(
            if (zoomableWithoutPause) {
                Modifier.viewerZoomGestures(
                    readTransform = { ZoomTransform(scale, offsetX, offsetY) },
                    applyTransform = {
                        scale = it.scale
                        offsetX = it.offsetX
                        offsetY = it.offsetY
                    }
                )
            } else {
                Modifier
            }
        )

    val encryptedId = EncryptedMediaUri.idOf(uri)
    if (encryptedId != null) {
        val photo by rememberEncryptedSlidePhoto(encryptedId, rotateLandscapeMedia, rotateClockwise, maxSide)
        val bitmap = photo
        if (bitmap == null) {
            // still takes taps and the long press
            Box(slideModifier)
        } else {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.slideshow_photo),
                modifier = slideModifier,
                contentScale = ContentScale.Fit
            )
        }
        return
    }
    AsyncImage(
        // the same request SlideshowImagePrefetch builds, so a prefetched photo comes from memory
        model = remember(uri, rotateLandscapeMedia, rotateClockwise, maxSide) {
            slideshowImageRequest(context, uri, rotateLandscapeMedia, rotateClockwise, maxSide)
        },
        contentDescription = stringResource(R.string.slideshow_photo),
        modifier = slideModifier,
        contentScale = ContentScale.Fit
    )
}
