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
import app.keepsake.gallery.utils.AppLog as Log
import app.keepsake.gallery.utils.ThumbnailsUtility
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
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
     * Deletes the thumbnail for the given fileId.
     *
     * @param fileId The unique identifier of the file.
     * @return True if deletion was successful, false otherwise.
     */
    fun deleteThumbnail(fileId: String): Boolean {
        return ThumbnailsUtility.deleteThumbnail(context, fileId)
    }

    /** The stored thumbnail's bytes, or null when there is none. */
    fun readThumbnail(fileId: String): ByteArray? {
        val file = ThumbnailsUtility.getThumbnailFile(context, fileId)
        return if (file.isFile) file.readBytes() else null
    }

    /** Stores a thumbnail made earlier, as [readThumbnail] gave it. */
    fun saveThumbnail(fileId: String, bytes: ByteArray) {
        val file = ThumbnailsUtility.getThumbnailFile(context, fileId)
        file.parentFile?.mkdirs()
        // a half-written thumbnail would count as existing and never be made again
        val partial = File(file.path + ".part")
        partial.writeBytes(bytes)
        if (!partial.renameTo(file)) {
            partial.delete()
            throw IOException("Could not store a thumbnail")
        }
    }
}
