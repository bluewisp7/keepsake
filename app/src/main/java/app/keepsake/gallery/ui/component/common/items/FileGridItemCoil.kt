package app.keepsake.gallery.ui.component.common.items

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.component.viewer.viewerThumbnail
import app.keepsake.gallery.utils.AppConstants
import java.io.File


/**
 * Project: Keepsake
 * File: FileGridItemCoil
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileGridItemCoil(
    file: FileEntity,
    context: Context,
    isSelected: Boolean,
    isSelectionModeActive: Boolean,
    onClick: () -> Unit,
    // null when the enclosing grid detects long presses itself (drag-to-select, see DragToSelect)
    onLongClick: (() -> Unit)?,
    onCheckedChange: (Boolean) -> Unit
) {
    // Updated to use fileId for thumbnail path
    val thumbnailFile = File(
        context.filesDir,
        "${AppConstants.THUMBNAIL_DIRECTORY}/${file.fileId}-thumbnail.webp"
    )
    val isVideo = file.mimeType.startsWith("video")
    val isAudio = file.mimeType.startsWith("audio")

    // Square, edge-to-edge cell: no padding, card, border or rounded corners around the thumbnail
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        // Display thumbnail. Audio has no generated bitmap thumbnail (see FileRepository's
        // scan), so it gets a filename-based placeholder in the same square slot instead.
        if (isAudio) {
            AudioFilenameThumbnail(
                fileName = file.name,
                size = 100.dp,
                modifier = Modifier.align(Alignment.Center)
            )
        } else if (thumbnailFile.exists()) {
            AsyncImage(
                model = thumbnailFile.absolutePath,
                contentDescription = stringResource(R.string.thumbnail_of, file.name),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .viewerThumbnail(file.fileId)
            )
        } else {
            // Placeholder if thumbnail does not exist
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Gray.copy(alpha = 0.3f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.no_thumbnail_available),
                    color = Color.Gray,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        // Type indicator — bottom-right, video or audio only (photos show nothing)
        if (isVideo) {
            VideoIndicatorBadge()
        } else if (isAudio) {
            AudioIndicatorBadge()
        }

        // Selection circle (selection mode only)
        if (isSelectionModeActive) {
            SelectionIndicator(isSelected = isSelected, onCheckedChange = onCheckedChange)
        }
    }
}
