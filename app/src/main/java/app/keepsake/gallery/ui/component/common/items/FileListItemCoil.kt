package app.keepsake.gallery.ui.component.common.items

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.viewer.viewerThumbnail
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.utils.AppConstants
import java.io.File


/**
 * Project: Keepsake
 * File: FileListItemCoil.kt
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun FileListItemCoil(
    file: FileEntity,
    context: Context,
    isSelected: Boolean,
    isSelectionModeActive: Boolean,
    onClick: () -> Unit,
    // null when the enclosing list detects long presses itself (drag-to-select, see DragToSelect)
    onLongClick: (() -> Unit)?,
    onCheckedChange: (Boolean) -> Unit,
    tags: List<TagEntity>,
    onTagClick: (TagEntity) -> Unit,
    onTagLongClick: (TagEntity) -> Unit,
    onAddTag: () -> Unit
) {
    // Updated to use fileId for thumbnail path
    val thumbnailFile = File(
        context.filesDir,
        "${AppConstants.THUMBNAIL_DIRECTORY}/${file.fileId}-thumbnail.webp"
    )
    val isVideo = file.mimeType.startsWith("video")
    val isAudio = file.mimeType.startsWith("audio")

    // Update background color based on selection state
    val backgroundColor by rememberUpdatedState(
        if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .background(backgroundColor)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Left side: Image and checkbox
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // sized to the thumbnail, so the badges and the selection circle sit on the image
                // (VideoIndicatorBadge spans its Box's full width)
                Box(modifier = Modifier.size(150.dp)) {
                    // Display thumbnail. Audio has no generated bitmap thumbnail (see
                    // FileRepository's scan), so it gets a filename-based placeholder
                    // in the same square slot instead.
                    if (isAudio) {
                        AudioFilenameThumbnail(fileName = file.name, size = 150.dp)
                    } else if (thumbnailFile.exists()) {
                        AsyncImage(
                            model = thumbnailFile.absolutePath,
                            contentDescription = stringResource(R.string.thumbnail_of, file.name),
                contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(150.dp)
                                .viewerThumbnail(file.fileId)
                        )
                    } else {
                        // Placeholder if thumbnail does not exist
                        Box(
                            modifier = Modifier
                                .size(150.dp)
                                .background(
                                    Color.Gray.copy(alpha = 0.3f),
                                    shape = MaterialTheme.shapes.small
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.no_thumbnail_available),
                                color = Color.Gray,
                                style = MaterialTheme.typography.labelSmall,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    // Type indicator — bottom-right, video or audio only (photos show nothing)
                    if (isVideo) {
                        VideoIndicatorBadge()
                    } else if (isAudio) {
                        AudioIndicatorBadge()
                    }

                    // Show checkbox if in selection mode (overlay on image)
                    if (isSelectionModeActive) {
                        SelectionIndicator(isSelected = isSelected, onCheckedChange = onCheckedChange)
                    }
                }
            }

            // Right side: Tags
            Column(
                modifier = Modifier.weight(1f)
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    tags.forEach { tag ->
                        ClickableChip(
                            text = tag.tagName,
                            onClick = { onTagClick(tag) },
                            onLongClick = { onTagLongClick(tag) }
                        )
                    }

                    // Add tag chip
                    AddTagChip(
                        onClick = onAddTag
                    )
                }
            }
        }

        // Display file name
        FileNameText(
            name = file.relativePath,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Stand-in for a [FileListItemCoil] row whose page hasn't loaded: the same padding, thumbnail slot
 * and file-name line, so it is as tall as an untagged row at any font scale, and only the
 * thumbnail slot is tonal. A full-width tonal block instead turns the whole viewport into one
 * flat sheet that flips to loaded rows and back on every fast-scroll jump.
 */
@Composable
fun FileListItemPlaceholder() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(150.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                )
            }
            Spacer(modifier = Modifier.weight(1f))
        }
        // an empty one-line text keeps the file-name line's height
        Text(
            text = "",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}
