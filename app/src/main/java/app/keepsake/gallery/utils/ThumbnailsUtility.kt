package app.keepsake.gallery.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.graphics.scale
import coil.ImageLoader
import coil.decode.VideoFrameDecoder
import coil.memory.MemoryCache
import coil.request.CachePolicy
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.utils.AppLog as Log
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Project: Keepsake
 * File: ThumbnailsUtility
 * Updated: WebP format with fileId-based naming
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * Utility class for handling thumbnail generation and saving with WebP format and fileId-based naming
 */
object ThumbnailsUtility {
    private const val logTag = "ThumbnailsUtility"
    private const val WEBP_QUALITY = 80 // 0-100, 80 provides good balance of quality/size

    /** Size with the shorter side [AppConstants.THUMBNAIL_SHORT_SIDE_PX], aspect kept, never upscaled. */
    private fun targetSize(width: Int, height: Int): Pair<Int, Int> {
        val shortSide = minOf(width, height)
        val target = AppConstants.THUMBNAIL_SHORT_SIDE_PX
        if (shortSide <= target) return width to height
        val factor = target / shortSide.toFloat()
        return (width * factor).roundToInt().coerceAtLeast(1) to (height * factor).roundToInt().coerceAtLeast(1)
    }

    private fun Bitmap.scaledToThumbnail(): Bitmap {
        val (w, h) = targetSize(width, height)
        return if (w == width && h == height) this else scale(w, h, true)
    }

    /**
     * Generates a thumbnail for an image, keeping its aspect ratio. ImageDecoder first: it decodes
     * HEIC/AVIF without the tile padding BitmapFactory leaves on some devices (a dark strip on the
     * right or bottom) and applies the EXIF orientation. BitmapFactory is the fallback.
     */
    fun generateImageThumbnail(file: File): Bitmap? =
        decodeImageWithImageDecoder(file) ?: decodeImageWithBitmapFactory(file)

