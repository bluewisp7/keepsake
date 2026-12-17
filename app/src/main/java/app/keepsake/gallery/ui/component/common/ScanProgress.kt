package app.keepsake.gallery.ui.component.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.repository.ScanStep
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate

/**
 * Project: Keepsake
 *
 * Inline progress of a library scan (first run and the rebuild screen): a bar, determinate once
 * the file count is known, a line saying what the scan is doing ([step]) and the count.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun ScanProgress(
    progress: Int,
    total: Int,
    percentage: Int,
    step: ScanStep?,
    modifier: Modifier = Modifier
) {
    val shownStep = rememberSteadyScanStep(step)
    // cap at 1 so a count that runs past the estimate never overflows the bar
    val fraction = if (total > 0) minOf(1f, progress.toFloat() / total) else 0f
    Column(
        modifier = modifier.padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (total > 0) {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        AnimatedContent(
            targetState = shownStep,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "scanStep"
        ) { shown ->
            Text(
                text = shown?.let { scanStepText(it) }.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = if (total > 0) {
                stringResource(R.string.first_run_scan_progress, progress, total, percentage)
            } else {
                stringResource(R.string.first_run_scan_starting)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** One plain sentence saying what a scan [step] does, for the scan screens and the Menu's sync row. */
@Composable
fun scanStepText(step: ScanStep): String = stringResource(
    when (step) {
        ScanStep.PREPARING -> R.string.scan_step_preparing
        ScanStep.COUNTING -> R.string.scan_step_counting
        ScanStep.READING -> R.string.scan_step_reading
        ScanStep.PHOTO_THUMBNAILS -> R.string.scan_step_photo_thumbnails
        ScanStep.VIDEO_THUMBNAILS -> R.string.scan_step_video_thumbnails
        ScanStep.SAVING -> R.string.scan_step_saving
        ScanStep.LOOKING_FOR_CHANGES -> R.string.scan_step_looking_for_changes
        ScanStep.COMPARING -> R.string.scan_step_comparing
        ScanStep.SAVING_CHANGES -> R.string.scan_step_saving_changes
    }
)

/**
 * [step] slowed down for reading: the scan switches steps per file, many times a second, so each
 * shown step stays at least [MIN_STEP_SHOWN_MS] and is then replaced by whatever step is current.
 */
@Composable
fun rememberSteadyScanStep(step: ScanStep?): ScanStep? {
    val latest by rememberUpdatedState(step)
    var shown by remember { mutableStateOf(step) }
    LaunchedEffect(Unit) {
        snapshotFlow { latest }.conflate().collect {
            shown = it
            delay(MIN_STEP_SHOWN_MS)
        }
    }
    return shown
}

private const val MIN_STEP_SHOWN_MS = 1800L
