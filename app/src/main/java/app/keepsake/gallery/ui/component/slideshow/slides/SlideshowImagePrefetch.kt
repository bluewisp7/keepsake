package app.keepsake.gallery.ui.component.slideshow.slides

import android.app.ActivityManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.getSystemService
import app.keepsake.gallery.ui.component.slideshow.RotateLandscapeTransformation
import app.keepsake.gallery.ui.component.slideshow.SlideshowMedia
import app.keepsake.gallery.utils.AppConstants
import coil.imageLoader
import coil.request.Disposable
import coil.request.ImageRequest

/**
 * Project: Keepsake
 * File: SlideshowImagePrefetch
 *
 * Decodes the next few photos of a slideshow into Coil's memory cache while the current slide is
 * on screen, so the next slide shows without a visible load. Kept small on purpose: at most
 * [AppConstants.SLIDESHOW_PREFETCH_IMAGES] photos ahead, each decoded no larger than the screen
 * (see [slideshowImageRequest]), none on low-RAM devices, and every request still running is
 * cancelled once it falls out of the window or the slideshow leaves. Videos are skipped, and
 * encrypted photos too: nothing decrypted may stay in Coil's cache (see EncryptedSlidePhoto).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * The request a slideshow photo is shown with. The slide and the prefetch must build the same
 * request (data, size, transformation), or the prefetched bitmap's cache key would not match.
 * Bounded by the screen's longer side in both directions, so a landscape photo that is rotated to
 * fill a portrait screen still has enough pixels, and a 50 MP photo is not decoded at full size.
 */
fun slideshowImageRequest(
    context: Context,
    uri: String,
    rotateLandscapeMedia: Boolean,
    rotateClockwise: Boolean,
    maxSidePx: Int,
): ImageRequest =
    ImageRequest.Builder(context)
        .data(uri)
        .size(maxSidePx, maxSidePx)
        .transformations(RotateLandscapeTransformation(rotateLandscapeMedia, rotateClockwise))
        .build()

/** The screen's longer side in pixels: the decode bound of a slideshow photo. */
fun slideshowImageMaxSide(context: Context): Int =
    context.resources.displayMetrics.let { maxOf(it.widthPixels, it.heightPixels) }

/**
 * Indices of the next [count] photos after [current], wrapping around like the slideshow does, and
 * looking at most [lookAhead] slides ahead (a run of videos ends the search early). Never includes
 * [current] itself.
 */
fun upcomingImageIndices(
    size: Int,
    current: Int,
    count: Int,
    lookAhead: Int,
    isImage: (Int) -> Boolean,
): List<Int> {
    if (size <= 1 || count <= 0) return emptyList()
    val result = mutableListOf<Int>()
    for (step in 1..minOf(lookAhead, size - 1)) {
        val index = (current + step) % size
        if (isImage(index)) {
            result += index
            if (result.size == count) break
        }
    }
    return result
}

/** Keeps the photos after [currentPage] of [mediaUris] decoded in memory; see the file comment. */
@Composable
fun SlideshowImagePrefetch(
    mediaUris: List<SlideshowMedia>,
    currentPage: Int,
    rotateLandscapeMedia: Boolean,
    rotateClockwise: Boolean,
) {
    val context = LocalContext.current
    val enabled = remember { context.getSystemService<ActivityManager>()?.isLowRamDevice != true }
    if (!enabled) return
    val maxSide = remember { slideshowImageMaxSide(context) }
    // uri -> its prefetch request, so a photo still ahead after a page change is not requested again
    val inFlight = remember { mutableMapOf<String, Disposable>() }

    LaunchedEffect(mediaUris, currentPage, rotateLandscapeMedia, rotateClockwise) {
        val wanted = upcomingImageIndices(
            size = mediaUris.size,
            current = currentPage,
            count = AppConstants.SLIDESHOW_PREFETCH_IMAGES,
            lookAhead = AppConstants.SLIDESHOW_PREFETCH_LOOK_AHEAD,
        ) { index ->
            !mediaUris[index].isVideo && !mediaUris[index].isEncrypted
        }.map { mediaUris[it].uri }.toSet()

        // drop what fell out of the window; the current slide's own request is the slide's job
        inFlight.keys.filter { it !in wanted }.forEach { inFlight.remove(it)?.dispose() }
        val loader = context.imageLoader
        wanted.filter { it !in inFlight }.forEach { uri ->
            inFlight[uri] = loader.enqueue(
                slideshowImageRequest(context, uri, rotateLandscapeMedia, rotateClockwise, maxSide)
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            inFlight.values.forEach { it.dispose() }
            inFlight.clear()
        }
    }
}
