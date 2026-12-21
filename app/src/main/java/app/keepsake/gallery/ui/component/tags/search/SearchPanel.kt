package app.keepsake.gallery.ui.component.tags.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.repository.SavedSearch
import app.keepsake.gallery.ui.component.common.dropdown_menus.CompactDropdownMenuItem
import app.keepsake.gallery.ui.component.common.items.ClickableChip
import app.keepsake.gallery.utils.AppConstants
import kotlin.math.roundToInt

/**
 * Project: Keepsake
 * File: SearchPanel
 *
 * The bar under the search field, split in two halves: the available tags and the saved searches.
 * Pressing a half opens the one panel below with that half's content; the bar goes slim and the
 * pressed half grows, while the other half stays in reach to switch sides. Pressing the open half
 * closes the panel. Tags: tap adds the tag to the search bar, long press adds it as an exclusion
 * ("-tagName"); category tags show a folder glyph. Saved searches: tap runs one and closes the
 * panel, long press offers rename and delete.
 *
 * Resizing: the panel height lives in a MutableFloatState that is read only in the layout
 * phase (Modifier.layout) and the drag handler, never in composition, so a drag re-measures
 * the panel without recomposing any chip. The delta comes from positionChange(), which is
 * unaffected by the handle moving with the panel under the finger.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
private const val DEFAULT_PANEL_HEIGHT_DP = 160
private const val MIN_PANEL_HEIGHT_DP = 100
private const val MAX_PANEL_HEIGHT_DP = 400
private val BAR_HEIGHT = 48.dp
private val SLIM_BAR_HEIGHT = 36.dp
private const val OPEN_HALF_WEIGHT = 1.5f

private enum class PanelSide { TAGS, SAVED_SEARCHES }

private val PanelHeightSaver = Saver<MutableFloatState, Float>(
    save = { it.floatValue },
    restore = { mutableFloatStateOf(it) }
)

@Composable
fun SearchPanel(
    allTags: List<TagEntity>,
    sortOrder: TagPanelSortOrder,
    fileCounts: Map<Long, Int>,
    onSortOrderChange: (TagPanelSortOrder) -> Unit,
    onTagClick: (TagEntity) -> Unit,
    onTagLongClick: (TagEntity) -> Unit,
    savedSearches: List<SavedSearch>,
    onOpenSavedSearch: (SavedSearch) -> Unit,
    onRenameSavedSearch: (SavedSearch) -> Unit,
    onDeleteSavedSearch: (SavedSearch) -> Unit,
) {
    var openSide by rememberSaveable { mutableStateOf<PanelSide?>(null) }
    // what the panel draws while it closes, when no side is open any more
    var lastSide by rememberSaveable { mutableStateOf(PanelSide.TAGS) }
    // height in px (survives config change); must not be read during composition — see class doc
    val density = LocalDensity.current
    val panelHeightPx = rememberSaveable(saver = PanelHeightSaver) {
        mutableFloatStateOf(with(density) { DEFAULT_PANEL_HEIGHT_DP.dp.toPx() })
    }
    fun toggle(side: PanelSide) {
        openSide = if (openSide == side) null else side
        lastSide = side
    }

    val barHeight by animateDpAsState(
        targetValue = if (openSide == null) BAR_HEIGHT else SLIM_BAR_HEIGHT,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "barHeight"
    )

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(barHeight),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BarHalf(
                text = stringResource(
                    // the short form fits the half while it is the narrow one
                    if (openSide == null) R.string.show_available_tags else R.string.available_tags
                ),
                side = PanelSide.TAGS,
                openSide = openSide,
                onClick = { toggle(PanelSide.TAGS) }
            )
            BarHalf(
                text = stringResource(R.string.saved_searches),
                side = PanelSide.SAVED_SEARCHES,
                openSide = openSide,
                onClick = { toggle(PanelSide.SAVED_SEARCHES) }
            )
        }

        AnimatedVisibility(
            visible = openSide != null,
            enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow), expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow), shrinkTowards = Alignment.Top) + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .layout { measurable, constraints ->
                        val clampedHeightPx = panelHeightPx.floatValue
                            .coerceIn(MIN_PANEL_HEIGHT_DP.dp.toPx(), MAX_PANEL_HEIGHT_DP.dp.toPx())
                        val height = constraints.constrainHeight(clampedHeightPx.roundToInt())
                        val placeable = measurable.measure(
                            constraints.copy(minHeight = height, maxHeight = height)
                        )
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }
                    .background(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(16.dp)
                    )
            ) {
                AnimatedContent(
                    targetState = lastSide,
                    // the new side comes in from where its half of the bar is
                    transitionSpec = {
                        val direction = if (targetState == PanelSide.TAGS) -1 else 1
                        (slideInHorizontally { direction * it / 3 } + fadeIn()) togetherWith
                            (slideOutHorizontally { -direction * it / 3 } + fadeOut())
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    label = "panelSide"
                ) { side ->
                    when (side) {
                        PanelSide.TAGS -> TagsPanelContent(
                            allTags, sortOrder, fileCounts, onSortOrderChange, onTagClick, onTagLongClick
                        )
                        PanelSide.SAVED_SEARCHES -> SavedSearchesPanelContent(
                            savedSearches = savedSearches,
                            // closed again, so the results get the room
                            onOpen = { openSide = null; onOpenSavedSearch(it) },
                            onRename = onRenameSavedSearch,
                            onDelete = onDeleteSavedSearch
                        )
                    }
                }
                ResizeHandle(panelHeightPx)
            }
        }
    }
}

/** One half of the bar; the open one is tinted and wider, the arrow points up while it is open. */
@Composable
private fun RowScope.BarHalf(text: String, side: PanelSide, openSide: PanelSide?, onClick: () -> Unit) {
    val isOpen = openSide == side
    val weight by animateFloatAsState(
        targetValue = if (isOpen) OPEN_HALF_WEIGHT else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "halfWeight"
    )
    // both halves are tinted while closed; once one is open, the other steps back
    val isTinted = isOpen || openSide == null
    val containerColor by animateColorAsState(
        if (isTinted) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        label = "halfColor"
    )
    val contentColor by animateColorAsState(
        if (isTinted) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        label = "halfContentColor"
    )
    val arrowRotation by animateFloatAsState(if (isOpen) 180f else 0f, label = "halfArrow")
    val state = stringResource(if (isOpen) R.string.state_expanded else R.string.state_collapsed)
    // the outer corners are round and the inner ones tight, so the halves read as one button
    val shape = if (side == PanelSide.TAGS) {
        RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 6.dp, bottomEnd = 6.dp)
    } else {
        RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 18.dp, bottomEnd = 18.dp)
    }
    Surface(
        onClick = onClick,
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.weight(weight).fillMaxHeight().semantics { stateDescription = state }
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(20.dp).rotate(arrowRotation)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagsPanelContent(
    allTags: List<TagEntity>,
    sortOrder: TagPanelSortOrder,
    fileCounts: Map<Long, Int>,
    onSortOrderChange: (TagPanelSortOrder) -> Unit,
    onTagClick: (TagEntity) -> Unit,
    onTagLongClick: (TagEntity) -> Unit,
) {
    if (allTags.isEmpty()) {
        PanelHint(stringResource(R.string.search_panel_no_tags))
        return
    }
    Row(modifier = Modifier.fillMaxSize()) {
        FlowRow(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(start = 10.dp, top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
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
        var sortMenuExpanded by remember { mutableStateOf(false) }
        Box {
            IconButton(onClick = { sortMenuExpanded = true }) {
                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = stringResource(R.string.sort_tags))
            }
            DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedSearchesPanelContent(
    savedSearches: List<SavedSearch>,
    onOpen: (SavedSearch) -> Unit,
    onRename: (SavedSearch) -> Unit,
    onDelete: (SavedSearch) -> Unit,
) {
    if (savedSearches.isEmpty()) {
        PanelHint(stringResource(R.string.search_panel_no_saved_searches))
        return
    }
    FlowRow(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 10.dp, end = 10.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(AppConstants.SAVED_SEARCH_CHIP_SPACING),
        verticalArrangement = Arrangement.spacedBy(AppConstants.SAVED_SEARCH_CHIP_SPACING)
    ) {
        savedSearches.forEach { search ->
            key(search.id) {
                SavedSearchChip(
                    search = search,
                    onClick = { onOpen(search) },
                    onRename = { onRename(search) },
                    onDelete = { onDelete(search) }
                )
            }
        }
    }
}

@Composable
private fun PanelHint(text: String) {
    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/** The bar at the panel's lower edge: drag it to make the panel taller or shorter. */
@Composable
private fun ResizeHandle(panelHeightPx: MutableFloatState) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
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
                .width(40.dp)
                .height(4.dp)
                .background(color = MaterialTheme.colorScheme.onSurfaceVariant, shape = MaterialTheme.shapes.extraSmall)
        )
    }
}
