package app.keepsake.gallery.ui.component.slideshow

import app.keepsake.gallery.data.encrypted.EncryptedMediaUri

/**
 * Project: Keepsake
 * File: SlideshowMedia
 *
 * One photo or video of a slideshow. The kind travels with the uri, because the uri of an encrypted
 * file has no extension to read it from.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
data class SlideshowMedia(val uri: String, val isVideo: Boolean) {
    /** The item's id in the encrypted folder, or null for an ordinary file. */
    val encryptedId: String? get() = EncryptedMediaUri.idOf(uri)
    val isEncrypted: Boolean get() = encryptedId != null
}

/**
 * Where the slideshow goes on once its encrypted slides are gone: at the slide it was on, or at the
 * next plain one after it, wrapping around like the slideshow does.
 */
internal fun pageWithoutEncrypted(media: List<SlideshowMedia>, currentPage: Int): Int {
    val plainCount = media.count { !it.isEncrypted }
    val plainBefore = media.take(currentPage).count { !it.isEncrypted }
    return if (plainBefore < plainCount) plainBefore else 0
}
