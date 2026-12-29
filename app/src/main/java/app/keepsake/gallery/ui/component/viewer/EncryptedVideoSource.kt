package app.keepsake.gallery.ui.component.viewer

import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import app.keepsake.gallery.data.encrypted.EncryptedFolderSession
import app.keepsake.gallery.data.encrypted.EncryptedMediaDataSource
import app.keepsake.gallery.data.encrypted.EncryptedMediaUri
import java.io.IOException

/**
 * Project: Keepsake
 * File: EncryptedVideoSource
 *
 * Loads a video by its uri, for the viewer and the slideshow. An encrypted one is decrypted piece by
 * piece while it plays; locking the folders closes its reader, and the player then reports an error.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@OptIn(UnstableApi::class)
internal fun ExoPlayer.setVideo(uri: String, encryptedFolderSession: EncryptedFolderSession) {
    val mediaItem = MediaItem.fromUri(uri.toUri())
    val encryptedId = EncryptedMediaUri.idOf(uri)
    if (encryptedId == null) {
        setMediaItem(mediaItem)
        return
    }
    val sources = ProgressiveMediaSource.Factory(
        EncryptedMediaDataSource.Factory { requested ->
            if (EncryptedMediaUri.idOf(requested.toString()) != encryptedId) throw IOException("Not this item")
            encryptedFolderSession.openMedia(encryptedId)
        }
    )
    setMediaSource(sources.createMediaSource(mediaItem))
}
