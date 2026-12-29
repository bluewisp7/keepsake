package app.keepsake.gallery.ui.component.viewer

import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.common.HoldEncryptedIdleLock
import app.keepsake.gallery.ui.component.common.dialogs.AddTagDialog
import app.keepsake.gallery.ui.component.common.dialogs.ConfirmationDialog
import app.keepsake.gallery.ui.component.common.rememberErrorSnackbarState
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.FileOpenUtils
import app.keepsake.gallery.utils.FilePathUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.saket.telephoto.zoomable.ZoomableState
import java.io.File

/**
 * Project: Keepsake
 * File: ViewerOverlay
 *
 * The full-window media viewer, drawn above the whole app (MainScreen hosts it over the Scaffold)
 * so the grid stays alive behind it. Behaves like Telegram's media viewer:
 * - opens by growing the tapped thumbnail into the full-screen media, closes by flying back into
 *   the current item's thumbnail (or shrinking and fading when that thumbnail is off screen)
 * - at 1x, dragging up or down moves the media and fades the background; let go far enough or
 *   fling to close, otherwise it springs back
 * - tap toggles the bars (and the system bars); pages are separated by a black gap
 * - back (including the predictive back gesture) closes with the same animation
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun ViewerOverlay() {
    val controller = rememberViewerController()
    val session by controller.session.collectAsState()
    val notice by controller.notice.collectAsState()
    val context = LocalContext.current
    LaunchedEffect(notice) {
        notice?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            controller.clearNotice()
        }
    }
    val current = session ?: return
    val isEncryptedFolderOpen by rememberEncryptedFolderSession().isOpen.collectAsState()
    val hasEncryptedItems = remember(current) { current.items.any { it.encryptedId != null } }
    if (hasEncryptedItems && !isEncryptedFolderOpen) {
        // locked while in view: gone at once, without the closing animation
        LaunchedEffect(current.id) { controller.close() }
        return
    }
    key(current.id) {
        ViewerHost(session = current, controller = controller)
    }
}

/** Where the overlay sits in the window; written at placement, read at draw. */
private class OverlayGeometry {
    var originInWindow: Offset = Offset.Zero
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ViewerHost(session: ViewerSession, controller: ViewerController) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val viewModel: ViewerViewModel = hiltViewModel()
    val player = rememberViewerPlayer()

    val items = session.items
    val currentItems by rememberUpdatedState(items)
    val pagerState = rememberPagerState(
        initialPage = controller.currentIndex.coerceIn(0, items.lastIndex)
    ) { currentItems.size }

    // a removed item shifts the list under the pager: follow the controller's index
    LaunchedEffect(items) {
        val index = controller.currentIndex.coerceIn(0, items.lastIndex)
        if (pagerState.currentPage != index) pagerState.scrollToPage(index)
    }

    val currentPage = pagerState.currentPage.coerceIn(0, items.lastIndex)
    val currentItem = items[currentPage]
    val settledItem = items.getOrNull(pagerState.settledPage)

