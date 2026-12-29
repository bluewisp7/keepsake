package app.keepsake.gallery.ui.component.slideshow.slides

import android.view.Gravity
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.DefaultAnalyticsCollector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.keepsake.gallery.R
import app.keepsake.gallery.data.encrypted.EncryptedMediaUri
import app.keepsake.gallery.ui.component.slideshow.SlideshowMedia
import app.keepsake.gallery.ui.component.viewer.rememberEncryptedFolderSession
import app.keepsake.gallery.ui.component.viewer.setVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

// extra time kept after a random start so the video does not run out right away (or before autoskip fires)
private const val RANDOM_START_MARGIN_MS = 2000L
private const val FAILED_VIDEO_SKIP_MS = 1000L

/**
 * Parameters for [VideoSlide]. Groups related configuration to reduce parameter count.
 */
data class VideoSlideParams(
    val uri: String,
    val isCurrentPage: Boolean,
    val isPaused: Boolean,
    val togglePause: () -> Unit,
    val coroutineScope: CoroutineScope,
    val mediaUris: List<SlideshowMedia>,
    val pagerState: PagerState,
    val currentPage: Int,
    val isSoundEnabled: Boolean = false,
    val rotateLandscapeMedia: Boolean = true,
    val rotateClockwise: Boolean = true,
    val autoSkipEnabled: Boolean = false,
    val autoSkipTimerSeconds: Float = 0f,
    val randomStartEnabled: Boolean = false,
    /** Whether the player controls are shown; the caller owns this, so they match its own overlay. */
    val controlsVisible: Boolean = false,
    /** A tap on the video outside the player controls. */
    val onTap: () -> Unit = {},
    // false in the in-app viewer: a finished or failing video stays on its page instead of advancing the pager
    val autoAdvanceEnabled: Boolean = true,
    // true in the in-app viewer: the video repeats instead of stopping at its end
    val loopPlayback: Boolean = false
)

