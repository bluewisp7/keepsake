package app.keepsake.gallery.ui.component.slideshow

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import app.keepsake.gallery.ui.component.help.rememberMotionEnabled
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R

/**
 * Project: Keepsake
 *
 * Beginner's guide for the slideshow: a small card that says a long press pauses a photo and a
 * tap shows the controls. Shown in the first slideshows that show a photo (SlideshowViewModel
 * counts them); "Got it" dismisses it for good.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun SlideshowPhotoGuide(onGotIt: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.widthIn(max = 420.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TapAndHoldAnimation()
            Text(
                text = stringResource(R.string.slideshow_guide),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onGotIt) { Text(stringResource(R.string.got_it)) }
        }
    }
}

/**
 * Shows the two gestures on a loop: the finger taps twice, a circle spreading from each tap, then
 * presses and holds while a ring fills around the fingertip. Read in the draw phase only; stands
 * still when the user turned animations off.
 */
@Composable
private fun TapAndHoldAnimation() {
    val color = MaterialTheme.colorScheme.primary
    val finger = rememberVectorPainter(Icons.Outlined.TouchApp)
    val time: State<Float> = if (rememberMotionEnabled()) {
        rememberInfiniteTransition(label = "tapAndHold").animateFloat(
            initialValue = 0f,
            targetValue = LOOP_MS,
            animationSpec = infiniteRepeatable(tween(LOOP_MS.toInt(), easing = LinearEasing)),
            label = "tapAndHold"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }
    Canvas(modifier = Modifier.size(56.dp)) {
        val now = time.value
        // the fingertip stays in the middle of the circles
        val tip = Offset(size.width / 2, size.height * 0.4f)
        val maxRadius = size.height * 0.38f

        TAP_STARTS_MS.forEach { start ->
            val spread = (now - start) / RIPPLE_MS
            if (spread in 0f..1f) {
                drawCircle(color.copy(alpha = 0.6f * (1f - spread)), maxRadius * spread, tip, style = Stroke(2.dp.toPx()))
            }
        }
        val held = ((now - HOLD_START_MS) / (HOLD_END_MS - HOLD_START_MS)).coerceIn(0f, 1f)
        if (now in HOLD_START_MS..HOLD_END_MS + FADE_MS) {
            val alpha = 1f - ((now - HOLD_END_MS) / FADE_MS).coerceIn(0f, 1f)
            drawCircle(color.copy(alpha = 0.18f * alpha), maxRadius, tip)
            drawArc(
                color = color.copy(alpha = alpha),
                startAngle = -90f,
                sweepAngle = 360f * held,
                useCenter = false,
                topLeft = tip - Offset(maxRadius, maxRadius),
                size = Size(maxRadius * 2, maxRadius * 2),
                style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        val iconSize = 30.dp.toPx()
        scale(1f - 0.16f * pressAt(now), pivot = tip) {
            // TouchApp's fingertip sits at 48% / 31% of its box
            translate(tip.x - iconSize * 0.48f, tip.y - iconSize * 0.31f) {
                with(finger) { draw(Size(iconSize, iconSize), colorFilter = ColorFilter.tint(color)) }
            }
        }
    }
}

/** How far the finger is pressed down at [now], 0 to 1. */
private fun pressAt(now: Float): Float {
    val downs = TAP_STARTS_MS.map { it to it + TAP_MS } + (HOLD_START_MS to HOLD_END_MS)
    return downs.maxOf { (down, up) ->
        minOf((now - (down - PRESS_MS)) / PRESS_MS, ((up + PRESS_MS) - now) / PRESS_MS).coerceIn(0f, 1f)
    }
}

private const val LOOP_MS = 4600f
private val TAP_STARTS_MS = listOf(400f, 1200f)
private const val TAP_MS = 80f
private const val PRESS_MS = 120f
private const val RIPPLE_MS = 600f
private const val HOLD_START_MS = 2200f
private const val HOLD_END_MS = 3700f
private const val FADE_MS = 300f