    // ---- motion state ----
    val geometry = remember { OverlayGeometry() }
    val openProgress = remember { Animatable(if (controller.hasPlayedOpenAnimation) 1f else 0f) }
    var dismissOffsetY by remember { mutableFloatStateOf(0f) }
    var backProgress by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }
    // thumbnail the media grows out of / flies back into; null = shrink and fade instead
    var transitionSource by remember {
        mutableStateOf(
            if (controller.hasPlayedOpenAnimation) null
            else ViewerThumbnailRegistry.visibleBounds(items[session.startIndex.coerceIn(0, items.lastIndex)].fileId)
        )
    }
    val isFullyOpen by remember { derivedStateOf { openProgress.value >= 1f } }
    val currentAspect by produceState(MediaAspectRatios.cached(currentItem), currentItem) {
        value = MediaAspectRatios.resolve(currentItem)
    }

    val zoomStates = remember { mutableStateMapOf<String, ZoomableState>() }
    fun isCurrentZoomedIn(): Boolean = zoomStates[currentItems.getOrNull(pagerState.currentPage)?.fileId]?.isZoomedIn == true

    // ---- chrome state ----
    var chromeVisible by remember { mutableStateOf(true) }
    var chromeInteraction by remember { mutableIntStateOf(0) }
    val isVideoActive = settledItem?.isVideo == true && player.currentUri == settledItem.uri
    // a tap hides the bars and controls even over a paused video, so a paused frame can be looked at
    val showChrome = chromeVisible && !isDragging && !isClosing && isFullyOpen
    val seekIndicator = remember { SeekIndicatorState() }

    // ---- dialogs ----
    var itemPendingDelete by remember { mutableStateOf<ViewerItem?>(null) }
    var itemToTag by remember { mutableStateOf<ViewerItem?>(null) }

    fun close() {
        if (isClosing) return
        isClosing = true
        val closingItem = currentItems.getOrNull(pagerState.currentPage)
        transitionSource = if (closingItem == null || isCurrentZoomedIn()) null
        else ViewerThumbnailRegistry.visibleBounds(closingItem.fileId)
        coroutineScope.launch {
            openProgress.animateTo(
                0f,
                tween(AppConstants.VIEWER_CLOSE_DURATION_MS, easing = FastOutSlowInEasing)
            )
            controller.close()
        }
    }

    // ---- effects ----
    ViewerDarkSystemBarsEffect()
    ViewerImmersiveEffect(areBarsVisible = chromeVisible || isClosing)
    ViewerKeepScreenOnEffect(isEnabled = isVideoActive && player.playWhenReady)
    HoldEncryptedIdleLock(isPlaying = isVideoActive && player.playWhenReady && !player.hasError)

    LaunchedEffect(Unit) {
        if (!controller.hasPlayedOpenAnimation) {
            openProgress.animateTo(
                1f,
                tween(AppConstants.VIEWER_OPEN_DURATION_MS, easing = LinearOutSlowInEasing)
            )
            controller.markOpenAnimationPlayed()
        }
    }

    // the viewer holds the current item, so its grid thumbnail is not drawn (as in Telegram)
    LaunchedEffect(currentItem.fileId) {
        ViewerThumbnailRegistry.hiddenFileId = currentItem.fileId
    }
    DisposableEffect(Unit) {
        onDispose { ViewerThumbnailRegistry.hiddenFileId = null }
    }

    // the shared player follows the settled page; the grid behind scrolls along to it
    LaunchedEffect(settledItem) {
        player.holdSpeed(false)
        if (settledItem?.isVideo == true) player.load(settledItem.uri) else player.unload()
        controller.onPageShown(pagerState.settledPage)
    }

    // a playing video hides the bars after a moment, like a video player
    LaunchedEffect(chromeVisible, chromeInteraction, isVideoActive, player.playWhenReady) {
        if (chromeVisible && isVideoActive && player.playWhenReady) {
            delay(VIDEO_CHROME_AUTO_HIDE_MS)
            chromeVisible = false
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }

    PredictiveBackHandler(enabled = !isClosing) { progress ->
        try {
            progress.collect { backEvent -> backProgress = backEvent.progress }
            close()
        } catch (e: CancellationException) {
            coroutineScope.launch { animate(backProgress, 0f) { value, _ -> backProgress = value } }
        }
    }

    val minFlingVelocity = with(density) { AppConstants.VIEWER_DISMISS_MIN_FLING_VELOCITY.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPlaced { geometry.originInWindow = it.positionInWindow() }
            .drawBehind {
                val dragAlpha = ViewerTransition.dismissBackgroundAlpha(dismissOffsetY, size.height)
                val alpha = openProgress.value * dragAlpha * (1f - BACK_GESTURE_FADE * backProgress)
                drawRect(Color.Black.copy(alpha = alpha.coerceIn(0f, 1f)))
            }
            // swipe up/down to dismiss; also makes the overlay hit-testable so touches never reach
            // the grid behind it
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (isClosing || !isFullyOpen || isCurrentZoomedIn() || player.isSpeedHeld) return@awaitEachGesture
                    var overSlop = 0f
                    val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                        change.consume()
                        overSlop = over
                    } ?: return@awaitEachGesture
                    if (isCurrentZoomedIn()) return@awaitEachGesture
                    isDragging = true
                    dismissOffsetY += overSlop
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(start.uptimeMillis, start.position)
                    while (true) {
                        // initial pass: once dismissing, the pager and the page never see the drag
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == start.id } ?: break
                        if (!change.pressed) break
                        dismissOffsetY += change.positionChange().y
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        event.changes.forEach { it.consume() }
                    }
                    isDragging = false
                    val velocityY = velocityTracker.calculateVelocity().y
                    if (ViewerTransition.shouldDismiss(dismissOffsetY, velocityY, size.height.toFloat(), minFlingVelocity)) {
                        close()
                    } else {
                        coroutineScope.launch {
                            animate(dismissOffsetY, 0f, velocityY, spring(stiffness = 500f)) { value, _ ->
                                dismissOffsetY = value
                            }
                        }
                    }
                }
            }
    ) {
        HorizontalPager(
            state = pagerState,
            pageSpacing = AppConstants.VIEWER_PAGE_GAP,
            beyondViewportPageCount = 1,
            userScrollEnabled = isFullyOpen && !isClosing,
            key = { index -> currentItems.getOrNull(index)?.fileId ?: index },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val layerSize = size
                    val fullRect = Rect(Offset.Zero, layerSize)
                    val fitted = ViewerTransition.fitRect(currentAspect ?: (layerSize.width / layerSize.height), fullRect)
                    // where the media rests at full progress: dragged, and shrunk by a back gesture
                    val backScale = 1f - BACK_GESTURE_SHRINK * backProgress
                    val restingCenter = fitted.center + Offset(0f, dismissOffsetY)
                    val resting = Rect(
                        restingCenter.x - fitted.width * backScale / 2f,
                        restingCenter.y - fitted.height * backScale / 2f,
                        restingCenter.x + fitted.width * backScale / 2f,
                        restingCenter.y + fitted.height * backScale / 2f
                    )
                    val progress = openProgress.value
                    val source = transitionSource
                    val target = if (source != null) {
                        val thumbnail = source.boundsInWindow.translate(-geometry.originInWindow)
                        val sourceMedia = when (source.scale) {
                            ViewerThumbnailScale.Crop -> ViewerTransition.coverRect(fitted.width / fitted.height, thumbnail)
                            ViewerThumbnailScale.FitMedia -> ViewerTransition.fitRect(fitted.width / fitted.height, thumbnail)
                        }
                        ViewerTransition.lerp(sourceMedia, resting, progress)
                    } else {
                        val scale = AppConstants.VIEWER_FALLBACK_CLOSE_SCALE +
                            (1f - AppConstants.VIEWER_FALLBACK_CLOSE_SCALE) * progress
                        Rect(
                            resting.center.x - resting.width * scale / 2f,
                            resting.center.y - resting.height * scale / 2f,
                            resting.center.x + resting.width * scale / 2f,
                            resting.center.y + resting.height * scale / 2f
                        )
                    }
                    val transform = ViewerTransition.layerTransform(fitted, target, layerSize)
                    scaleX = transform.scaleX
                    scaleY = transform.scaleY
                    translationX = transform.translationX
                    translationY = transform.translationY
                    alpha = if (source != null) 1f else progress
                    if (source != null && source.scale == ViewerThumbnailScale.Crop && progress < 1f) {
                        // visible window area, mapped back into the layer's untransformed coordinates
                        val thumbnail = source.boundsInWindow.translate(-geometry.originInWindow)
                        val clipWindow = ViewerTransition.lerp(thumbnail, resting, progress)
                        val kx = fitted.width / target.width
                        val ky = fitted.height / target.height
                        shape = RectClipShape(
                            Rect(
                                fitted.left + (clipWindow.left - target.left) * kx,
                                fitted.top + (clipWindow.top - target.top) * ky,
                                fitted.left + (clipWindow.right - target.left) * kx,
                                fitted.top + (clipWindow.bottom - target.top) * ky
                            )
                        )
                        clip = true
                    } else {
                        clip = false
                    }
                }
        ) { page ->
            val item = currentItems.getOrNull(page) ?: return@HorizontalPager
            val zoomState = rememberViewerZoomState()
            DisposableEffect(item.fileId, zoomState) {
                zoomStates[item.fileId] = zoomState
                onDispose { zoomStates.remove(item.fileId) }
            }
            // a page swiped away comes back unzoomed, like in Telegram
            val isSettledPage = pagerState.settledPage == page
            LaunchedEffect(isSettledPage) {
                if (!isSettledPage && zoomState.isZoomedIn) zoomState.resetZoom(snap())
            }
            val onTap = { chromeVisible = !chromeVisible }
            if (item.isVideo) {
                ViewerVideoPage(
                    item = item,
                    player = player,
                    isActive = isSettledPage,
                    zoomState = zoomState,
                    onTap = onTap,
                    onSideTap = { zone ->
                        if (seekIndicator.isRunning(zone)) {
                            player.seekBy(if (zone == TapZone.Start) -AppConstants.VIEWER_SEEK_STEP_MS else AppConstants.VIEWER_SEEK_STEP_MS)
                            seekIndicator.onSeek(zone)
                            true
                        } else {
                            false
                        }
                    },
                    onSeekDoubleTap = { zone ->
                        player.seekBy(if (zone == TapZone.Start) -AppConstants.VIEWER_SEEK_STEP_MS else AppConstants.VIEWER_SEEK_STEP_MS)
                        seekIndicator.onSeek(zone)
                    }
                )
            } else {
                ViewerImagePage(item = item, zoomState = zoomState, onTap = onTap)
            }
        }

        if (isVideoActive) {
            ViewerSeekIndicator(seekIndicator)
            ViewerPlayPauseButton(
                player = player,
                visible = showChrome
            )
        }

        ViewerSpeedHeldBadge(
            visible = player.isSpeedHeld,
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                .padding(top = 64.dp)
        )

        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(tween(AppConstants.VIEWER_CHROME_FADE_MS)),
            exit = fadeOut(tween(AppConstants.VIEWER_CHROME_FADE_MS)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            ViewerTopBar(
                position = currentPage + 1,
                total = items.size,
                isVideo = currentItem.isVideo,
                chosenSpeed = player.chosenSpeed,
                onBack = { close() },
                onDelete = { itemPendingDelete = currentItem },
                onOpenExternally = {
                    val mimeType = FilePathUtils.getMimeType(File(currentItem.uri))
                    player.pause()
                    FileOpenUtils.openExternally(context, currentItem.uri, mimeType)
                },
                onShare = {
                    player.pause()
                    FileOpenUtils.shareFiles(context, listOf(currentItem.uri))
                },
                onSpeedChosen = { player.chooseSpeed(it) },
                isPlainFile = currentItem.encryptedId == null
            )
        }

        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(tween(AppConstants.VIEWER_CHROME_FADE_MS)),
            exit = fadeOut(tween(AppConstants.VIEWER_CHROME_FADE_MS)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            ViewerBottomBar(
                item = currentItem,
                onAddTag = { itemToTag = currentItem }
            ) {
                if (isVideoActive && currentItem == settledItem) {
                    ViewerSeekBar(player = player, onInteraction = { chromeInteraction++ })
                }
                if (items.size > 1) {
                    ViewerThumbnailStrip(
                        items = items,
                        pagerState = pagerState,
                        onInteraction = { chromeInteraction++ },
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
            }
        }

        val snackbarHostState = rememberErrorSnackbarState(
            errorMessage = viewModel.errorMessage.collectAsState().value,
            onErrorShown = viewModel::clearErrorMessage
        )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 160.dp)
        )
    }

    itemPendingDelete?.let { item ->
        ConfirmationDialog(
            title = stringResource(R.string.viewer_delete_title),
            message = if (item.encryptedId == null) stringResource(R.string.viewer_delete_message, item.name)
                else pluralStringResource(R.plurals.encrypted_delete_message, 1, 1),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = {
                itemPendingDelete = null
                if (player.currentUri == item.uri) player.unload()
                viewModel.delete(item)
            },
            onDismiss = { itemPendingDelete = null }
        )
    }

    itemToTag?.let { item ->
        AddTagDialog(
            onDismiss = { itemToTag = null },
            onConfirm = { tagNames ->
                itemToTag = null
                viewModel.addTags(item, tagNames)
            },
            targetFileIds = setOf(item.contentId)
        )
    }
}

private const val VIDEO_CHROME_AUTO_HIDE_MS = 3000L
private const val BACK_GESTURE_SHRINK = 0.1f
private const val BACK_GESTURE_FADE = 0.3f

/** Clips a layer to [rect] in the layer's own coordinates. */
private class RectClipShape(private val rect: Rect) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(rect)
}
