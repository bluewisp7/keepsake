package app.keepsake.gallery.ui.component.tags.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.repository.SavedSearch
import app.keepsake.gallery.ui.component.common.dialogs.ConfirmationDialog

/**
 * Project: Keepsake
 * File: SavedSearchDialogs
 *
 * Dialogs for saved tag searches: the name dialog (save and rename), the list for managing them
 * from tag search, and the rename and delete pair shared by that list and the Menu's chips.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** Asks for a saved search's name; [existingNames] lets it say when saving will replace one. */
@Composable
fun SavedSearchNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    existingNames: List<String> = emptyList(),
) {
    var name by remember { mutableStateOf(TextFieldValue(initialName, TextRange(initialName.length))) }
    val trimmed = name.text.trim()
    val replacesExisting = existingNames.any { it.equals(trimmed, ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.saved_search_name)) },
                )
                if (replacesExisting) {
                    Text(
                        stringResource(R.string.saved_search_same_name_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = trimmed.isNotEmpty(), onClick = { onConfirm(trimmed) }) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** Every saved search with rename and delete buttons; tapping a name runs that search. */
@Composable
fun ManageSavedSearchesDialog(
    searches: List<SavedSearch>,
    onOpen: (SavedSearch) -> Unit,
    onRename: (SavedSearch) -> Unit,
    onDelete: (SavedSearch) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.saved_searches)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.saved_searches_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(searches, key = { it.id }) { search ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                search.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onOpen(search) }
                                    .padding(vertical = 12.dp),
                            )
                            IconButton(onClick = { onRename(search) }) {
                                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.rename))
                            }
                            IconButton(onClick = { onDelete(search) }) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
        },
    )
}

/** Rename dialog for [renaming] and delete confirmation for [deleting]; each shows while not null. */
@Composable
fun SavedSearchEditDialogs(
    renaming: SavedSearch?,
    deleting: SavedSearch?,
    onRename: (SavedSearch, String) -> Unit,
    onDelete: (SavedSearch) -> Unit,
    onDismissRename: () -> Unit,
    onDismissDelete: () -> Unit,
) {
    renaming?.let { search ->
        SavedSearchNameDialog(
            title = stringResource(R.string.rename_saved_search),
            initialName = search.name,
            confirmLabel = stringResource(R.string.apply),
            onConfirm = { name ->
                onRename(search, name)
                onDismissRename()
            },
            onDismiss = onDismissRename,
        )
    }
    deleting?.let { search ->
        ConfirmationDialog(
            title = stringResource(R.string.delete_saved_search),
            message = stringResource(R.string.delete_saved_search_message, search.name),
            onConfirm = { onDelete(search) },
            onDismiss = onDismissDelete,
        )
    }
}
