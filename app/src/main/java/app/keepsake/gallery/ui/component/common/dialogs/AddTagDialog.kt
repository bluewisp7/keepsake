package app.keepsake.gallery.ui.component.common.dialogs

import app.keepsake.gallery.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.ui.component.common.ExistingTagChips
import app.keepsake.gallery.ui.component.common.OkAndCancelButtons
import app.keepsake.gallery.ui.component.common.SuggestedTagChips
import app.keepsake.gallery.ui.component.common.dropdown_menus.CompactDropdownMenuItem
import app.keepsake.gallery.ui.component.common.items.ClickableChip
import app.keepsake.gallery.ui.viewmodel.TagsViewModel
import app.keepsake.gallery.utils.AppConstants
import kotlinx.coroutines.CancellationException

/**
 * Project: Keepsake
 * File: AddTagDialog
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class
)
@Composable
fun AddTagDialog(
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit, // Accepts a list of tags
    // the files the tags go to: the tags they all already carry are listed at the top and left out
    // of the one-tap suggestions. Empty when the target is not a fixed set of files (a folder)
    targetFileIds: Set<String> = emptySet(),
    tagsViewModel: TagsViewModel = hiltViewModel() // Injecting TagsViewModel
) {
    // read from Room by id, so a selection bigger than the loaded page of a paged list is covered;
    // the dialog waits for it (a few ms) so the suggestion row does not change under the finger
    val existingTags by produceState<List<TagEntity>?>(
        initialValue = if (targetFileIds.isEmpty()) emptyList() else null,
        targetFileIds
    ) {
        value = try {
            tagsViewModel.loadTagsCommonToFiles(targetFileIds)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // the row is a hint only; the dialog still works without it
            emptyList()
        }
    }
    val loadedExistingTags = existingTags ?: return

    var tagName by remember { mutableStateOf("") } // Current input
    var isSuggestionsExpanded by remember { mutableStateOf(false) } // Dropdown visibility
    val addedTags = remember { mutableStateListOf<String>() } // List of added tags

    // Autocomplete only from visible tags
    val visibleTags by tagsViewModel.visibleTags.collectAsState()
    val suggestions = visibleTags.filter {
        it.tagName.startsWith(tagName.trim(), ignoreCase = true) && tagName.trim().length >= AppConstants.MIN_TAG_SUGGESTION_CHARS
    }

    val suggestedTags by tagsViewModel.suggestedTags.collectAsState()
    val recentTagNames by tagsViewModel.recentTagNames.collectAsState()
    val hiddenSuggestionNames = loadedExistingTags.map { it.tagName.lowercase() }.toSet() +
        addedTags.map { it.lowercase() }
    val visibleSuggestedTags = suggestedTags
        .filter { it.tagName.lowercase() !in hiddenSuggestionNames }
        .take(AppConstants.MAX_SUGGESTED_TAG_CHIPS)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_tags)) },
        text = {
            Column {
                ExistingTagChips(
                    label = stringResource(
                        if (targetFileIds.size == 1) R.string.add_tags_existing_single
                        else R.string.add_tags_existing_common
                    ),
                    tags = loadedExistingTags
                )

                // TextField with Exposed Dropdown for tag suggestions
                ExposedDropdownMenuBox(
                    expanded = isSuggestionsExpanded && suggestions.isNotEmpty(),
                    onExpandedChange = { isSuggestionsExpanded = it }
                ) {
                    TextField(
                        value = tagName,
                        onValueChange = { input ->
                            tagName = input
                            // `suggestions` here still reflects the previous text, so only flag the
                            // menu as wanted; it opens once suggestions for this text exist
                            isSuggestionsExpanded = true
                        },
                        label = { Text(stringResource(R.string.tag_name)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp)
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                        trailingIcon = {
                            if (tagName.isNotEmpty()) {
                                IconButton(onClick = {
                                    tagName = ""
                                    isSuggestionsExpanded = false
                                }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.clear_search)
                                    )
                                }
                            }
                        }
                    )

                    // Dropdown menu for tag suggestions
                    ExposedDropdownMenu(
                        expanded = isSuggestionsExpanded && suggestions.isNotEmpty(),
                        onDismissRequest = { isSuggestionsExpanded = false }
                    ) {
                        suggestions.forEach { tag ->
                            CompactDropdownMenuItem(
                                text = { Text(tag.tagName) },
                                onClick = {
                                    val trimmedTagName = tag.tagName
                                    if (!addedTags.any { it.equals(trimmedTagName, ignoreCase = true) }) {
                                        addedTags.add(trimmedTagName)
                                    }
                                    tagName = ""
                                    isSuggestionsExpanded = false
                                }
                            )
                        }
                    }
                }

                SuggestedTagChips(
                    tags = visibleSuggestedTags,
                    recentTagNames = recentTagNames.map { it.lowercase() }.toSet(),
                    onTagClick = { tag ->
                        if (!addedTags.any { it.equals(tag.tagName, ignoreCase = true) }) {
                            addedTags.add(tag.tagName)
                        }
                    }
                )

                // Display added tags as clickable chips
                if (addedTags.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                    ) {
                        addedTags.forEach { tag ->
                            ClickableChip(
                                text = tag,
                                onClick = {
                                    addedTags.remove(tag) // Remove tag on chip click
                                },
                                onLongClick = {} // Optional: Handle long click if needed
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            // the button says what it does next: put the typed tag on the list, or finish with the list
            val typedTagName = tagName.trim()
            OkAndCancelButtons(
                onCancelClick = onDismiss,
                confirmText = stringResource(if (typedTagName.isNotEmpty()) R.string.add_tag else R.string.finish),
                confirmEnabled = typedTagName.isNotEmpty() || addedTags.isNotEmpty(),
                onConfirmClick = {
                    if (typedTagName.isNotEmpty()) {
                        if (addedTags.none { it.equals(typedTagName, ignoreCase = true) }) addedTags.add(typedTagName)
                        tagName = ""
                    } else {
                        val tagNames = addedTags.toList()
                        // recorded here so every call site feeds the recent list without duplicating it
                        tagsViewModel.recordRecentTags(tagNames)
                        onConfirm(tagNames)
                    }
                }
            )
        }
    )
}
