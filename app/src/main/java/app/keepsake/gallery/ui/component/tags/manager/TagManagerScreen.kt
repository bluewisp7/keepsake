package app.keepsake.gallery.ui.component.tags.manager

import androidx.compose.material.icons.outlined.Sell
import app.keepsake.gallery.ui.component.common.BottomNavSnackbarHost
import app.keepsake.gallery.ui.component.common.EmptyState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import app.keepsake.gallery.ui.base.applyRangeSelection
import app.keepsake.gallery.ui.component.common.rememberListDragToSelectModifier
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Checkbox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.ui.component.common.AppBarWithOptionalBackButton
import app.keepsake.gallery.ui.component.common.dropdown_menus.CompactDropdownMenuItem
import app.keepsake.gallery.ui.component.common.items.ClickableChip
import app.keepsake.gallery.ui.component.common.rememberErrorSnackbarState
import app.keepsake.gallery.ui.navigation.Screen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagManagerScreen(
    navController: NavHostController,
    viewModel: TagManagerViewModel = hiltViewModel()
) {
    val filteredTags by viewModel.filteredTags.collectAsState()
    val allTags by viewModel.allTags.collectAsState()
    val fileCountPerTag by viewModel.fileCountPerTag.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val activeFilter by viewModel.activeFilter.collectAsState()
    val sortOrder by viewModel.sortOrder.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val quickCategories by viewModel.quickCategories.collectAsState()
    val categoryMemberships by viewModel.categoryMemberships.collectAsState()
    val memberCountPerCategory by viewModel.memberCountPerCategory.collectAsState()
    var sortMenuExpanded by remember { mutableStateOf(false) }

    // Dialog states
    var tagToDelete by remember { mutableStateOf<TagEntity?>(null) }
    var tagToRename by remember { mutableStateOf<TagEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var mergeSources by remember { mutableStateOf<List<TagEntity>>(emptyList()) }
    var tagsToDeleteInBulk by remember { mutableStateOf<List<TagEntity>>(emptyList()) }
    var selectedTagIds by remember { mutableStateOf(setOf<Long>()) }
    // drag-to-select over the list: the selection when the gesture began, and whether it selects or clears
    var selectionBeforeDrag by remember { mutableStateOf<List<Long>?>(null) }
    var isDragSelecting by remember { mutableStateOf(true) }
    var mergeTarget by remember { mutableStateOf<TagEntity?>(null) }
    var tagsToGroup by remember { mutableStateOf<List<TagEntity>>(emptyList()) }
    var categoryToManage by remember { mutableStateOf<TagEntity?>(null) }

    // selection is by id over every tag, so it survives changing the manager's filter/search
    val selectedTags = allTags.filter { it.tagId in selectedTagIds }
    val selectionActive = selectedTagIds.isNotEmpty()
    BackHandler(enabled = selectionActive) { selectedTagIds = emptySet() }

    val groupError by viewModel.groupError.collectAsState()
    val snackbarHostState = rememberErrorSnackbarState(groupError) { viewModel.clearGroupError() }

    Scaffold(
        snackbarHost = { BottomNavSnackbarHost(snackbarHostState) },
        topBar = {
            AppBarWithOptionalBackButton(
                title = if (selectionActive) stringResource(R.string.bulk_selected_count, selectedTagIds.size)
                        else stringResource(R.string.tag_manager),
                onBackClick = if (selectionActive) { { selectedTagIds = emptySet() } }
                              else { { navController.popBackStack() } },
                actions = {
                    if (selectionActive) {
                        IconButton(onClick = { selectedTagIds = filteredTags.map { it.tagId }.toSet() + selectedTagIds }) {
                            Icon(Icons.Filled.SelectAll, contentDescription = stringResource(R.string.bulk_select_all))
                        }
                        IconButton(onClick = { mergeSources = selectedTags }) {
                            Icon(Icons.Filled.CallMerge, contentDescription = stringResource(R.string.merge_into))
                        }
                        IconButton(onClick = { tagsToGroup = selectedTags }) {
                            Icon(Icons.Filled.Folder, contentDescription = stringResource(R.string.group_into_category))
                        }
                        IconButton(onClick = { tagsToDeleteInBulk = selectedTags }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    } else Box {
                        IconButton(onClick = { sortMenuExpanded = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = stringResource(R.string.sort_tags)
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false }
                        ) {
                            val options = listOf(
                                TagSortOrder.NAME_ASC to R.string.sort_name_asc,
                                TagSortOrder.NAME_DESC to R.string.sort_name_desc,
                                TagSortOrder.COUNT_DESC to R.string.sort_count_desc,
                                TagSortOrder.COUNT_ASC to R.string.sort_count_asc
                            )
                            options.forEach { (order, labelRes) ->
                                CompactDropdownMenuItem(
                                    text = { Text(stringResource(labelRes)) },
                                    trailingIcon = {
                                        if (sortOrder == order) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null
                                            )
                                        }
                                    },
                                    onClick = {
                                        viewModel.setSortOrder(order)
                                        sortMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Search field
            OutlinedTextField(
                value = searchQuery,
                onValueChange = viewModel::setSearchQuery,
                placeholder = { Text(stringResource(R.string.search_tags)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            // Filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TagFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = activeFilter == filter,
                        onClick = { viewModel.setFilter(filter) },
                        label = {
                            Text(
                                when (filter) {
                                    TagFilter.ALL -> stringResource(R.string.filter_all)
                                    TagFilter.HIDDEN -> stringResource(R.string.filter_hidden)
                                    TagFilter.UNUSED -> stringResource(R.string.filter_unused)
                                }
                            )
                        }
                    )
                }
            }

            if (allTags.isEmpty()) {
                // no tag exists at all: say where tags come from
                EmptyState(
                    icon = Icons.Outlined.Sell,
                    title = stringResource(R.string.tag_manager_empty_title),
                    body = stringResource(R.string.tag_manager_empty_body),
                    bottomPadding = AppConstants.BOTTOM_NAV_CONTENT_PADDING,
                )
            } else if (filteredTags.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(R.string.no_tags_found),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                // MainScreen's scaffold doesn't pad content for the bottom nav bar, so the last row needs room
                val listState = rememberLazyListState()
                val dragToSelectModifier = rememberListDragToSelectModifier(
                    state = listState,
                    onRangeSelectionStart = { anchorIndex ->
                        val anchor = filteredTags.getOrNull(anchorIndex)
                        if (anchor != null) {
                            selectionBeforeDrag = selectedTagIds.toList()
                            isDragSelecting = anchor.tagId !in selectedTagIds
                            selectedTagIds = applyRangeSelection(
                                selectedTagIds.toList(), listOf(anchor.tagId), isDragSelecting
                            ).toSet()
                        }
                        anchor != null
                    },
                    onRangeSelectionChange = { anchorIndex, currentIndex ->
                        val before = selectionBeforeDrag
                        if (before != null && filteredTags.isNotEmpty()) {
                            val first = minOf(anchorIndex, currentIndex).coerceAtLeast(0)
                            val last = maxOf(anchorIndex, currentIndex).coerceAtMost(filteredTags.lastIndex)
                            val range = filteredTags.slice(first..last).map { it.tagId }
                            selectedTagIds = applyRangeSelection(before, range, isDragSelecting).toSet()
                        }
                    },
                    onRangeSelectionEnd = { selectionBeforeDrag = null },
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().then(dragToSelectModifier),
                    contentPadding = PaddingValues(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING)
                ) {
                    items(filteredTags, key = { it.tagId }) { tag ->
                        TagManagerRow(
                            tag = tag,
                            fileCount = fileCountPerTag[tag.tagId] ?: 0,
                            memberCount = memberCountPerCategory[tag.tagId] ?: 0,
                            isSelected = tag.tagId in selectedTagIds,
                            selectionActive = selectionActive,
                            onToggleSelect = {
                                selectedTagIds = if (tag.tagId in selectedTagIds) selectedTagIds - tag.tagId
                                                 else selectedTagIds + tag.tagId
                            },
                            onSearchClick = {
                                navController.navigate(Screen.Tags.createRoute(tag.tagName))
                            },
                            onRenameClick = {
                                tagToRename = tag
                                renameText = tag.tagName
                            },
                            onMergeClick = { mergeSources = listOf(tag) },
                            onGroupClick = { tagsToGroup = listOf(tag) },
                            onManageMembersClick = { categoryToManage = tag },
                            onDeleteClick = { tagToDelete = tag }
                        )
                    }
                }
            }
        }
    }

    // ── Delete confirmation ──────────────────────────────────────────────────
    tagToDelete?.let { tag ->
        AlertDialog(
            onDismissRequest = { tagToDelete = null },
            title = { Text(stringResource(R.string.delete_tag_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.delete_tag_confirmation,
                        tag.tagName,
                        fileCountPerTag[tag.tagId] ?: 0
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteTag(tag)
                    tagToDelete = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { tagToDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // ── Rename dialog ────────────────────────────────────────────────────────
    tagToRename?.let { tag ->
        AlertDialog(
            onDismissRequest = { tagToRename = null },
            title = { Text(stringResource(R.string.rename_tag_title)) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.new_name)) }
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.trim().isNotEmpty(),
                    onClick = {
                        viewModel.renameTag(tag.tagId, renameText.trim())
                        tagToRename = null
                    }
                ) { Text(stringResource(R.string.apply)) }
            },
            dismissButton = {
                TextButton(onClick = { tagToRename = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // ── Merge: pick target ───────────────────────────────────────────────────
    if (mergeSources.isNotEmpty() && mergeTarget == null) {
        MergePickerDialog(
            sources = mergeSources,
            allTags = allTags,
            fileCountPerTag = fileCountPerTag,
            onTargetSelected = { mergeTarget = it },
            onDismiss = { mergeSources = emptyList() }
        )
    }

    // ── Merge: confirm ───────────────────────────────────────────────────────
    mergeTarget?.takeIf { mergeSources.isNotEmpty() }?.let { target ->
        val sources = mergeSources
        val retaggedFiles = sources.sumOf { fileCountPerTag[it.tagId] ?: 0 }
        val closeMerge = { mergeSources = emptyList(); mergeTarget = null }
        AlertDialog(
            onDismissRequest = closeMerge,
            title = { Text(stringResource(R.string.merge_tags_title)) },
            text = {
                Text(
                    if (sources.size == 1) {
                        stringResource(R.string.merge_tags_confirmation, sources[0].tagName, target.tagName, retaggedFiles)
                    } else {
                        stringResource(R.string.bulk_merge_confirmation, sources.size, target.tagName, retaggedFiles)
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.mergeTagsInto(sources.map { it.tagId }, target.tagId)
                    selectedTagIds = emptySet()
                    closeMerge()
                }) { Text(stringResource(R.string.merge_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = closeMerge) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    // ── Bulk delete confirmation ─────────────────────────────────────────────
    if (tagsToDeleteInBulk.isNotEmpty()) {
        val doomed = tagsToDeleteInBulk
        AlertDialog(
            onDismissRequest = { tagsToDeleteInBulk = emptyList() },
            title = { Text(stringResource(R.string.bulk_delete_title, doomed.size)) },
            text = {
                Text(stringResource(R.string.bulk_delete_confirmation, doomed.sumOf { fileCountPerTag[it.tagId] ?: 0 }))
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteTags(doomed)
                    selectedTagIds = emptySet()
                    tagsToDeleteInBulk = emptyList()
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { tagsToDeleteInBulk = emptyList() }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    // ── Group into category ──────────────────────────────────────────────────
    if (tagsToGroup.isNotEmpty()) {
        val grouped = tagsToGroup
        GroupIntoCategoryDialog(
            tags = grouped,
            categories = categories.filter { c -> grouped.none { it.tagId == c.tagId } },
            quickCategories = quickCategories.filter { c -> grouped.none { it.tagId == c.tagId } },
            // categories already holding every tag being grouped; for a single tag, simply its categories
            assignedCategories = categories.filter { c ->
                grouped.all { tag -> categoryMemberships.any { it.categoryTagId == c.tagId && it.memberTagId == tag.tagId } }
            },
            onConfirm = { categoryName ->
                viewModel.groupTagsIntoCategory(grouped, categoryName)
                selectedTagIds = emptySet()
                tagsToGroup = emptyList()
            },
            onDismiss = { tagsToGroup = emptyList() }
        )
    }

    // ── Manage category members ──────────────────────────────────────────────
    categoryToManage?.let { category ->
        CategoryMembersDialog(
            category = category,
            allTags = allTags,
            members = viewModel.getCategoryMembers(category.tagId).collectAsState(initial = emptyList()).value,
            onAddMember = { memberTag -> viewModel.groupTagIntoCategory(memberTag, category.tagName) },
            onRemoveMember = { memberTag -> viewModel.removeTagFromCategory(category.tagId, memberTag.tagId) },
            onDismiss = { categoryToManage = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TagManagerRow(
    tag: TagEntity,
    isSelected: Boolean,
    selectionActive: Boolean,
    onToggleSelect: () -> Unit,
    fileCount: Int,
    memberCount: Int,
    onSearchClick: () -> Unit,
    onRenameClick: () -> Unit,
    onMergeClick: () -> Unit,
    onGroupClick: () -> Unit,
    onManageMembersClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .combinedClickable(
                onClick = { if (selectionActive) onToggleSelect() else onSearchClick() },
                // long press is handled by the list's drag-to-select modifier
                onLongClick = null
            )
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionActive) {
            Checkbox(checked = isSelected, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
        }
        // Category indicator (a category groups other tags — see IMPROVEMENTS.md)
        if (tag.isCategory) {
            Icon(
                imageVector = Icons.Filled.Folder,
                contentDescription = stringResource(R.string.category_tag_description),
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(end = 6.dp)
            )
        }

        // Tag name
        Text(
            text = tag.tagName,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )

        // Member count (category tags only)
        if (tag.isCategory) {
            Text(
                text = stringResource(R.string.category_member_count, memberCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(6.dp))
        }

        // File count
        Text(
            text = stringResource(R.string.tag_file_count, fileCount),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Hidden indicator
        if (tag.isHidden) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = stringResource(R.string.hidden_tag_description),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 4.dp)
            )
        }

        // 3-dot overflow menu (single-tag actions; hidden while selecting)
        if (selectionActive) Spacer(modifier = Modifier.size(48.dp)) else Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more_options))
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                CompactDropdownMenuItem(
                    text = { Text(stringResource(R.string.search_by_tags)) },
                    onClick = { menuExpanded = false; onSearchClick() }
                )
                CompactDropdownMenuItem(
                    text = { Text(stringResource(R.string.rename)) },
                    onClick = { menuExpanded = false; onRenameClick() }
                )
                CompactDropdownMenuItem(
                    text = { Text(stringResource(R.string.merge_into)) },
                    onClick = { menuExpanded = false; onMergeClick() }
                )
                CompactDropdownMenuItem(
                    text = { Text(stringResource(R.string.group_into_category)) },
                    onClick = { menuExpanded = false; onGroupClick() }
                )
                if (tag.isCategory) {
                    CompactDropdownMenuItem(
                        text = { Text(stringResource(R.string.manage_members)) },
                        onClick = { menuExpanded = false; onManageMembersClick() }
                    )
                }
                CompactDropdownMenuItem(
                    text = { Text(stringResource(R.string.delete)) },
                    onClick = { menuExpanded = false; onDeleteClick() }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MergePickerDialog(
    sources: List<TagEntity>,
    allTags: List<TagEntity>,
    fileCountPerTag: Map<Long, Int>,
    onTargetSelected: (TagEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val sourceIds = sources.map { it.tagId }.toSet()
    var query by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<TagEntity?>(null) }
    var isSuggestionsExpanded by remember { mutableStateOf(false) }
    val suggestions = if (query.trim().length < AppConstants.MIN_TAG_SUGGESTION_CHARS) emptyList()
    else allTags.filter {
        it.tagId !in sourceIds && it.tagName.contains(query.trim(), ignoreCase = true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (sources.size == 1) stringResource(R.string.merge_pick_target_title, sources[0].tagName)
                else stringResource(R.string.bulk_merge_pick_target_title, sources.size)
            )
        },
        text = {
            ExposedDropdownMenuBox(
                expanded = isSuggestionsExpanded && suggestions.isNotEmpty(),
                onExpandedChange = { isSuggestionsExpanded = it }
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        target = allTags.firstOrNull { tag ->
                            tag.tagId !in sourceIds && tag.tagName.equals(it.trim(), ignoreCase = true)
                        }
                        isSuggestionsExpanded = true
                    },
                    placeholder = { Text(stringResource(R.string.search_tags)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                )
                ExposedDropdownMenu(
                    expanded = isSuggestionsExpanded && suggestions.isNotEmpty(),
                    onDismissRequest = { isSuggestionsExpanded = false }
                ) {
                    suggestions.forEach { tag ->
                        CompactDropdownMenuItem(
                            text = {
                                Text("${tag.tagName} (${stringResource(R.string.tag_file_count, fileCountPerTag[tag.tagId] ?: 0)})")
                            },
                            trailingIcon = if (tag.isHidden) {
                                { Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                            } else null,
                            onClick = {
                                target = tag
                                query = tag.tagName
                                isSuggestionsExpanded = false
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = target != null,
                onClick = { target?.let(onTargetSelected) }
            ) { Text(stringResource(R.string.merge_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

/**
 * Picks (or types) the category [tag] should be grouped under. [categories]
 * lists existing category tags as shortcuts; typing a name that doesn't match
 * one creates a new category (see TagRepository.getOrCreateCategoryTag).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GroupIntoCategoryDialog(
    tags: List<TagEntity>,
    categories: List<TagEntity>,
    quickCategories: List<TagEntity>,
    assignedCategories: List<TagEntity>,
    onConfirm: (categoryName: String) -> Unit,
    onDismiss: () -> Unit
) {
    var categoryName by remember { mutableStateOf("") }
    var isSuggestionsExpanded by remember { mutableStateOf(false) }
    val suggestions = if (categoryName.trim().length < AppConstants.MIN_TAG_SUGGESTION_CHARS) emptyList()
    else categories.filter {
        it.tagName.contains(categoryName.trim(), ignoreCase = true) &&
            !it.tagName.equals(categoryName.trim(), ignoreCase = true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (tags.size == 1) stringResource(R.string.group_into_category_title, tags[0].tagName)
                else stringResource(R.string.bulk_group_title, tags.size)
            )
        },
        text = {
            Column {
                if (assignedCategories.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.already_in_categories),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        assignedCategories.forEach { category ->
                            ClickableChip(
                                text = category.tagName,
                                onClick = {},
                                onLongClick = {},
                                icon = Icons.Filled.Folder
                            )
                        }
                    }
                }
                ExposedDropdownMenuBox(
                    expanded = isSuggestionsExpanded && suggestions.isNotEmpty(),
                    onExpandedChange = { isSuggestionsExpanded = it }
                ) {
                    OutlinedTextField(
                        value = categoryName,
                        onValueChange = {
                            categoryName = it
                            isSuggestionsExpanded = true
                        },
                        label = { Text(stringResource(R.string.category_name_label)) },
                        placeholder = { Text(stringResource(R.string.category_name_hint)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = isSuggestionsExpanded && suggestions.isNotEmpty(),
                        onDismissRequest = { isSuggestionsExpanded = false }
                    ) {
                        suggestions.forEach { category ->
                            CompactDropdownMenuItem(
                                text = { Text(category.tagName) },
                                onClick = {
                                    categoryName = category.tagName
                                    isSuggestionsExpanded = false
                                }
                            )
                        }
                    }
                }
                if (quickCategories.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.recent_categories),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        quickCategories.forEach { category ->
                            ClickableChip(
                                text = category.tagName,
                                onClick = { categoryName = category.tagName },
                                onLongClick = {},
                                icon = Icons.Filled.Folder
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = categoryName.trim().isNotEmpty(),
                onClick = { onConfirm(categoryName.trim()) }
            ) { Text(stringResource(R.string.apply)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

/**
 * Lists [category]'s current members as removable chips, plus a dropdown to add
 * any other tag (excluding [category] itself and tags already in it).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CategoryMembersDialog(
    category: TagEntity,
    allTags: List<TagEntity>,
    members: List<TagEntity>,
    onAddMember: (TagEntity) -> Unit,
    onRemoveMember: (TagEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var addQuery by remember { mutableStateOf("") }
    var isSuggestionsExpanded by remember { mutableStateOf(false) }
    val memberIds = members.map { it.tagId }.toSet()
    val suggestions = allTags.filter {
        it.tagId != category.tagId &&
            it.tagId !in memberIds &&
            addQuery.trim().length >= AppConstants.MIN_TAG_SUGGESTION_CHARS &&
            it.tagName.contains(addQuery.trim(), ignoreCase = true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.category_members_title, category.tagName)) },
        text = {
            Column {
                if (members.isEmpty()) {
                    Text(
                        text = stringResource(R.string.no_members_yet),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    FlowRow(modifier = Modifier.fillMaxWidth()) {
                        members.forEach { member ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ClickableChip(
                                    text = member.tagName,
                                    onClick = {},
                                    onLongClick = {},
                                    icon = if (member.isCategory) Icons.Filled.Folder else null
                                )
                                IconButton(
                                    onClick = { onRemoveMember(member) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.remove_member_description),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                ExposedDropdownMenuBox(
                    expanded = isSuggestionsExpanded,
                    onExpandedChange = { isSuggestionsExpanded = it }
                ) {
                    OutlinedTextField(
                        value = addQuery,
                        onValueChange = {
                            addQuery = it
                            isSuggestionsExpanded = it.isNotEmpty()
                        },
                        label = { Text(stringResource(R.string.add_member)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = isSuggestionsExpanded && suggestions.isNotEmpty(),
                        onDismissRequest = { isSuggestionsExpanded = false }
                    ) {
                        suggestions.forEach { candidate ->
                            CompactDropdownMenuItem(
                                text = { Text(candidate.tagName) },
                                onClick = {
                                    onAddMember(candidate)
                                    addQuery = ""
                                    isSuggestionsExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
        }
    )
}
