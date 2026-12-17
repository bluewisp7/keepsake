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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.viewer.viewerThumbnail
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.utils.AppConstants
import java.io.File

/**
 * Project: Keepsake
 * File: Compact
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun DirectoryTreeItemCoil(
    fileName: String,
    fileId: String,
    context: Context,
    isSelected: Boolean,
    isSelectionModeActive: Boolean,
    onClick: () -> Unit,
    // null when the enclosing screen detects long presses itself (drag-to-select, see DragToSelect)
    onLongClick: (() -> Unit)?,
    onCheckedChange: (Boolean) -> Unit,
    tags: List<TagEntity>,
    onAddTag: () -> Unit,
    isVideo: Boolean = false,
    modifier: Modifier = Modifier
) {
    val thumbnailFile = File(
        context.filesDir,
        "${AppConstants.THUMBNAIL_DIRECTORY}/$fileId-thumbnail.webp"
    )

    val backgroundColor = if (isSelected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(backgroundColor)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(8.dp)
    ) {
        // Checkbox in the top-right corner (only if selection mode is active)
        if (isSelectionModeActive) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = onCheckedChange
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (isSelectionModeActive) 0.dp else 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Thumbnail
            Box {
                if (thumbnailFile.exists()) {
                    AsyncImage(
                        model = thumbnailFile.absolutePath,
                        contentDescription = stringResource(R.string.thumbnail_of, fileName),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(100.dp)
                            .clip(MaterialTheme.shapes.small)
                            .viewerThumbnail(fileId)
                    )
                } else {
                    Text(
                        text = stringResource(R.string.no_thumbnail_available),
                        color = Color.Gray,
                        modifier = Modifier.size(100.dp),
                        textAlign = TextAlign.Center
                    )
                }

                // Video indicator — bottom-right, only for videos
                if (isVideo) {
                    VideoIndicatorBadge()
                }
            }

            // File name
            FileNameText(
                name = fileName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            )

            // Tags
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tags.forEach { tag ->
                    AssistChip(
                        onClick = { /* No action, tags are non-interactive here */ },
                        label = { Text(text = tag.tagName) }
                    )
                }

                // Add tag chip
                AddTagChip(
                    onClick = onAddTag
                )
            }
        }
    }
}
