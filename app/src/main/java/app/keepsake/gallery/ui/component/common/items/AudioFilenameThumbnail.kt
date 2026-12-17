package app.keepsake.gallery.ui.component.common.items

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Project: Keepsake
 * File: AudioFilenameThumbnail
 *
 * Audio files have no generated bitmap thumbnail (see FileRepository's scan — only
 * images/videos get one). Rather than a plain "No Thumbnail Available" placeholder,
 * this fills the same square slot with the file's own name, wrapped across as many
 * lines as it takes to fill the square — a lightweight, distinctive stand-in that
 * drops into the exact spot a real thumbnail would occupy.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun AudioFilenameThumbnail(fileName: String, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center
    ) {
        FileNameText(
            name = fileName,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            // tight line height so up to six lines of the name fit in the thumbnail
            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 12.sp),
            textAlign = TextAlign.Center,
            maxLines = 6,
            modifier = Modifier.padding(6.dp)
        )
    }
}
