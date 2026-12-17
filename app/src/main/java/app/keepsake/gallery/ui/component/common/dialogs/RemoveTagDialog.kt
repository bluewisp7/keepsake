package app.keepsake.gallery.ui.component.common.dialogs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.TagEntity

/**
 * Project: Keepsake
 * File: RemoveTagDialog
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */


@Composable
fun RemoveTagDialog(
    tags: List<TagEntity>,          // List of tags to be displayed
    onDismiss: () -> Unit,          // Action when dialog is dismissed
    onConfirm: (TagEntity, Boolean) -> Unit  // Action when a tag is selected to be removed
) {
    var deleteEntirely by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.remove_tag)) },
        text = {
            Column {
                // Checkbox to select deletion mode
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    Checkbox(
                        checked = deleteEntirely,
                        onCheckedChange = { deleteEntirely = it }
                    )
                    Text(
                        text = stringResource(R.string.delete_tag_entirely),
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }

                HorizontalDivider()

                // List of tags
                tags.forEach { tag ->
                    Text(
                        text = tag.tagName,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onConfirm(tag, deleteEntirely) }
                            .padding(8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
