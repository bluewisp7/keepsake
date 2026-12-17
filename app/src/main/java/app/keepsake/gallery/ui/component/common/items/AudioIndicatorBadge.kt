package app.keepsake.gallery.ui.component.common.items

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R

/**
 * Project: Keepsake
 * File: AudioIndicatorBadge
 *
 * Small music-note badge shown in the bottom-right corner of an audio file's
 * (generated, filename-based) thumbnail — the audio counterpart to
 * VideoIndicatorBadge, so audio files are distinguishable at a glance across
 * every grid/list item that renders a thumbnail.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun BoxScope.AudioIndicatorBadge() {
    Box(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(4.dp)
            .size(20.dp)
            .background(Color.Black.copy(alpha = 0.6f), shape = CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.MusicNote,
            contentDescription = stringResource(R.string.audio_indicator),
            tint = Color.White,
            modifier = Modifier.size(14.dp)
        )
    }
}
