package app.keepsake.gallery.ui.component.viewer

import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Project: Keepsake
 * File: MediaAspectRatios
 *
 * Display aspect ratios (width / height, after EXIF or video rotation) of viewer media. Thumbnails
 * keep their real aspect ratio (older ones, from before the next database rebuild, are still
 * squashed squares), so the open/close animation and the placeholder need the real ratio to draw
 * media the shape it will have. Reading it touches only the file header.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
object MediaAspectRatios {

    private val cache = LruCache<String, Float>(CACHE_SIZE)

    fun cached(item: ViewerItem): Float? = item.aspectRatio ?: cache.get(item.fileId)

    /** The item's ratio, read off the main thread on first use; null if the file cannot be read. */
    suspend fun resolve(item: ViewerItem): Float? {
        cached(item)?.let { return it }
        if (item.encryptedId != null) return null
        val ratio = withContext(Dispatchers.IO) {
            runCatching { if (item.isVideo) videoRatio(item.uri) else imageRatio(item.uri) }.getOrNull()
        }
        if (ratio != null && ratio > 0f) cache.put(item.fileId, ratio)
        return ratio
    }

    private fun imageRatio(path: String): Float? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val rotation = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_ROTATE_270,
            ExifInterface.ORIENTATION_TRANSPOSE, ExifInterface.ORIENTATION_TRANSVERSE -> 90
            else -> 0
        }
        return orientedRatio(options.outWidth, options.outHeight, rotation)
    }

    private fun videoRatio(path: String): Float? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            if (width == null || height == null || width <= 0 || height <= 0) null
            else orientedRatio(width, height, rotation)
        } finally {
            retriever.release()
        }
    }

    private fun orientedRatio(width: Int, height: Int, rotationDegrees: Int): Float =
        if (rotationDegrees % 180 != 0) height.toFloat() / width else width.toFloat() / height

    private const val CACHE_SIZE = 2000
}
