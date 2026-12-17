package app.keepsake.gallery.ui.component.common.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.ui.component.common.OkAndCancelButtons
import app.keepsake.gallery.ui.component.common.dropdown_menus.CompactDropdownMenuItem
import app.keepsake.gallery.ui.component.common.items.ClickableChip
import app.keepsake.gallery.utils.FileOpenUtils
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator

/**
 * Project: Keepsake
 * File: CommonDialog
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */


/** Short waits (list and page loads): the M3 Expressive morphing-shape loading indicator. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadingDialog() {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.scrim.copy(alpha = 0.5f))
    ) {
        LoadingIndicator(modifier = Modifier.size(64.dp))
    }
}

@Composable
fun RenameFileDialog(
    oldFileName: String,                  // The old file name to display
    textFieldString: String,              // Initial text in the TextField (file extension or name part)
    onDismiss: () -> Unit,                // Called when the dialog is dismissed
    onRenameConfirm: (String) -> Unit     // Called when the user confirms the new name
) {
    var newFileName by remember { mutableStateOf(textFieldString) } // State to store the new name

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.rename_file)) },
        text = {
            Column {
                Text(text = stringResource(R.string.old_name, oldFileName))  // Show the old file name
                Spacer(modifier = Modifier.height(8.dp))
                TextField(
                    value = newFileName,                  // Bind the TextField to newFileName
                    onValueChange = { newFileName = it }, // Update newFileName as user types
                    label = { Text(stringResource(R.string.new_name)) },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            OkAndCancelButtons(
                onCancelClick = onDismiss,
                onConfirmClick = { onRenameConfirm(newFileName) } // Pass the new name back to the confirm handler
            )
        }
    )
}

@Composable
fun SelectAppDialog(
    fileUri: String,
    mimeType: String, // Added MIME type parameter
    onAppSelected: (String) -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val appList = FileOpenUtils.listAllAppsForFile(context, fileUri, mimeType) // Pass MIME type to fetch relevant apps

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(text = stringResource(R.string.choose_an_app))
        },
        text = {
            LazyColumn {
                items(appList) { packageName ->
                    TextButton(onClick = {
                        onAppSelected(packageName)
                        onDismissRequest()
                    }) {
                        Text(text = packageName)
                    }
                }
            }
        },
        confirmButton = {}
    )
}

/**
 * [allTags] and [initialFilterTagNames] drive a simplified tag picker (type a name,
 * pick a suggestion, tap a chip to remove it — no AND/OR toggle, no "-tag" exclude
 * syntax; see Search by Tags for those) — only files carrying at least one of the
 * picked tags/categories stay in the tagger's rotation. The picker is disabled
 * while "untagged only" is checked, since an untagged file can never match a tag.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilterDialog(
    initialPhotoFilter: Boolean,
    initialVideoFilter: Boolean,
    initialUntaggedOnlyFilter: Boolean = false,
    allTags: List<TagEntity> = emptyList(),
    initialFilterTagNames: List<String> = emptyList(),
    onDismiss: () -> Unit,
    onApply: (showPhotos: Boolean, showVideos: Boolean, untaggedOnly: Boolean, filterTagNames: List<String>) -> Unit
) {
    var showPhotos by remember { mutableStateOf(initialPhotoFilter) }
    var showVideos by remember { mutableStateOf(initialVideoFilter) }
    var untaggedOnly by remember { mutableStateOf(initialUntaggedOnlyFilter) }
    val selectedTags = remember { mutableStateListOf(*initialFilterTagNames.toTypedArray()) }
    var tagInput by remember { mutableStateOf("") }
    var isSuggestionsExpanded by remember { mutableStateOf(false) }

    val suggestions = allTags.filter {
        it.tagName.startsWith(tagInput.trim(), ignoreCase = true) &&
            tagInput.trim().length >= AppConstants.MIN_TAG_SUGGESTION_CHARS &&
            !selectedTags.any { selected -> selected.equals(it.tagName, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.filter_files)) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = showPhotos,
                        onCheckedChange = { showPhotos = it }
                    )
                    Text(text = stringResource(R.string.show_photos))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = showVideos,
                        onCheckedChange = { showVideos = it }
                    )
                    Text(text = stringResource(R.string.show_videos))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = untaggedOnly,
                        onCheckedChange = { untaggedOnly = it }
                    )
                    Text(text = stringResource(R.string.untagged_only))
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.tagger_filter_tags_label),
                    style = MaterialTheme.typography.labelLarge
                )

                if (!untaggedOnly) {
                    ExposedDropdownMenuBox(
                        expanded = isSuggestionsExpanded && suggestions.isNotEmpty(),
                        onExpandedChange = { isSuggestionsExpanded = it }
                    ) {
                        TextField(
                            value = tagInput,
                            onValueChange = {
                                tagInput = it
                                isSuggestionsExpanded = true
                            },
                            placeholder = { Text(stringResource(R.string.tagger_filter_tags_hint)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = isSuggestionsExpanded && suggestions.isNotEmpty(),
                            onDismissRequest = { isSuggestionsExpanded = false }
                        ) {
                            suggestions.forEach { tag ->
                                CompactDropdownMenuItem(
                                    text = { Text(tag.tagName) },
                                    onClick = {
                                        selectedTags.add(tag.tagName)
                                        tagInput = ""
                                        isSuggestionsExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    if (selectedTags.isNotEmpty()) {
                        FlowRow(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            selectedTags.forEach { tagName ->
                                ClickableChip(
                                    text = tagName,
                                    onClick = { selectedTags.remove(tagName) },
                                    onLongClick = {}
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.tagger_filter_tags_disabled_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(showPhotos, showVideos, untaggedOnly, selectedTags.toList()) }) {
                Text(stringResource(R.string.apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
