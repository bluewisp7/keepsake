package app.keepsake.gallery.ui.navigation

import androidx.navigation.NavController
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.ui.component.slideshow.SlideshowMedia
import app.keepsake.gallery.ui.component.slideshow.slideshowMediaHolder
import app.keepsake.gallery.utils.actualMimeType

/**
 * Opens the slideshow on [mediaUris], in this order. The list goes through SlideshowMediaHolder;
 * the route carries no uris.
 */
fun NavController.navigateToSlideshow(mediaUris: List<SlideshowMedia>, showBottomNav: Boolean = false) {
    if (mediaUris.isEmpty()) return
    slideshowMediaHolder(context).handOver(mediaUris)
    navigate(Screen.Slideshow.createRoute(showBottomNav))
}

/**
 * The images and videos among the files, for [navigateToSlideshow].
 */
@JvmName("toMediaUrisFromFileEntities")
fun Iterable<FileEntity>.toMediaUris(): List<SlideshowMedia> = mapNotNull { file ->
    val mimeType = file.actualMimeType
    when {
        mimeType.startsWith("image") -> SlideshowMedia(file.uri, isVideo = false)
        mimeType.startsWith("video") -> SlideshowMedia(file.uri, isVideo = true)
        else -> null
    }
}

/**
 * The images and videos among the files, for [navigateToSlideshow].
 */
@JvmName("toMediaUrisFromFileWithTags")
fun Iterable<FileWithTags>.toMediaUris(): List<SlideshowMedia> =
    map { it.file }.toMediaUris()
