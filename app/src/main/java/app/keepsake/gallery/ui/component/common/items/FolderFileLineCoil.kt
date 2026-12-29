package app.keepsake.gallery.ui.component.common.items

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.ui.component.common.EncryptedBadge
import app.keepsake.gallery.ui.component.common.MediaKind
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import app.keepsake.gallery.utils.isEncrypted

/**
 * Project: Keepsake
 * File: FolderFileLineCoil
 *
 * One file in the list view of the Folders screen: a compact row with a rounded thumbnail (selection circle and video
 * badge on it) and the file name with its tags and an add-tag chip beside it. [startPadding] lines
 * the row up with its folder's depth.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun FolderFileLineCoil(
    file: FileEntity,
    isSelected: Boolean,
    isSelectionModeActive: Boolean,
    onClick: () -> Unit,
    // null when the enclosing screen detects long presses itself (drag-to-select, see DragToSelect)
    onLongClick: (() -> Unit)?,
    onCheckedChange: (Boolean) -> Unit,
    tags: List<TagEntity>,
    onAddTag: () -> Unit,
    kind: MediaKind,
    startPadding: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = startPadding, end = 12.dp, top = 4.dp, bottom = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(THUMBNAIL_SIZE)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (kind == MediaKind.Audio) {
                // audio has no picture; its name stands right next to it
                Icon(
                    imageVector = KeepsakeIcons.Audio,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center).size(24.dp)
                )
            } else {
                ThumbnailImage(
                    file = file,
                    contentDescription = stringResource(R.string.thumbnail_of, file.name),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        imageVector = if (kind == MediaKind.Video) KeepsakeIcons.Video else KeepsakeIcons.Photo,
                        contentDescription = stringResource(R.string.no_thumbnail_available),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center).size(24.dp)
                    )
                }
            }

            // Video indicator — bottom-right, only for videos
            if (kind == MediaKind.Video) {
                VideoIndicatorBadge()
            }
            if (file.isEncrypted) EncryptedBadge()
            if (isSelectionModeActive) {
                SelectionIndicator(isSelected = isSelected, onCheckedChange = onCheckedChange)
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FileNameText(
                name = file.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // tags are shown, not tapped here: plain labels rather than chips that look tappable
                tags.forEach { tag -> TagLabel(tag.tagName) }
                AddTagChip(onClick = onAddTag, showLabel = tags.isEmpty())
            }
        }
    }
}

@Composable
private fun TagLabel(name: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        // neutral, so a label stays visible on a selected (secondaryContainer) row too
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private val THUMBNAIL_SIZE = 64.dp
