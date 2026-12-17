package app.keepsake.gallery.ui.navigation

import androidx.navigation.NavController
import com.google.gson.Gson
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.utils.FilePathUtils
import java.io.File
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Helper to navigate to slideshow with a list of media URIs.
 */
fun NavController.navigateToSlideshow(mediaUris: List<String>, showBottomNav: Boolean = false) {
    if (mediaUris.isEmpty()) return
    val json = Gson().toJson(mediaUris)
    val encoded = URLEncoder.encode(json, StandardCharsets.UTF_8.toString())
    navigate("slideshow?imageUris=$encoded&showBottomNav=$showBottomNav")
}

/**
 * Extracts image and video URIs from FileEntity for slideshow navigation.
 */
@JvmName("toMediaUrisFromFileEntities")
fun Iterable<FileEntity>.toMediaUris(): List<String> =
    filter { file ->
        val mimeType = FilePathUtils.getMimeType(File(file.uri))
        mimeType.startsWith("image") || mimeType.startsWith("video")
    }.map { it.uri }

/**
 * Extracts image and video URIs from FileWithTags for slideshow navigation.
 */
@JvmName("toMediaUrisFromFileWithTags")
fun Iterable<FileWithTags>.toMediaUris(): List<String> =
    map { it.file }.toMediaUris()
