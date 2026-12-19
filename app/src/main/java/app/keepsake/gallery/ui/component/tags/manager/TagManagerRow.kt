package app.keepsake.gallery.ui.component.tags.manager

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.ui.component.common.GroupedSectionHeader
import app.keepsake.gallery.ui.component.common.dropdown_menus.CompactDropdownMenuItem
import app.keepsake.gallery.utils.AppConstants

/**
 * Project: Keepsake
 * File: TagManagerRow
 *
 * One Tag Manager row: a separate tonal card (the rows of a section touch with a small gap, the
 * section's ends are rounded like the grouped cards of Settings), a leading badge that says what
 * the tag is, its name, a supporting line with the counts and the overflow menu.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Composable
fun TagManagerSectionHeader(section: TagManagerSection, modifier: Modifier = Modifier) {
    GroupedSectionHeader(
        text = stringResource(
            when (section) {
                TagManagerSection.GROUPS -> R.string.tag_manager_section_groups
                TagManagerSection.TAGS -> R.string.tag_manager_section_tags
            }
        ),
        modifier = modifier.padding(top = 12.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TagManagerRow(
    tag: TagEntity,
    position: TagRowPosition,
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
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val containerColor by animateColorAsState(
        if (isSelected) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        label = "tagRowContainer"
    )
    val shape = rowShape(position)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .combinedClickable(
                onClick = { if (selectionActive) onToggleSelect() else onSearchClick() },
                // long press is handled by the list's drag-to-select modifier
                onLongClick = null
            )
            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TagBadge(tag = tag, isSelected = isSelected)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = tag.tagName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (tag.isHidden) {
                    Spacer(Modifier.width(8.dp))
                    HiddenLabel()
                }
            }
            Text(
                text = supportingText(tag, fileCount, memberCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // a group's members are its main action, so they get a button of their own beside the menu
        if (tag.isCategory && !selectionActive) {
            FilledTonalButton(
                onClick = onManageMembersClick,
                contentPadding = PaddingValues(horizontal = AppConstants.TAG_MANAGER_MEMBERS_BUTTON_PADDING),
            ) {
                Text(stringResource(R.string.tag_manager_members_button))
            }
        }

        // single-tag actions; hidden while selecting, with the slot kept so rows do not shift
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
                CompactDropdownMenuItem(
                    text = { Text(stringResource(R.string.delete)) },
                    onClick = { menuExpanded = false; onDeleteClick() }
                )
            }
        }
    }
}

private fun rowShape(position: TagRowPosition): Shape {
    val outer = AppConstants.TAG_MANAGER_ROW_OUTER_CORNER
    val inner = AppConstants.TAG_MANAGER_ROW_INNER_CORNER
    return when (position) {
        TagRowPosition.ONLY -> RoundedCornerShape(outer)
        TagRowPosition.FIRST -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        TagRowPosition.MIDDLE -> RoundedCornerShape(inner)
        TagRowPosition.LAST -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
    }
}

/**
 * Leading badge: a check on primary while selected; otherwise an eye-off for a hidden tag, a folder
 * in a rounded square for a group, and for a plain tag its initial in a circle tinted by name, so
 * neighbouring rows differ at a glance.
 */
@Composable
private fun TagBadge(tag: TagEntity, isSelected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when {
        isSelected -> colors.primary to colors.onPrimary
        tag.isHidden -> colors.surfaceContainerHighest to colors.onSurfaceVariant
        tag.isCategory -> colors.tertiaryContainer to colors.onTertiaryContainer
        else -> listOf(
            colors.primaryContainer to colors.onPrimaryContainer,
            colors.secondaryContainer to colors.onSecondaryContainer,
            colors.tertiaryContainer to colors.onTertiaryContainer
        ).let { palette -> palette[tagBadgeColorIndex(tag.tagName, palette.size)] }
    }
    // a group's badge is a rounded square, so it differs from a tag's circle by shape too
    val shape = if (tag.isCategory && !isSelected) RoundedCornerShape(12.dp) else CircleShape
    val description = when {
        isSelected -> stringResource(R.string.tag_manager_selected_description)
        tag.isHidden -> stringResource(R.string.hidden_tag_description)
        tag.isCategory -> stringResource(R.string.category_tag_description)
        else -> null
    }
    Box(
        modifier = Modifier
            .size(AppConstants.TAG_MANAGER_BADGE_SIZE)
            .clip(shape)
            .background(container)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        when {
            isSelected -> Icon(Icons.Filled.Check, contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
            tag.isHidden -> Icon(Icons.Filled.VisibilityOff, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
            tag.isCategory -> Icon(Icons.Filled.Folder, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
            else -> Text(
                text = tag.tagName.trim().take(1).uppercase().ifEmpty { "#" },
                style = MaterialTheme.typography.titleMedium,
                color = content
            )
        }
    }
}

@Composable
private fun HiddenLabel() {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(
            text = stringResource(R.string.tag_manager_hidden_label),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun supportingText(tag: TagEntity, fileCount: Int, memberCount: Int): String {
    val files = pluralStringResource(R.plurals.tag_manager_file_count, fileCount, fileCount)
    if (!tag.isCategory) return files
    val members = pluralStringResource(R.plurals.tag_manager_member_count, memberCount, memberCount)
    val group = stringResource(
        R.string.tag_manager_supporting_join, stringResource(R.string.tag_manager_group_label), members
    )
    return stringResource(R.string.tag_manager_supporting_join, group, files)
}