    private fun decodeImageWithImageDecoder(file: File): Bitmap? {
        return try {
            Log.d(logTag, "Generating image thumbnail")
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                val (w, h) = targetSize(info.size.width, info.size.height)
                decoder.setTargetSize(w, h)
                // a software bitmap, so it can be compressed to WebP
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }.scaledToThumbnail()
        } catch (e: Exception) {
            Log.w(logTag, "ImageDecoder failed, trying BitmapFactory: ${e.javaClass.simpleName}")
            null
        }
    }

    private fun decodeImageWithBitmapFactory(file: File): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val shortSide = minOf(bounds.outWidth, bounds.outHeight)
            var sample = 1
            // largest power of two that still leaves the short side at or above the target
            while (shortSide / (sample * 2) >= AppConstants.THUMBNAIL_SHORT_SIDE_PX) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, options)?.scaledToThumbnail()
        } catch (e: Exception) {
            Log.e(logTag, "Error generating image thumbnail: ${e.javaClass.simpleName}")
            null
        }
    }

    // Generates a thumbnail for a video from a fixed moment inside it (10-90% of the duration,
    // derived from fileId so it is stable per file) instead of the often-black first frame
    fun generateVideoThumbnail(context: Context, uri: Uri, fileId: String): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            Log.d(logTag, "Generating video thumbnail")
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val timeUs = if (durationMs > 0) {
                val fraction = 0.1 + 0.8 * ((fileId.hashCode().toLong() and 0xffffffffL) % 10_000) / 10_000.0
                (durationMs * fraction * 1000).toLong()
            } else {
                0L
            }
            var videoWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            var videoHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rotation == 90 || rotation == 270) videoWidth = videoHeight.also { videoHeight = videoWidth }
            val frame = if (videoWidth > 0 && videoHeight > 0) {
                val (w, h) = targetSize(videoWidth, videoHeight)
                retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, w, h)
            } else {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } ?: retriever.getFrameAtTime(0)
            frame?.scaledToThumbnail()
        } catch (e: Exception) {
            Log.e(logTag, "Error generating video thumbnail: ${e.message}")
            null
        } finally {
            retriever.release()
        }
    }

    // Saves the generated thumbnail to internal storage as WebP format using fileId
    fun saveThumbnailToInternalStorage(context: Context, bitmap: Bitmap, fileId: String): Boolean {
        return try {
            Log.d(logTag, "Saving WebP thumbnail")
            val thumbnailDir = File(context.filesDir, AppConstants.THUMBNAIL_DIRECTORY)
            if (!thumbnailDir.exists()) {
                thumbnailDir.mkdir()
            }

            val file = File(thumbnailDir, "$fileId-thumbnail.webp")
            FileOutputStream(file).use { out ->
                // Save as WebP with specified quality
                val success = bitmap.compress(Bitmap.CompressFormat.WEBP, WEBP_QUALITY, out)
                if (!success) {
                    Log.e(logTag, "Failed to compress bitmap to WebP")
                    return false
                }
            }
            Log.d(logTag, "WebP thumbnail saved")
            true
        } catch (e: Exception) {
            Log.e(logTag, "Error saving WebP thumbnail: ${e.message}")
            false
        }
    }

    // Check if thumbnail exists for a given fileId
    fun thumbnailExists(context: Context, fileId: String): Boolean {
        val thumbnailDir = File(context.filesDir, AppConstants.THUMBNAIL_DIRECTORY)
        val thumbnailFile = File(thumbnailDir, "$fileId-thumbnail.webp")
        return thumbnailFile.exists()
    }

    // Get thumbnail file for a given fileId
    fun getThumbnailFile(context: Context, fileId: String): File {
        val thumbnailDir = File(context.filesDir, AppConstants.THUMBNAIL_DIRECTORY)
        return File(thumbnailDir, "$fileId-thumbnail.webp")
    }

    // Added preloadThumbnails method using fileId
    suspend fun preloadThumbnails(context: Context, files: List<FileEntity>, scope: CoroutineScope) {
        try {
            Log.d(logTag, "Preloading thumbnails for ${files.size} files")

            files.forEach { file ->
                scope.launch {
                    val thumbnailFile = getThumbnailFile(context, file.fileId)

                    if (thumbnailFile.exists()) {
                        Log.d(logTag, "Thumbnail exists")
                    } else {
                        Log.d(logTag, "Thumbnail missing")
                        // Could potentially generate thumbnail here if needed
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(logTag, "Error preloading thumbnails: ${e.message}")
        }
    }

    // Remove thumbnail for a specific fileId
    fun deleteThumbnail(context: Context, fileId: String): Boolean {
        return try {
            val thumbnailFile = getThumbnailFile(context, fileId)
            if (thumbnailFile.exists()) {
                val deleted = thumbnailFile.delete()
                if (deleted) {
                    Log.d(logTag, "Deleted thumbnail")
                } else {
                    Log.e(logTag, "Failed to delete thumbnail")
                }
                deleted
            } else {
                Log.d(logTag, "Thumbnail doesn't exist")
                true // Consider non-existent as successfully "deleted"
            }
        } catch (e: Exception) {
            Log.e(logTag, "Error deleting thumbnail: ${e.message}")
            false
        }
    }

    // Clears all thumbnails (both WebP and legacy PNG files)
    fun clearAllThumbnails(context: Context) {
        try {
            val thumbnailDir = File(context.filesDir, AppConstants.THUMBNAIL_DIRECTORY)
            if (thumbnailDir.exists()) {
                thumbnailDir.listFiles()?.forEach { file ->
                    if (file.isFile && (file.extension == "webp" || file.extension == "png")) {
                        if (file.delete()) {
                            Log.d(logTag, "Deleted cached thumbnail")
                        } else {
                            Log.e(logTag, "Failed to delete cached thumbnail")
                        }
                    }
                }
            }

            // Clear Coil memory cache
            val imageLoader = createImageLoader(context)
            imageLoader.memoryCache?.clear()

            Log.d(logTag, "All thumbnails cleared (including legacy PNG files)")
        } catch (e: Exception) {
            Log.e(logTag, "Error clearing thumbnails: ${e.message}")
        }
    }

    // Get thumbnail file path for UI components
    fun getThumbnailPath(context: Context, fileId: String): String {
        return getThumbnailFile(context, fileId).absolutePath
    }

    // Coil ImageLoader with video and image handling (unchanged)
    private fun createImageLoader(context: Context): ImageLoader {
        Log.d(logTag, "Creating ImageLoader with caching")
        return ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder(context)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCachePolicy(CachePolicy.ENABLED)
            .crossfade(true)
            .components {
                add(VideoFrameDecoder.Factory()) // Support video thumbnails
            }
            .build()
    }

    // Helper method to get file size reduction info (for logging/debugging)
    fun getThumbnailSizeInfo(context: Context, fileId: String): String {
        val thumbnailFile = getThumbnailFile(context, fileId)
        return if (thumbnailFile.exists()) {
            val sizeKB = thumbnailFile.length() / 1024
            "WebP thumbnail size: ${sizeKB}KB"
        } else {
            "Thumbnail not found"
        }
    }
}
