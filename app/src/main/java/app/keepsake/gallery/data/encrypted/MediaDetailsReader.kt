package app.keepsake.gallery.data.encrypted

import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import java.io.File
import javax.inject.Inject

/** Size as shown, after any rotation, and a video's length; null where the file doesn't tell. */
data class MediaDetails(val width: Int? = null, val height: Int? = null, val durationMs: Long? = null)

/**
 * Project: Keepsake
 * File: MediaDetailsReader
 *
 * Reads from a plain photo or video what the viewer needs to know before it opens the encrypted
 * one. Touches only the file's header. A file it can't read gives empty details, never an error:
 * that must not keep a file from being encrypted.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
class MediaDetailsReader @Inject constructor() {

    fun read(file: File, isVideo: Boolean): MediaDetails = try {
        if (isVideo) readVideo(file) else readImage(file)
    } catch (_: Exception) {
        MediaDetails()
    }

    private fun readImage(file: File): MediaDetails {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        val isTurned = when (
            ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        ) {
            ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_ROTATE_270,
            ExifInterface.ORIENTATION_TRANSPOSE, ExifInterface.ORIENTATION_TRANSVERSE -> true
            else -> false
        }
        return details(options.outWidth, options.outHeight, isTurned, durationMs = null)
    }

    private fun readVideo(file: File): MediaDetails {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            fun number(key: Int) = retriever.extractMetadata(key)?.toLongOrNull()
            val rotation = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) ?: 0
            return details(
                width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: 0,
                height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: 0,
                isTurned = rotation % 180 != 0L,
                durationMs = number(MediaMetadataRetriever.METADATA_KEY_DURATION)?.takeIf { it >= 0 }
            )
        } finally {
            retriever.release()
        }
    }

    private fun details(width: Int, height: Int, isTurned: Boolean, durationMs: Long?): MediaDetails {
        if (width <= 0 || height <= 0) return MediaDetails(durationMs = durationMs)
        return if (isTurned) MediaDetails(height, width, durationMs) else MediaDetails(width, height, durationMs)
    }
}