/**
 * Project: Keepsake
 * File: VideoSlide
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * Composable to display a video using Media3 ExoPlayer.
 * When [rotateLandscapeMedia] is true, landscape videos (width > height) are displayed rotated
 * 90° to fill portrait screens. The entire PlayerView (including controls) is sized at landscape
 * dimensions and rotated — TextureView is required for graphicsLayer rotation to affect the
 * video surface (SurfaceView is composited at a separate hardware layer and ignores transforms).
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoSlide(params: VideoSlideParams) {
    val uri = params.uri
    val isCurrentPage = params.isCurrentPage
    val isPaused = params.isPaused
    val togglePause = params.togglePause
    val coroutineScope = params.coroutineScope
    val mediaUris = params.mediaUris
    val pagerState = params.pagerState
    val currentPage = params.currentPage
    val isSoundEnabled = params.isSoundEnabled
    val rotateLandscapeMedia = params.rotateLandscapeMedia
    val rotateClockwise = params.rotateClockwise
    val autoSkipEnabled = params.autoSkipEnabled
    val autoSkipTimerSeconds = params.autoSkipTimerSeconds
    val randomStartEnabled = params.randomStartEnabled
    val autoAdvanceEnabled = params.autoAdvanceEnabled
    val loopPlayback = params.loopPlayback
    val context = LocalContext.current
    val encryptedFolderSession = rememberEncryptedFolderSession()
    var videoSize by remember { mutableStateOf<VideoSize?>(null) }
    // Guards the one-time random seek per video load (reset whenever a new uri is composed).
    var hasAppliedRandomStart by remember(uri) { mutableStateOf(false) }

    // controller visibility comes from the caller, not PlayerView's own timeout/tap-toggle
    // machinery, which proved unreliable inside a HorizontalPager (controls stuck up, taps ignored)
    val controlsVisible = params.controlsVisible
    val currentOnTap by rememberUpdatedState(params.onTap)
    val currentTogglePause by rememberUpdatedState(togglePause)
    val currentIsPaused by rememberUpdatedState(isPaused)
    val currentIsCurrentPage by rememberUpdatedState(isCurrentPage)

    // Create RenderersFactory that prefers software decoders to bypass hardware codec issues
    val renderersFactory = remember {
        DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)
    }

    // Initialize ExoPlayer with the custom RenderersFactory
    val exoPlayer = remember(uri) {
        ExoPlayer.Builder(context, renderersFactory)
            .setAnalyticsCollector(DefaultAnalyticsCollector(Clock.DEFAULT))
            .build().apply {
                setVideo(uri, encryptedFolderSession)
                playWhenReady = false
                prepare()
            }
    }

    LaunchedEffect(exoPlayer, loopPlayback) {
        exoPlayer.repeatMode = if (loopPlayback) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    // Release ExoPlayer when composable is disposed
    DisposableEffect(uri) {
        onDispose {
            exoPlayer.release()
        }
    }

    // Control sound based on isSoundEnabled
    DisposableEffect(isSoundEnabled) {
        exoPlayer.volume = if (isSoundEnabled) 1f else 0f
        onDispose {}
    }

    // leaving the app stops the video, as in the viewer; the listener below reports it as a pause
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { exoPlayer.pause() }

    // Control playback based on whether this is the current page and pause state
    LaunchedEffect(isCurrentPage, isPaused) {
        if (isCurrentPage && !isPaused) {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                // Restart video if it ended
                exoPlayer.seekTo(0)
            }
            exoPlayer.playWhenReady = true
        } else {
            exoPlayer.playWhenReady = false
        }
    }

    // an unreadable encrypted video can fail while its page is still sliding in, before the listener
    // below may move on, and without the auto-skip nothing else would
    LaunchedEffect(exoPlayer, isCurrentPage, autoAdvanceEnabled) {
        if (EncryptedMediaUri.idOf(uri) == null || !isCurrentPage || !autoAdvanceEnabled) return@LaunchedEffect
        delay(FAILED_VIDEO_SKIP_MS)
        if (exoPlayer.playerError != null) {
            coroutineScope.launch { pagerState.animateScrollToPage((currentPage + 1) % mediaUris.size) }
        }
    }

    // Listener for video playback state and video size (for landscape rotation)
    DisposableEffect(
        exoPlayer, coroutineScope, pagerState, currentPage, mediaUris, isPaused, rotateLandscapeMedia,
        randomStartEnabled, autoSkipEnabled, autoSkipTimerSeconds, autoAdvanceEnabled
    ) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_READY -> {
                        // With autoskip, pick a start point that still leaves the full autoskip
                        // duration before the video ends, so autoskip never cuts the video off
                        // partway through unexpectedly early. Without autoskip the video plays to
                        // its natural end, so any start leaving just the margin is fine.
                        if (!hasAppliedRandomStart && randomStartEnabled) {
                            hasAppliedRandomStart = true
                            val duration = exoPlayer.duration
                            // buffering and seek imprecision eat into the remaining time, so a margin
                            // is kept on top of the autoskip duration; otherwise a start that lands
                            // right at the limit runs out early and the video restarts from 0
                            val requiredRemainingMillis = RANDOM_START_MARGIN_MS +
                                if (autoSkipEnabled) (autoSkipTimerSeconds * 1000L).toLong() else 0L
                            val latestStart = duration - requiredRemainingMillis
                            if (duration > 0 && latestStart > 0) {
                                exoPlayer.seekTo(Random.nextLong(0L, latestStart + 1))
                            }
                        }
                    }
                    Player.STATE_ENDED -> {
                        coroutineScope.launch {
                            val currentPagerPage = pagerState.currentPage
                            if (autoAdvanceEnabled && currentPagerPage == currentPage && !isPaused) {
                                val nextPage = (currentPagerPage + 1) % mediaUris.size
                                pagerState.animateScrollToPage(nextPage)
                            }
                        }
                    }
                    else -> {}
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                coroutineScope.launch {
                    val currentPagerPage = pagerState.currentPage
                    if (autoAdvanceEnabled && currentPagerPage == currentPage) {
                        val nextPage = (currentPagerPage + 1) % mediaUris.size
                        pagerState.animateScrollToPage(nextPage)
                    }
                }
            }

            // the player's own play/pause button: the caller keeps the state and holds its timer;
            // changes made by the effect above already match isPaused and are ignored here
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST &&
                    currentIsCurrentPage && playWhenReady == currentIsPaused
                ) {
                    currentTogglePause()
                }
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                videoSize = size
            }
        }

        exoPlayer.addListener(listener)

        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    val isLandscape = videoSize?.let { it.width > it.height } == true
    val shouldRotate = rotateLandscapeMedia && isLandscape

    // For landscape video the PlayerView is laid out as if the screen were turned (width and height
    // swapped), so the video fills it without letterboxing, and View.rotation turns it back. It sits
    // in a full-screen FrameLayout because Compose hit-tests the unrotated bounds of an AndroidView:
    // without the frame, touches near the top and bottom of the screen never reached the player.
    // TextureView is required because it draws into the same GPU layer as the View hierarchy —
    // SurfaceView has a separate hardware overlay that ignores view transforms entirely.
    val containerSize = LocalWindowInfo.current.containerSize

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                val playerView = createPlayerViewWithTextureSurface(ctx).apply {
                    player = exoPlayer
                    useController = true
                    // Disable PlayerView's own auto-hide/tap-toggle/auto-show — controlsVisible
                    // above is the single source of truth, applied explicitly in `update` below.
                    controllerShowTimeoutMs = 0
                    controllerHideOnTouch = false
                    controllerAutoShow = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setOnClickListener { currentOnTap() }
                }
                FrameLayout(ctx).apply { addView(playerView) }
            },
            // View.rotation (not graphicsLayer) remaps touch events through the
            // rotation matrix, so controls remain tappable at their visual positions.
            update = { frame ->
                val playerView = frame.getChildAt(0) as PlayerView
                val width = if (shouldRotate) containerSize.height else FrameLayout.LayoutParams.MATCH_PARENT
                val height = if (shouldRotate) containerSize.width else FrameLayout.LayoutParams.MATCH_PARENT
                val current = playerView.layoutParams
                if (current.width != width || current.height != height) {
                    playerView.layoutParams = FrameLayout.LayoutParams(width, height, Gravity.CENTER)
                }
                playerView.rotation = if (shouldRotate) (if (rotateClockwise) 90f else -90f) else 0f
                if (controlsVisible) playerView.showController() else playerView.hideController()
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

private fun createPlayerViewWithTextureSurface(context: android.content.Context): PlayerView {
    val parser = context.resources.getXml(R.xml.player_view_texture)
    parser.next()
    parser.nextTag()
    val attrs = android.util.Xml.asAttributeSet(parser)
    return PlayerView(context, attrs)
}
