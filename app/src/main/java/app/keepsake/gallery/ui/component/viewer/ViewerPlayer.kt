package app.keepsake.gallery.ui.component.viewer

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import app.keepsake.gallery.data.encrypted.EncryptedFolderSession
import app.keepsake.gallery.data.encrypted.EncryptedMediaDataSource
import app.keepsake.gallery.data.encrypted.EncryptedMediaUri
import app.keepsake.gallery.utils.AppConstants
import java.io.IOException

/**
 * Project: Keepsake
 * File: ViewerPlayer
 *
 * The one ExoPlayer the viewer shares between all its video pages: it plays the video on the
 * settled page and neighbours show their thumbnail, so swiping never builds a player per page.
 * Videos loop, as they did in the earlier viewer.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Stable
@OptIn(UnstableApi::class)
class ViewerPlayer(context: Context, encryptedFolderSession: EncryptedFolderSession) {

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(
        context,
        // same decoder setup as the slideshow's VideoSlide: prefer extension decoders, fall back on failure
        DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)
    ).build().apply {
        repeatMode = Player.REPEAT_MODE_ONE
    }

    private val encryptedSources = ProgressiveMediaSource.Factory(
        EncryptedMediaDataSource.Factory { uri ->
            val id = EncryptedMediaUri.idOf(uri.toString()) ?: throw IOException("Not an encrypted item")
            encryptedFolderSession.openMedia(id)
        }
    )

    /** Uri of the loaded video, or null. */
    var currentUri: String? by mutableStateOf(null)
        private set

    /** False while the user has paused; the video otherwise plays (or buffers). */
    var playWhenReady: Boolean by mutableStateOf(true)
        private set

    var hasRenderedFirstFrame: Boolean by mutableStateOf(false)
        private set

    /** Video size in pixels with the pixel aspect ratio applied, or null before it is known. */
    var videoAspectRatio: Float? by mutableStateOf(null)
        private set

    var durationMs: Long by mutableLongStateOf(0L)
        private set

    var hasError: Boolean by mutableStateOf(false)
        private set

    /** Speed picked in the menu; holding the video plays at [AppConstants.VIEWER_HOLD_SPEED] instead. */
    var chosenSpeed: Float by mutableFloatStateOf(1f)
        private set

    var isSpeedHeld: Boolean by mutableStateOf(false)
        private set

    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            this@ViewerPlayer.playWhenReady = playWhenReady
        }

        override fun onRenderedFirstFrame() {
            hasRenderedFirstFrame = true
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                videoAspectRatio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                val duration = exoPlayer.duration
                durationMs = if (duration == C.TIME_UNSET) 0L else duration
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            hasError = true
        }
    }

    init {
        exoPlayer.addListener(listener)
    }

    /** Starts [uri] from the beginning unless it is already loaded. */
    fun load(uri: String) {
        if (uri == currentUri) return
        currentUri = uri
        hasRenderedFirstFrame = false
        videoAspectRatio = null
        durationMs = 0L
        hasError = false
        val mediaItem = MediaItem.fromUri(uri.toUri())
        if (EncryptedMediaUri.idOf(uri) != null) {
            exoPlayer.setMediaSource(encryptedSources.createMediaSource(mediaItem))
        } else {
            exoPlayer.setMediaItem(mediaItem)
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    /** Stops and forgets the loaded video (the page in view is not a video). */
    fun unload() {
        if (currentUri == null) return
        currentUri = null
        hasRenderedFirstFrame = false
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
    }

    fun togglePlayPause() {
        if (exoPlayer.playbackState == Player.STATE_ENDED) exoPlayer.seekTo(0)
        exoPlayer.playWhenReady = !exoPlayer.playWhenReady
    }

    fun pause() {
        exoPlayer.playWhenReady = false
    }

    val currentPositionMs: Long get() = exoPlayer.currentPosition.coerceAtLeast(0L)

    fun seekBy(deltaMs: Long) {
        val duration = durationMs
        val target = (currentPositionMs + deltaMs).let { if (duration > 0) it.coerceIn(0L, duration) else it.coerceAtLeast(0L) }
        exoPlayer.setSeekParameters(SeekParameters.EXACT)
        exoPlayer.seekTo(target)
    }

    /** Seeks to [positionMs]; [isScrubbing] trades accuracy for speed while a finger drags the bar. */
    fun seekTo(positionMs: Long, isScrubbing: Boolean) {
        exoPlayer.setSeekParameters(if (isScrubbing) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT)
        exoPlayer.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun chooseSpeed(speed: Float) {
        chosenSpeed = speed
        if (!isSpeedHeld) exoPlayer.setPlaybackSpeed(speed)
    }

    fun holdSpeed(held: Boolean) {
        if (held == isSpeedHeld) return
        isSpeedHeld = held
        exoPlayer.setPlaybackSpeed(if (held) AppConstants.VIEWER_HOLD_SPEED else chosenSpeed)
    }

    fun release() {
        exoPlayer.removeListener(listener)
        exoPlayer.release()
    }
}

@Composable
fun rememberViewerPlayer(): ViewerPlayer {
    val context = LocalContext.current
    val encryptedFolderSession = rememberEncryptedFolderSession()
    val player = remember(context) { ViewerPlayer(context, encryptedFolderSession) }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    return player
}
