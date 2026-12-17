package app.keepsake.gallery.data.repository

/**
 * Project: Keepsake
 * File: ThumbnailRepository
 * Updated: WebP format with fileId-based naming
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.first
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.AppLog as Log
import app.keepsake.gallery.utils.ThumbnailsUtility
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

class ThumbnailRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>
) {
    private val logTag = "ThumbnailRepository"

    /**
     * Deletes all stored thumbnails once if they were written in an older format, so the scan that
     * follows re-creates them (format 2: aspect-preserving, shorter side 360 px; format 3: photos
     * decoded with ImageDecoder, so no HEIC tile padding and EXIF orientation applied).
     */
    suspend fun clearIfFormatOutdated() {
        val stored = dataStore.data.first()[THUMBNAIL_FORMAT_KEY] ?: 0
        if (stored < CURRENT_THUMBNAIL_FORMAT) {
            ThumbnailsUtility.clearAllThumbnails(context)
            dataStore.edit { it[THUMBNAIL_FORMAT_KEY] = CURRENT_THUMBNAIL_FORMAT }
            Log.d(logTag, "Thumbnails cleared for new format")
        }
    }

    companion object {
        const val CURRENT_THUMBNAIL_FORMAT = 3
        private val THUMBNAIL_FORMAT_KEY = intPreferencesKey("thumbnail_format")
    }

    /**
     * Generates and saves an image thumbnail associated with a fileId.
     *
     * @param file The image file.
     * @param fileId The unique file identifier (content hash).
     */
    fun generateAndSaveImageThumbnail(file: File, fileId: String) {
        if (thumbnailExists(fileId)) {
            Log.d(logTag, "Skipping thumbnail generation, already exists")
            return
        }

        val thumbnail = ThumbnailsUtility.generateImageThumbnail(
            file
        )
        thumbnail?.let {
            val saved = ThumbnailsUtility.saveThumbnailToInternalStorage(context, it, fileId)
            if (saved) {
                Log.d(logTag, "Successfully generated and saved image thumbnail")
            } else {
                Log.e(logTag, "Failed to save image thumbnail")
            }
        } ?: Log.e(logTag, "Failed to generate image thumbnail")
    }

    /**
     * Generates and saves a video thumbnail associated with a fileId.
     *
     * @param file The video file.
     * @param fileId The unique file identifier (content hash).
     */
    fun generateAndSaveVideoThumbnail(file: File, fileId: String) {
        if (thumbnailExists(fileId)) {
            Log.d(logTag, "Skipping thumbnail generation, already exists")
            return
        }

        val thumbnail = ThumbnailsUtility.generateVideoThumbnail(
            context,
            Uri.fromFile(file),
            fileId
        )
        thumbnail?.let {
            val saved = ThumbnailsUtility.saveThumbnailToInternalStorage(context, it, fileId)
            if (saved) {
                Log.d(logTag, "Successfully generated and saved video thumbnail")
            } else {
                Log.e(logTag, "Failed to save video thumbnail")
            }
        } ?: Log.e(logTag, "Failed to generate video thumbnail")
    }

    /**
     * Checks if a thumbnail already exists for the given fileId.
     *
     * @param fileId The unique identifier of the file.
     * @return True if the thumbnail exists, false otherwise.
     */
    fun thumbnailExists(fileId: String): Boolean {
        return ThumbnailsUtility.thumbnailExists(context, fileId)
    }

    /**
     * Gets the absolute path to the thumbnail file for the given fileId.
     *
     * @param fileId The unique identifier of the file.
     * @return The absolute path to the thumbnail file.
     */
    fun getThumbnailPath(fileId: String): String {
        return ThumbnailsUtility.getThumbnailPath(context, fileId)
    }

    /**
     * Deletes the thumbnail for the given fileId.
     *
     * @param fileId The unique identifier of the file.
     * @return True if deletion was successful, false otherwise.
     */
    fun deleteThumbnail(fileId: String): Boolean {
        return ThumbnailsUtility.deleteThumbnail(context, fileId)
    }

    /**
     * Clears all thumbnails from storage.
     */
    fun clearAllThumbnails() {
        ThumbnailsUtility.clearAllThumbnails(context)
        Log.d(logTag, "All thumbnails cleared from repository")
    }

    /**
     * Gets thumbnail file size information for debugging.
     *
     * @param fileId The unique identifier of the file.
     * @return Size information string.
     */
    fun getThumbnailSizeInfo(fileId: String): String {
        return ThumbnailsUtility.getThumbnailSizeInfo(context, fileId)
    }

    /**
     * Batch generate thumbnails for multiple files.
     * Useful during database rebuild or bulk operations.
     *
     * @param files List of file paths and their corresponding fileIds.
     */
    fun batchGenerateThumbnails(files: List<Pair<File, String>>) {
        Log.d(logTag, "Starting batch thumbnail generation for ${files.size} files")

        files.forEach { (file, fileId) ->
            try {
                if (!thumbnailExists(fileId)) {
                    val extension = file.extension.lowercase()
                    when {
                        AppConstants.SUPPORTED_IMAGE_FORMATS.contains(extension) -> {
                            generateAndSaveImageThumbnail(file, fileId)
                        }
                        AppConstants.SUPPORTED_VIDEO_FORMATS.contains(extension) -> {
                            generateAndSaveVideoThumbnail(file, fileId)
                        }
                        else -> {
                            Log.d(logTag, "Unsupported file format for thumbnail")
                        }
                    }
                } else {
                    Log.d(logTag, "Thumbnail already exists")
                }
            } catch (e: Exception) {
                Log.e(logTag, "Error generating thumbnail: ${e.message}")
            }
        }

        Log.d(logTag, "Batch thumbnail generation completed")
    }
}
