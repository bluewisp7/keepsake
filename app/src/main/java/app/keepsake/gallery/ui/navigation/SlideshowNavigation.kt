package app.keepsake.gallery.ui.navigation

import androidx.navigation.NavController
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.ui.component.slideshow.slideshowMediaHolder
import app.keepsake.gallery.utils.FilePathUtils
import java.io.File

/**
 * Opens the slideshow on [mediaUris], in this order. The list goes through SlideshowMediaHolder;
 * the route carries no uris.
 */
fun NavController.navigateToSlideshow(mediaUris: List<String>, showBottomNav: Boolean = false) {
    if (mediaUris.isEmpty()) return
    slideshowMediaHolder(context).handOver(mediaUris)
    navigate(Screen.Slideshow.createRoute(showBottomNav))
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
