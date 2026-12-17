package app.keepsake.gallery.ui.component.tags.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.IconButton
import androidx.compose.ui.res.stringResource
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.common.dropdown_menus.CompactDropdownMenuItem
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.ui.component.common.items.ClickableChip
import kotlin.math.roundToInt

/**
 * Project: Keepsake
 * File: TagChipRow
 *
 * Collapsible, vertically resizable panel listing all tags as clickable chips —
 * tapping one adds it to the search bar, long-pressing adds it as an exclusion
 * ("-tagName"). Category tags (TagEntity.isCategory) show a folder glyph.
 * Extracted from TagsSearchScreen (IMPROVEMENTS.md #6 — oversized screen files).
 *
 * Resizing: the panel height lives in a MutableFloatState that is read only in the layout
 * phase (Modifier.layout) and the drag handler, never in composition, so a drag re-measures
 * the panel without recomposing the header or any chip. The delta comes from
 * positionChange(), which is unaffected by the handle moving with the panel under the finger.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
private const val DEFAULT_PANEL_HEIGHT_DP = 120
private const val MIN_PANEL_HEIGHT_DP = 80
private const val MAX_PANEL_HEIGHT_DP = 400

private val PanelHeightSaver = Saver<MutableFloatState, Float>(
    save = { it.floatValue },
    restore = { mutableFloatStateOf(it) }
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagChipRow(
    allTags: List<TagEntity>,
    sortOrder: TagPanelSortOrder,
    fileCounts: Map<Long, Int>,
    onSortOrderChange: (TagPanelSortOrder) -> Unit,
    onTagClick: (TagEntity) -> Unit,
    onTagLongClick: (TagEntity) -> Unit = {},
) {
    var showTagChips by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    // height in px (survives config change); must not be read during composition — see class doc
    val density = LocalDensity.current
    val panelHeightPx = rememberSaveable(saver = PanelHeightSaver) {
        mutableFloatStateOf(with(density) { DEFAULT_PANEL_HEIGHT_DP.dp.toPx() })
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.small
            )
            .clickable { showTagChips = !showTagChips }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(if (showTagChips) R.string.available_tags else R.string.show_available_tags),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.weight(1f)
        )

        if (showTagChips) {
            Box {
                IconButton(onClick = { sortMenuExpanded = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Sort,
                        contentDescription = stringResource(R.string.sort_tags),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false }
                ) {
                    TagPanelSortOrder.entries.forEach { order ->
                        CompactDropdownMenuItem(
                            text = { Text(stringResource(order.labelRes)) },
                            trailingIcon = {
                                if (order == sortOrder) Icon(Icons.Default.Check, contentDescription = null)
                            },
                            onClick = {
                                onSortOrderChange(order)
                                sortMenuExpanded = false
                            }
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    color = MaterialTheme.colorScheme.secondary,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (showTagChips) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = stringResource(if (showTagChips) R.string.hide_tags else R.string.show_tags),
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSecondary
            )
        }
    }

    if (showTagChips && allTags.isNotEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val clampedHeightPx = panelHeightPx.floatValue.coerceIn(MIN_PANEL_HEIGHT_DP.dp.toPx(), MAX_PANEL_HEIGHT_DP.dp.toPx())
                    val height = constraints.constrainHeight(clampedHeightPx.roundToInt())
                    val placeable = measurable.measure(
                        constraints.copy(minHeight = height, maxHeight = height)
                    )
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
                .background(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp)
                )
        ) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(8.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                allTags.forEach { tag ->
                    key(tag.tagId) {
                        ClickableChip(
                            text = if (sortOrder.showsFileCount) "${tag.tagName} (${fileCounts[tag.tagId] ?: 0})" else tag.tagName,
                            onClick = { onTagClick(tag) },
                            onLongClick = { onTagLongClick(tag) },
                            icon = if (tag.isCategory) Icons.Filled.Folder else null
                        )
                    }
                }
            }

            // Draggable resize handle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .pointerInput(Unit) {
                        val minHeightPx = MIN_PANEL_HEIGHT_DP.dp.toPx()
                        val maxHeightPx = MAX_PANEL_HEIGHT_DP.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()

                            drag(down.id) { change ->
                                // positionChange is frame-independent; the handle itself moves with the panel
                                val dragDelta = change.positionChange().y
                                change.consume()
                                panelHeightPx.floatValue =
                                    (panelHeightPx.floatValue + dragDelta).coerceIn(minHeightPx, maxHeightPx)
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(56.dp)
                        .height(6.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            shape = MaterialTheme.shapes.extraSmall
                        )
                )
            }
            // thin line closing the panel, so the handle reads as the edge you pull
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}
