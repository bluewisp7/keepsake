package app.keepsake.gallery.ui.component.common.items

import android.text.format.Formatter
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import app.keepsake.gallery.ui.component.common.EncryptedBadge
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.DateUtils
import app.keepsake.gallery.utils.isEncrypted
import java.util.Date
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.TagEntity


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
    isSelected: Boolean,
    isSelectionModeActive: Boolean,
    onClick: () -> Unit,
    // null when the enclosing list detects long presses itself (drag-to-select, see DragToSelect)
    onLongClick: (() -> Unit)?,
    onCheckedChange: (Boolean) -> Unit,
    // null until they are read
    tags: List<TagEntity>?,
    onTagClick: (TagEntity) -> Unit,
    onTagLongClick: (TagEntity) -> Unit,
    onAddTag: () -> Unit
) {
    val isVideo = file.mimeType.startsWith("video")
    val isAudio = file.mimeType.startsWith("audio")

    // Update background color based on selection state
    val backgroundColor by rememberUpdatedState(
        if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(ROW_OUTER_PADDING)
            .clip(ROW_SHAPE)
            .background(backgroundColor)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(ROW_INNER_PADDING),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // the badges and the selection circle sit on the picture (VideoIndicatorBadge spans its Box)
        Box(modifier = Modifier.size(THUMBNAIL_SIZE).clip(THUMBNAIL_SHAPE)) {
            // Audio has no generated bitmap thumbnail (see FileRepository's scan), so it gets a
            // filename-based placeholder in the same square slot instead.
            if (isAudio) {
                AudioFilenameThumbnail(fileName = file.name, size = THUMBNAIL_SIZE)
            } else {
                ThumbnailImage(
                    file = file,
                    contentDescription = stringResource(R.string.thumbnail_of, file.name),
                    modifier = Modifier.size(THUMBNAIL_SIZE)
                ) {
                    Box(
                        modifier = Modifier
                            .size(THUMBNAIL_SIZE)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.no_thumbnail_available),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Type indicator — bottom-right, video or audio only (photos show nothing)
            if (isVideo) {
                VideoIndicatorBadge()
            } else if (isAudio) {
                AudioIndicatorBadge()
            }

if (file.isEncrypted) EncryptedBadge()

if (isSelectionModeActive) {
                SelectionIndicator(isSelected = isSelected, onCheckedChange = onCheckedChange)
            }
        }

        Column(
            modifier = Modifier.weight(1f).padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // long names are common: two lines, then cut in the middle so the extension stays
            FileNameText(
                name = file.name,
                style = MaterialTheme.typography.titleSmall,
                color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            FileDetailsLine(
                file = file,
                // the grey would vanish into a selected row
                color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tags.orEmpty().forEach { tag ->
                    ClickableChip(
                        text = tag.tagName,
                        onClick = { onTagClick(tag) },
                        onLongClick = { onTagLongClick(tag) }
                    )
                }
                AddTagChip(onClick = onAddTag, showLabel = tags != null && tags.isEmpty())
            }
        }
    }
}

/** Folder, date and size on one quiet line; a long folder gives way, the date and size stay whole. */
@Composable
private fun FileDetailsLine(file: FileEntity, color: Color) {
    val context = LocalContext.current
    val folder = file.relativePath.substringBeforeLast('/', "").substringAfterLast('/')
    val dateAndSize = remember(file.modifiedTime, file.size) {
        DateUtils.formatShortDate(Date(file.modifiedTime)) + " · " + Formatter.formatShortFileSize(context, file.size)
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        if (folder.isNotEmpty()) {
            Text(
                text = folder,
                style = MaterialTheme.typography.bodySmall,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        Text(
            text = if (folder.isEmpty()) dateAndSize else " · $dateAndSize",
            style = MaterialTheme.typography.bodySmall,
            color = color,
            maxLines = 1
        )
    }
}

/**
 * Stand-in for a [FileListItemCoil] row whose page hasn't loaded: the same paddings and thumbnail
 * slot, so it is as tall as a row with few tags, and only the thumbnail slot is tonal. A full-width
 * tonal block instead turns the whole viewport into one flat sheet that flips to loaded rows and
 * back on every fast-scroll jump.
 */
@Composable
fun FileListItemPlaceholder() {
    Box(modifier = Modifier.fillMaxWidth().padding(ROW_OUTER_PADDING).padding(ROW_INNER_PADDING)) {
        Box(
            modifier = Modifier
                .size(THUMBNAIL_SIZE)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, THUMBNAIL_SHAPE)
        )
    }
}

private val THUMBNAIL_SIZE = AppConstants.FILE_ROW_THUMBNAIL_SIZE
private val THUMBNAIL_SHAPE = RoundedCornerShape(14.dp)
private val ROW_SHAPE = RoundedCornerShape(20.dp)
private val ROW_OUTER_PADDING = PaddingValues(horizontal = 12.dp, vertical = 3.dp)
private val ROW_INNER_PADDING = 8.dp
