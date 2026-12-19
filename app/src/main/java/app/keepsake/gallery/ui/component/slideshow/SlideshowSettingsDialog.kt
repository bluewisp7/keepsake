package app.keepsake.gallery.ui.component.slideshow

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.utils.AppConstants
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ButtonGroupDefaults

/**
 * Project: Keepsake
 * File: SlideshowSettingsDialog
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * Dialog for configuring slideshow settings
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlideshowSettingsDialog(
    onDismiss: () -> Unit,
    onConfirm: (Boolean, Boolean, Float, Boolean, Boolean, Boolean, Boolean, Boolean, Boolean) -> Unit,
    initialShowPhotos: Boolean = true,
    initialShowVideos: Boolean = true,
    initialAutoSkipTimer: Float = AppConstants.DEFAULT_AUTO_SKIP_TIMER_SECONDS,
    initialAutoSkipEnabled: Boolean = false,
    initialAllowVideoSound: Boolean = false,
    initialRotateLandscapeMedia: Boolean = true,
    initialRandomVideoStart: Boolean = false,
    initialRotateClockwise: Boolean = true,
    initialShuffle: Boolean = true
) {
    var showPhotos by remember { mutableStateOf(initialShowPhotos) }
    var showVideos by remember { mutableStateOf(initialShowVideos) }
    var autoSkipEnabled by remember { mutableStateOf(initialAutoSkipEnabled) }
    var allowVideoSound by remember { mutableStateOf(initialAllowVideoSound) }
    var rotateLandscapeMedia by remember { mutableStateOf(initialRotateLandscapeMedia) }
    var randomVideoStart by remember { mutableStateOf(initialRandomVideoStart) }
    var rotateClockwise by remember { mutableStateOf(initialRotateClockwise) }
    var shuffle by remember { mutableStateOf(initialShuffle) }

    // Define the preset timer values in seconds
    val timerPresets = AppConstants.SLIDESHOW_AUTO_SKIP_TIMER_PRESETS

    // Find closest preset to initial value
    val initialPresetIndex = timerPresets.indexOfFirst { it >= initialAutoSkipTimer }.let {
        if (it == -1) timerPresets.size - 1 else it
    }

    // Use the slider position as an index into the presets array
    var sliderPosition by remember { mutableFloatStateOf(initialPresetIndex.toFloat()) }

    // Calculate actual timer value from slider position
    val selectedTimerValue = timerPresets[sliderPosition.roundToInt().coerceIn(0, timerPresets.size - 1)]

    // Format display string based on timer value
    val timerDisplayText = when {
        selectedTimerValue < 60 -> "${selectedTimerValue.toInt()} seconds"
        else -> "${(selectedTimerValue / 60).toInt()} minute${if (selectedTimerValue > 60) "s" else ""}"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.slideshow_settings)) },
        text = {
            Column {
                // Media Type Selection
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = showPhotos,
                        onCheckedChange = { showPhotos = it }
                    )
                    Spacer(modifier = Modifier.width(AppConstants.SLIDESHOW_SETTINGS_SWITCH_LABEL_GAP))
                    Text(stringResource(R.string.photos))
                    Spacer(modifier = Modifier.width(16.dp))
                    Switch(
                        checked = showVideos,
                        onCheckedChange = { showVideos = it }
                    )
                    Spacer(modifier = Modifier.width(AppConstants.SLIDESHOW_SETTINGS_SWITCH_LABEL_GAP))
                    Text(stringResource(R.string.videos))
                }

                // Order of the slides: as they came in, or shuffled
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 8.dp)
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                ) {
                    ToggleButton(
                        checked = !shuffle,
                        onCheckedChange = { shuffle = false },
                        shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                        modifier = Modifier
                            .weight(1f)
                            .semantics { role = Role.RadioButton }
                    ) {
                        Text(stringResource(R.string.slideshow_order_in_order))
                    }
                    ToggleButton(
                        checked = shuffle,
                        onCheckedChange = { shuffle = true },
                        shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                        modifier = Modifier
                            .weight(1f)
                            .semantics { role = Role.RadioButton }
                    ) {
                        Text(stringResource(R.string.slideshow_order_shuffle))
                    }
                }

                // Auto Skip Settings
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.auto_skip))
                    Spacer(modifier = Modifier.width(16.dp))
                    Switch(
                        checked = autoSkipEnabled,
                        onCheckedChange = { autoSkipEnabled = it }
                    )
                }

                // Explanation text for autoskip behavior
                Text(
                    text = if (autoSkipEnabled) {
                        stringResource(R.string.slideshow_autoskip_videos_timer)
                    } else {
                        stringResource(R.string.slideshow_autoskip_videos_natural)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                )

                // Auto Skip Timer Slider - discrete with specified presets
                Text(
                    text = if (autoSkipEnabled) {
                        stringResource(R.string.video_max_duration, timerDisplayText)
                    } else {
                        stringResource(R.string.video_max_duration_disabled, timerDisplayText)
                    },
                    style = if (!autoSkipEnabled) MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    ) else MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )

                Slider(
                    value = sliderPosition,
                    onValueChange = { sliderPosition = it },
                    valueRange = 0f..(timerPresets.size - 1).toFloat(),
                    steps = timerPresets.size - 2,
                    enabled = autoSkipEnabled,
                    modifier = Modifier.fillMaxWidth()
                )

                // Show preset marks for reference
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                ) {
                    timerPresets.forEach { preset ->
                        val text = when {
                            preset < 60 -> "${preset.toInt()}s"
                            else -> "${(preset / 60).toInt()}m"
                        }
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (!autoSkipEnabled) {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                // Random video start position. With autoskip it picks a start point that still
                // leaves the full timer duration before the video ends; without autoskip it
                // picks any point that leaves a short tail.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.random_video_start))
                    Spacer(modifier = Modifier.width(16.dp))
                    Switch(
                        checked = randomVideoStart,
                        onCheckedChange = { randomVideoStart = it }
                    )
                }

                // Video Sound Settings
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.allow_sound))
                    Spacer(modifier = Modifier.width(16.dp))
                    Switch(
                        checked = allowVideoSound,
                        onCheckedChange = { allowVideoSound = it }
                    )
                }

                // Rotate landscape media (images and videos) to fill portrait screen
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.rotate_landscape_media))
                    Spacer(modifier = Modifier.width(16.dp))
                    Switch(
                        checked = rotateLandscapeMedia,
                        onCheckedChange = { rotateLandscapeMedia = it }
                    )
                }

                // Which way landscape media is turned (only meaningful when rotation is on)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                ) {
                    ToggleButton(
                        checked = !rotateClockwise,
                        onCheckedChange = { rotateClockwise = false },
                        enabled = rotateLandscapeMedia,
                        shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                        modifier = Modifier
                            .weight(1f)
                            .semantics { role = Role.RadioButton }
                    ) {
                        Text(stringResource(R.string.rotate_left))
                    }
                    ToggleButton(
                        checked = rotateClockwise,
                        onCheckedChange = { rotateClockwise = true },
                        enabled = rotateLandscapeMedia,
                        shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                        modifier = Modifier
                            .weight(1f)
                            .semantics { role = Role.RadioButton }
                    ) {
                        Text(stringResource(R.string.rotate_right))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        showPhotos,
                        showVideos,
                        selectedTimerValue,
                        autoSkipEnabled,
                        allowVideoSound,
                        rotateLandscapeMedia,
                        randomVideoStart,
                        rotateClockwise,
                        shuffle
                    )
                }
            ) {
                Text(stringResource(R.string.confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
