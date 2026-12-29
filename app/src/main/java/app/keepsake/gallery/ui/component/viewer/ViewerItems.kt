package app.keepsake.gallery.ui.component.viewer

import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.encrypted.EncryptedMediaUri
import app.keepsake.gallery.utils.FilePathUtils
import java.io.File

/**
 * Project: Keepsake
 * File: ViewerItems
 *
 * What the in-app viewer pages through, and the pure list helpers around it.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** One image or video the viewer can show. */
data class ViewerItem(
    val fileId: String,
    val uri: String,
    val name: String,
    val modifiedTime: Long,
    val isVideo: Boolean,
    /** Width by height when it is already known, so the file need not be opened for it. */
    val aspectRatio: Float? = null
) {
    /** Set for an item of the encrypted folders: it has no path, no library row and no plain thumbnail. */
    val encryptedId: String? get() = EncryptedMediaUri.idOf(uri)
}

/** The items a viewer pages through and the page to open at. */
data class ViewerMediaList(val items: List<ViewerItem>, val startIndex: Int)

/**
 * The file as a viewer item, or null for anything the viewer cannot show (audio, documents).
 * The kind comes from the path's extension, like the slideshow's toMediaUris().
 */
fun FileEntity.toViewerItemOrNull(): ViewerItem? {
    val mimeType = FilePathUtils.getMimeType(File(uri))
    val isImage = mimeType.startsWith("image")
    val isVideo = mimeType.startsWith("video")
    if (!isImage && !isVideo) return null
    return ViewerItem(
        fileId = fileId,
        uri = uri,
        name = name,
        modifiedTime = modifiedTime,
        isVideo = isVideo
    )
}

/** [files] reordered photos first, then videos — the order the directory screens show a folder in. */
fun photosThenVideos(files: List<FileEntity>): List<FileEntity> =
    files.filter { it.mimeType.startsWith("image") } + files.filter { it.mimeType.startsWith("video") }

/** True for files the in-app viewer can show; everything else keeps opening in an external app. */
fun isViewableInViewer(mimeType: String): Boolean =
    mimeType.startsWith("image") || mimeType.startsWith("video")

/**
 * Images and videos of [files] in their grid order, starting at [startFile]. If [startFile] is not
 * among them (e.g. its page was dropped from a paged snapshot), the viewer opens on it alone.
 */
fun buildViewerMediaList(files: List<FileEntity>, startFile: FileEntity): ViewerMediaList {
    val items = files.mapNotNull { it.toViewerItemOrNull() }
    val startIndex = items.indexOfFirst { it.uri == startFile.uri }
    return if (startIndex >= 0) {
        ViewerMediaList(items, startIndex)
    } else {
        ViewerMediaList(listOfNotNull(startFile.toViewerItemOrNull()), 0)
    }
}

/**
 * The page to show after the item at [removedIndex] is taken out of a list of [oldSize]: the item
 * that moved into its place, or the new last one. Null when nothing is left.
 */
fun indexAfterRemoval(removedIndex: Int, oldSize: Int): Int? =
    if (oldSize <= 1) null else removedIndex.coerceAtMost(oldSize - 2)
