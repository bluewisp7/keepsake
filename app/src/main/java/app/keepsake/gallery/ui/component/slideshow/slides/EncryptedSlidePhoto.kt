package app.keepsake.gallery.ui.component.slideshow.slides

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import app.keepsake.gallery.data.encrypted.EncryptedFileReader
import app.keepsake.gallery.data.encrypted.EncryptedFolderSession
import app.keepsake.gallery.ui.component.slideshow.RotateLandscapeTransformation
import app.keepsake.gallery.ui.component.viewer.rememberEncryptedFolderSession
import coil.size.Size
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Project: Keepsake
 * File: EncryptedSlidePhoto
 *
 * An encrypted photo of the slideshow. It does not go through Coil, whose caches would outlive the
 * lock: the picture is held only by the slide that shows it. Its thumbnail stands in while it is
 * decrypted, which is what the prefetch does for plain photos, and stays when it can't be read.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
internal fun rememberEncryptedSlidePhoto(
    id: String,
    rotateLandscapeMedia: Boolean,
    rotateClockwise: Boolean,
    maxSidePx: Int
): State<Bitmap?> {
    val session = rememberEncryptedFolderSession()
    return produceState<Bitmap?>(null, id, rotateLandscapeMedia, rotateClockwise, maxSidePx, session) {
        val rotation = RotateLandscapeTransformation(rotateLandscapeMedia, rotateClockwise)
        suspend fun turned(bitmap: Bitmap): Bitmap = rotation.transform(bitmap, Size.ORIGINAL)

        value = session.loadThumbnail(id)?.let { withContext(Dispatchers.Default) { turned(it) } }
        val photo = withContext(Dispatchers.IO) {
            try {
                turned(decodePhoto(session, id, maxSidePx))
            } catch (_: IOException) {
                null
            }
        }
        if (!session.isOpen.value) value = null else if (photo != null) value = photo
    }
}

private fun decodePhoto(session: EncryptedFolderSession, id: String, maxSidePx: Int): Bitmap {
    val bytes = session.openMedia(id).use(EncryptedFileReader::readAll)
    return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
        // the rotation draws it into another bitmap, which a hardware one doesn't allow
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val (width, height) = sizeWithin(info.size.width, info.size.height, maxSidePx)
        decoder.setTargetSize(width, height)
    }
}

/** [width] x [height] shrunk to fit [maxSide] on both sides, never enlarged. */
internal fun sizeWithin(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
    val longSide = maxOf(width, height)
    if (longSide <= maxSide) return width to height
    val scale = maxSide.toDouble() / longSide
    return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
}
