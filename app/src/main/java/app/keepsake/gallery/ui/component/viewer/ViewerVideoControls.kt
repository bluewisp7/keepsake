package app.keepsake.gallery.ui.component.viewer

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.keepsake.gallery.R
import app.keepsake.gallery.utils.AppConstants
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Project: Keepsake
 * File: ViewerVideoControls
 *
 * Telegram-style video controls drawn over the viewer: the big centre play/pause, the seek bar
 * with elapsed/total time, the double-tap seek ripple and the "2x" badge while held.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** The running double-tap seek: which side and how far, so quick further taps add to it. */
@Stable
class SeekIndicatorState {
    var zone: TapZone? by mutableStateOf(null)
        private set
    var seconds: Int by mutableIntStateOf(0)
        private set

    /** Changes on every seek, restarting the indicator's hide timer. */
    var token: Long by mutableLongStateOf(0L)
        private set

    private var lastSeekAt = 0L

    fun isRunning(zone: TapZone): Boolean =
        this.zone == zone && SystemClock.uptimeMillis() - lastSeekAt < AppConstants.VIEWER_SEEK_INDICATOR_MS

    fun onSeek(zone: TapZone) {
        val stepSeconds = (AppConstants.VIEWER_SEEK_STEP_MS / 1000).toInt()
        seconds = if (isRunning(zone)) seconds + stepSeconds else stepSeconds
        this.zone = zone
        lastSeekAt = SystemClock.uptimeMillis()
        token++
    }

    fun hide() {
        zone = null
    }
}

/** Big round play/pause in the middle of the screen. */
@Composable
fun BoxScope.ViewerPlayPauseButton(player: ViewerPlayer, visible: Boolean) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(AppConstants.VIEWER_CHROME_FADE_MS)) + scaleIn(initialScale = 0.8f),
        exit = fadeOut(tween(AppConstants.VIEWER_CHROME_FADE_MS)) + scaleOut(targetScale = 0.8f),
        modifier = Modifier.align(Alignment.Center)
    ) {
        IconButton(
            onClick = { player.togglePlayPause() },
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f))
        ) {
            Icon(
                imageVector = if (player.playWhenReady) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = stringResource(if (player.playWhenReady) R.string.viewer_pause else R.string.viewer_play),
                tint = Color.White,
                modifier = Modifier.size(38.dp)
            )
        }
    }
}

/** Elapsed time, draggable progress bar and total time, Telegram style. */
@Composable
fun ViewerSeekBar(player: ViewerPlayer, onInteraction: () -> Unit, modifier: Modifier = Modifier) {
    var positionMs by remember { mutableLongStateOf(player.currentPositionMs) }
    var scrubFraction by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(player) {
        while (true) {
            if (scrubFraction == null) positionMs = player.currentPositionMs
            delay(AppConstants.VIEWER_PROGRESS_TICK_MS)
        }
    }

    val durationMs = player.durationMs
    val fraction = scrubFraction ?: if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val shownPositionMs = scrubFraction?.let { (it * durationMs).toLong() } ?: positionMs

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TimeLabel(shownPositionMs)
        var barWidth by remember { mutableFloatStateOf(1f) }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(32.dp)
                .pointerInput(player) {
                    detectTapGestures { tap ->
                        onInteraction()
                        val tapped = (tap.x / size.width).coerceIn(0f, 1f)
                        player.seekTo((tapped * player.durationMs).toLong(), isScrubbing = false)
                        positionMs = (tapped * player.durationMs).toLong()
                    }
                }
                .pointerInput(player) {
                    detectHorizontalDragGestures(
                        onDragStart = { start ->
                            barWidth = size.width.toFloat()
                            scrubFraction = (start.x / barWidth).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            scrubFraction?.let {
                                val target = (it * player.durationMs).toLong()
                                player.seekTo(target, isScrubbing = false)
                                positionMs = target
                            }
                            scrubFraction = null
                        },
                        onDragCancel = { scrubFraction = null },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            onInteraction()
                            val next = ((scrubFraction ?: 0f) + dragAmount / barWidth).coerceIn(0f, 1f)
                            scrubFraction = next
                            player.seekTo((next * player.durationMs).toLong(), isScrubbing = true)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            val isScrubbing = scrubFraction != null
            Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
                val trackHeight = 3.dp.toPx()
                val y = size.height / 2f
                val radius = CornerRadius(trackHeight / 2f)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.3f),
                    topLeft = Offset(0f, y - trackHeight / 2f),
                    size = Size(size.width, trackHeight),
                    cornerRadius = radius
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(0f, y - trackHeight / 2f),
                    size = Size(size.width * fraction, trackHeight),
                    cornerRadius = radius
                )
                drawCircle(
                    color = Color.White,
                    radius = (if (isScrubbing) 8.dp else 6.dp).toPx(),
                    center = Offset(size.width * fraction, y)
                )
            }
        }
        TimeLabel(durationMs)
    }
}

@Composable
private fun TimeLabel(timeMs: Long) {
    Text(
        text = formatPlaybackTime(timeMs),
        color = Color.White,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.widthIn(min = 40.dp)
    )
}

/** m:ss, or h:mm:ss from an hour up. */
fun formatPlaybackTime(timeMs: Long): String {
    val totalSeconds = (timeMs.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}

/** The half-moon ripple on the tapped side with the seconds sought so far. */
@Composable
fun BoxScope.ViewerSeekIndicator(state: SeekIndicatorState) {
    LaunchedEffect(state.token) {
        if (state.zone != null) {
            delay(AppConstants.VIEWER_SEEK_INDICATOR_MS)
            state.hide()
        }
    }
    val zone = state.zone
    listOf(TapZone.Start, TapZone.End).forEach { side ->
        AnimatedVisibility(
            visible = zone == side,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(250)),
            modifier = Modifier
                .align(if (side == TapZone.Start) Alignment.CenterStart else Alignment.CenterEnd)
                .fillMaxHeight()
                .fillMaxWidth(0.36f)
        ) {
            val shape = if (side == TapZone.Start) {
                RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50)
            } else {
                RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50)
            }
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(Color.White.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = if (side == TapZone.Start) Icons.Filled.FastRewind else Icons.Filled.FastForward,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = stringResource(R.string.viewer_seek_seconds, state.seconds),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

/** "2x ▶▶" pill shown at the top while the video is held. */
@Composable
fun BoxScope.ViewerSpeedHeldBadge(visible: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(200)),
        modifier = modifier.align(Alignment.TopCenter)
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = stringResource(R.string.viewer_speed_value, AppConstants.VIEWER_HOLD_SPEED.formatSpeed()),
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Icon(
                imageVector = Icons.Filled.FastForward,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** 0.5, 1, 1.5, 2 — no trailing ".0". */
fun Float.formatSpeed(): String =
    if (this % 1f == 0f) toInt().toString() else toString()
