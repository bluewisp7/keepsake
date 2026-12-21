package app.keepsake.gallery.ui.component.slideshow

import app.keepsake.gallery.ui.component.common.EmptyState
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.common.dialogs.AddTagDialog
import app.keepsake.gallery.ui.component.common.rememberErrorSnackbarState
import app.keepsake.gallery.ui.component.slideshow.slides.ImageSlide
import app.keepsake.gallery.ui.component.slideshow.slides.SlideshowImagePrefetch
import app.keepsake.gallery.ui.component.slideshow.slides.VideoSlide
import app.keepsake.gallery.ui.component.slideshow.slides.VideoSlideParams
import app.keepsake.gallery.ui.component.viewer.ViewerDarkSystemBarsEffect
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import app.keepsake.gallery.utils.AppConstants
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Project: Keepsake
 * File: SlideshowScreen
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SlideshowScreen(
    mediaUris: List<String>,        // Mix of images and videos
    navController: NavController,
    viewModel: SlideshowViewModel = hiltViewModel()
) {
    val activity = LocalActivity.current
    val rotateLandscapeMedia by viewModel.rotateLandscapeMedia.collectAsState()
    val rotateClockwise by viewModel.rotateClockwise.collectAsState()
    val showPhotos by viewModel.showPhotos.collectAsState()
    val showVideos by viewModel.showVideos.collectAsState()
    val autoSkipTimer by viewModel.autoSkipTimer.collectAsState()
    val autoSkipEnabled by viewModel.autoSkipEnabled.collectAsState()
    val allowVideoSound by viewModel.allowVideoSound.collectAsState()
    val randomVideoStart by viewModel.randomVideoStart.collectAsState()
    val shuffle by viewModel.shuffle.collectAsState()
    val isSettingsConfigured by viewModel.isSettingsConfigured.collectAsState()
    val isImagesPaused by viewModel.isImagesPaused.collectAsState()
    val isSlideshowPaused by viewModel.isSlideshowPaused.collectAsState()
    val currentPageIndex by viewModel.currentPageIndex.collectAsState()
    val tagDialogState by viewModel.tagDialogState.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val showPhotoGuide by viewModel.showPhotoGuide.collectAsState()

    // Keep screen on while in slideshow
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // nothing came in (an empty library, or a slideshow restored after process death, whose list
    // lived only in memory): say so straight away instead of asking for settings first
    if (mediaUris.isEmpty()) {
        SlideshowEmptyState(
            body = stringResource(R.string.slideshow_empty_none),
            onBack = { navController.popBackStack() }
        )
        return
    }

    // Settings Dialog (only show if not yet configured)
    val isStoredSettingsLoaded by viewModel.isStoredSettingsLoaded.collectAsState()
    if (!isSettingsConfigured && isStoredSettingsLoaded) {
        // black from the start, so the light theme does not flash white before the first slide
        ViewerDarkSystemBarsEffect()
        Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        SlideshowSettingsDialog(
            onDismiss = {
                navController.popBackStack()
            },
            onConfirm = { photos, videos, timer, skipEnabled, videoSound, rotate, randomStart, clockwise, shuffled ->
                viewModel.setSettingsFromDialog(
                    showPhotos = photos,
                    showVideos = videos,
                    autoSkipTimer = timer,
                    autoSkipEnabled = skipEnabled,
                    allowVideoSound = videoSound,
                    rotateLandscapeMedia = rotate,
                    randomVideoStart = randomStart,
                    rotateClockwise = clockwise,
                    shuffle = shuffled
                )
            },
            initialShowPhotos = showPhotos,
            initialShowVideos = showVideos,
            initialAutoSkipTimer = autoSkipTimer,
            initialAutoSkipEnabled = autoSkipEnabled,
            initialAllowVideoSound = allowVideoSound,
            initialRotateLandscapeMedia = rotateLandscapeMedia,
            initialRotateClockwise = rotateClockwise,
            initialRandomVideoStart = randomVideoStart,
            initialShuffle = shuffle
        )

        // Do not proceed with slideshow until settings are configured
        return
    }

    // Filter media based on selected types; shuffled, or kept in the order the caller passed them
    val filteredMediaUris = remember(showPhotos, showVideos, shuffle) {
        mediaUris.filter { uri ->
            val extension = uri.substringAfterLast('.', "").lowercase()
            (showPhotos && AppConstants.SUPPORTED_IMAGE_FORMATS.contains(extension)) ||
                (showVideos && AppConstants.SUPPORTED_VIDEO_FORMATS.contains(extension))
        }.let { if (shuffle) it.shuffled() else it }
    }

    if (filteredMediaUris.isEmpty()) {
        SlideshowEmptyState(
            body = stringResource(R.string.slideshow_empty_filtered),
            onBack = { navController.popBackStack() }
        )
        return
    }

    // black around the slides and behind the system bars in both themes, like the viewer
    ViewerDarkSystemBarsEffect()

    // immersive while slides are on screen: system bars hidden, a swipe from the edge shows them
    // for a moment; restored when the slideshow leaves composition
    val view = LocalView.current
    DisposableEffect(activity, view) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    val pagerState = rememberPagerState(
        pageCount = { filteredMediaUris.size },
        initialPage = currentPageIndex.coerceIn(0, (filteredMediaUris.size - 1).coerceAtLeast(0))
    )
    val coroutineScope = rememberCoroutineScope()

    // the player's own pause button: stops this one video, and is forgotten on the next slide. The
    // overlay's pause (isSlideshowPaused) is the other one: it stays on the slide, the video plays on
    var isVideoPaused by remember(pagerState.currentPage) { mutableStateOf(false) }
    // no moving on while the slideshow or the video is paused, or while the add-tag dialog is up
    val isTimerHeld = isSlideshowPaused || isVideoPaused || tagDialogState != SlideshowTagDialogState.Closed

    // a tap on any slide shows or hides the overlay, and on a video the player controls with it.
    // They hide OVERLAY_AUTO_HIDE_MS after the last interaction while something moves, a video that
    // plays on in a paused slideshow included; over a paused video or photo they stay until the next tap.
    var isOverlayVisible by remember { mutableStateOf(false) }
    var overlayInteractionCount by remember { mutableIntStateOf(0) }
    val snackbarHostState = rememberErrorSnackbarState(errorMessage) { viewModel.clearError() }
    val isCurrentSlideImage = AppConstants.SUPPORTED_IMAGE_FORMATS.contains(
        filteredMediaUris[pagerState.currentPage].substringAfterLast('.', "").lowercase()
    )
    val isCurrentSlidePaused = isSlideshowPaused || (isCurrentSlideImage && isImagesPaused)
    val isPictureStill = isVideoPaused || (isCurrentSlideImage && isCurrentSlidePaused)

    LaunchedEffect(isOverlayVisible, overlayInteractionCount, isPictureStill) {
        if (isOverlayVisible && !isPictureStill) {
            delay(OVERLAY_AUTO_HIDE_MS)
            isOverlayVisible = false
        }
    }

    // Update current page index when pager state changes; a photo on screen counts this
    // slideshow for the long-press guide
    LaunchedEffect(pagerState.currentPage) {
        viewModel.setCurrentPageIndex(pagerState.currentPage)
        val extension = filteredMediaUris[pagerState.currentPage].substringAfterLast('.', "").lowercase()
        if (AppConstants.SUPPORTED_IMAGE_FORMATS.contains(extension)) viewModel.onPhotoShown()
    }

    // the guide steps aside on its own after a while; only "Got it" stops it for good
    LaunchedEffect(showPhotoGuide) {
        if (showPhotoGuide) {
            delay(PHOTO_GUIDE_AUTO_HIDE_MS)
            viewModel.dismissPhotoGuide(forGood = false)
        }
    }

    // Auto-skip logic for images (ALWAYS auto-advance after 5 seconds when not paused).
    // Launch scroll in coroutineScope so it's not cancelled when currentPage changes during
    // the animation — LaunchedEffect(currentPage) would restart and cancel mid-scroll.
    LaunchedEffect(pagerState.currentPage, isImagesPaused, isTimerHeld) {
        val page = pagerState.currentPage
        val currentUri = filteredMediaUris[page]
        val extension = currentUri.substringAfterLast('.', "").lowercase()
        val isImage = AppConstants.SUPPORTED_IMAGE_FORMATS.contains(extension)

        if (isImage && !isImagesPaused && !isTimerHeld) {
            delay(PHOTO_SLIDE_SECONDS * 1000L)
            val nextPage = (page + 1) % filteredMediaUris.size
            coroutineScope.launch {
                pagerState.animateScrollToPage(nextPage)
            }
        }
    }

    // Auto-skip timer for videos (only when autoskip is enabled).
    // Same pattern: launch scroll in coroutineScope so animation isn't cancelled mid-way.
    LaunchedEffect(pagerState.currentPage, autoSkipEnabled, autoSkipTimer, isTimerHeld) {
        val startPage = pagerState.currentPage
        val currentUri = filteredMediaUris[startPage]
        val extension = currentUri.substringAfterLast('.', "").lowercase()
        val isVideo = AppConstants.SUPPORTED_VIDEO_FORMATS.contains(extension)

        if (isVideo && autoSkipEnabled && !isTimerHeld) {
            val delayInMillis = (autoSkipTimer * 1000L).toLong()
            delay(delayInMillis)

            if (pagerState.currentPage == startPage) {
                val nextPage = (startPage + 1) % filteredMediaUris.size
                coroutineScope.launch {
                    pagerState.animateScrollToPage(nextPage)
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // Status Indicator
        val currentUri = if (filteredMediaUris.isNotEmpty()) {
            filteredMediaUris[pagerState.currentPage]
        } else ""

        val extension = currentUri.substringAfterLast('.', "").lowercase()
        val isCurrentImage = AppConstants.SUPPORTED_IMAGE_FORMATS.contains(extension)
        val isCurrentVideo = AppConstants.SUPPORTED_VIDEO_FORMATS.contains(extension)
        val currentPauseState = isCurrentSlidePaused

        // second line of the overlay: what the slideshow timer does on this slide
        val statusText = when {
            isVideoPaused -> stringResource(R.string.slideshow_status_video_paused)
            currentPauseState && isCurrentVideo -> stringResource(R.string.slideshow_status_paused_video_plays)
            currentPauseState -> stringResource(R.string.slideshow_status_paused)
            isCurrentImage -> stringResource(R.string.slideshow_status_photo, PHOTO_SLIDE_SECONDS)
            isCurrentVideo && autoSkipEnabled ->
                stringResource(R.string.slideshow_status_auto_skip, autoSkipTimer.toInt())
            isCurrentVideo -> stringResource(R.string.slideshow_status_to_end)
            else -> null
        }

        SlideshowImagePrefetch(
            mediaUris = filteredMediaUris,
            currentPage = pagerState.currentPage,
            rotateLandscapeMedia = rotateLandscapeMedia,
            rotateClockwise = rotateClockwise,
        )

        // Main pager with mixed content
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { pageIndex ->
            val uri = filteredMediaUris[pageIndex]
            val extension = uri.substringAfterLast('.', "").lowercase()

            val isImage = AppConstants.SUPPORTED_IMAGE_FORMATS.contains(extension)
            val isVideo = AppConstants.SUPPORTED_VIDEO_FORMATS.contains(extension)

            when {
                isImage -> {
                    ImageSlide(
                        uri = uri,
                        isPaused = isImagesPaused,
                        onTogglePause = { viewModel.toggleImagesPaused() },
                        rotateLandscapeMedia = rotateLandscapeMedia,
                        rotateClockwise = rotateClockwise,
                        onTap = {
                            isOverlayVisible = !isOverlayVisible
                            overlayInteractionCount++
                        }
                    )
                }
                isVideo -> {
                    val isCurrentPage = pagerState.currentPage == pageIndex

                    VideoSlide(
                        params = VideoSlideParams(
                            uri = uri,
                            isCurrentPage = isCurrentPage,
                            // only the player's own button pauses the video; a paused slideshow and
                            // the add-tag dialog hold the timer, and the video plays on a loop
                            isPaused = isCurrentPage && isVideoPaused,
                            togglePause = {
                                isVideoPaused = !isVideoPaused
                                isOverlayVisible = true
                                overlayInteractionCount++
                            },
                            coroutineScope = coroutineScope,
                            mediaUris = filteredMediaUris,
                            pagerState = pagerState,
                            currentPage = pageIndex,
                            isSoundEnabled = allowVideoSound,
                            rotateLandscapeMedia = rotateLandscapeMedia,
                            rotateClockwise = rotateClockwise,
                            autoSkipEnabled = autoSkipEnabled,
                            autoSkipTimerSeconds = autoSkipTimer,
                            randomStartEnabled = randomVideoStart,
                            autoAdvanceEnabled = !isTimerHeld,
                            loopPlayback = isTimerHeld,
                            controlsVisible = isCurrentPage && isOverlayVisible,
                            onTap = {
                                isOverlayVisible = !isOverlayVisible
                                overlayInteractionCount++
                            }
                        )
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = stringResource(R.string.unsupported_format), color = Color.White)
                    }
                }
            }
        }

        // a rotated landscape video's player bar lies along the left screen edge when turned
        // clockwise and the right edge otherwise; the inset keeps the overlay off it. Applied to
        // every video page because whether the current video is landscape is only known inside VideoSlide.
        val edgePadding = AppConstants.SLIDESHOW_OVERLAY_EDGE_PADDING
        val playerBarInset = AppConstants.SLIDESHOW_OVERLAY_PLAYER_BAR_INSET
        val (overlayAlignment, overlayStartPadding, overlayEndPadding) = when {
            isCurrentVideo && rotateLandscapeMedia && rotateClockwise ->
                Triple(Alignment.TopEnd, playerBarInset, edgePadding)
            isCurrentVideo && rotateLandscapeMedia ->
                Triple(Alignment.TopStart, edgePadding, playerBarInset)
            else -> Triple(Alignment.TopCenter, edgePadding, edgePadding)
        }

        fun keepOverlayShown() {
            isOverlayVisible = true
            overlayInteractionCount++
        }

        AnimatedVisibility(
            visible = isOverlayVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(overlayAlignment)
                // the bars are hidden, but a swipe shows them over the slide for a moment
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                .padding(
                    start = overlayStartPadding,
                    end = overlayEndPadding,
                    top = AppConstants.SLIDESHOW_OVERLAY_TOP_PADDING
                )
        ) {
            SlideshowControlsOverlay(
                position = pagerState.currentPage + 1,
                total = filteredMediaUris.size,
                statusText = statusText,
                isPaused = currentPauseState,
                onPrevious = {
                    keepOverlayShown()
                    val previousPage = (pagerState.currentPage - 1 + filteredMediaUris.size) % filteredMediaUris.size
                    coroutineScope.launch { pagerState.animateScrollToPage(previousPage) }
                },
                onTogglePause = {
                    keepOverlayShown()
                    if (currentPauseState) viewModel.resumeSlideshow() else viewModel.pauseSlideshow()
                },
                onNext = {
                    keepOverlayShown()
                    val nextPage = (pagerState.currentPage + 1) % filteredMediaUris.size
                    coroutineScope.launch { pagerState.animateScrollToPage(nextPage) }
                },
                onAddTag = {
                    keepOverlayShown()
                    viewModel.openTagDialog(currentUri)
                }
            )
        }

        AnimatedVisibility(
            visible = showPhotoGuide,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                // below the controls, which a tap shows at the very top
                .padding(start = 16.dp, end = 16.dp, top = PHOTO_GUIDE_TOP_PADDING)
        ) {
            SlideshowPhotoGuide(onGotIt = { viewModel.dismissPhotoGuide(forGood = true) })
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    (tagDialogState as? SlideshowTagDialogState.Open)?.let { openState ->
        AddTagDialog(
            onDismiss = { viewModel.closeTagDialog() },
            onConfirm = { tagNames -> viewModel.addTagsToDialogFile(tagNames) },
            targetFileIds = setOf(openState.fileId)
        )
    }
}

private const val OVERLAY_AUTO_HIDE_MS = 3000L
// how long a photo stays before the slideshow moves on
private const val PHOTO_SLIDE_SECONDS = 5
private val PHOTO_GUIDE_TOP_PADDING = 100.dp
private const val PHOTO_GUIDE_AUTO_HIDE_MS = 12_000L

@Composable
private fun SlideshowEmptyState(body: String, onBack: () -> Unit) {
    EmptyState(
        icon = KeepsakeIcons.Slideshow,
        title = stringResource(R.string.slideshow_empty_title),
        body = body,
        actionLabel = stringResource(R.string.back),
        onAction = onBack,
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
    )
}
