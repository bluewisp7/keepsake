package app.keepsake.gallery.ui.component.viewer

import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.encrypted.EncryptedMediaUri
import app.keepsake.gallery.utils.actualMimeType
import app.keepsake.gallery.utils.listId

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
    /** Tells the items apart, also a plain file from an encrypted copy of it; see [contentId]. */
    val fileId: String,
    val uri: String,
    val name: String,
    val modifiedTime: Long,
    val isVideo: Boolean,
    /** Width by height when it is already known, so the file need not be opened for it. */
    val aspectRatio: Float? = null,
    /** The library's fileId, which the tags are attached to. */
    val contentId: String = fileId
) {
    /** Set for an item of the encrypted folders: it has no path, no library row and no plain thumbnail. */
    val encryptedId: String? get() = EncryptedMediaUri.idOf(uri)
}

/** The items a viewer pages through and the page to open at. */
data class ViewerMediaList(val items: List<ViewerItem>, val startIndex: Int)

/**
 * The file as a viewer item, or null for anything the viewer cannot show (audio, documents).
 */
fun FileEntity.toViewerItemOrNull(aspectRatio: Float? = null): ViewerItem? {
    val mimeType = actualMimeType
    val isImage = mimeType.startsWith("image")
    val isVideo = mimeType.startsWith("video")
    if (!isImage && !isVideo) return null
    return ViewerItem(
        fileId = listId,
        uri = uri,
        name = name,
        modifiedTime = modifiedTime,
        isVideo = isVideo,
        aspectRatio = aspectRatio,
        contentId = fileId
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
fun buildViewerMediaList(
    files: List<FileEntity>,
    startFile: FileEntity,
    /** By uri, for encrypted files: theirs can't be read from a path. */
    aspectRatios: Map<String, Float> = emptyMap()
): ViewerMediaList {
    val items = files.mapNotNull { it.toViewerItemOrNull(aspectRatios[it.uri]) }
    val startIndex = items.indexOfFirst { it.uri == startFile.uri }
    return if (startIndex >= 0) {
        ViewerMediaList(items, startIndex)
    } else {
        ViewerMediaList(listOfNotNull(startFile.toViewerItemOrNull(aspectRatios[startFile.uri])), 0)
    }
}

/**
 * The page to show after the item at [removedIndex] is taken out of a list of [oldSize]: the item
 * that moved into its place, or the new last one. Null when nothing is left.
 */
fun indexAfterRemoval(removedIndex: Int, oldSize: Int): Int? =
    if (oldSize <= 1) null else removedIndex.coerceAtMost(oldSize - 2)
