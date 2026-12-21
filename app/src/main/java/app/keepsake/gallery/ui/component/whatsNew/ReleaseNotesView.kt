package app.keepsake.gallery.ui.component.whatsNew

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R

/**
 * Project: Keepsake
 * File: ReleaseNotesView
 *
 * The changes of one version, grouped under coloured labels (New, Better, Fixed). Used by the
 * changelog in Help and by the "What's new" dialog.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun ReleaseNotesView(text: String, modifier: Modifier = Modifier) {
    val groups = remember(text) { parseReleaseNotes(text) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        groups.forEach { group ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (group.title != null) GroupLabel(group.title)
                group.entries.forEach { ReleaseNoteRow(it) }
            }
        }
    }
}

@Composable
private fun GroupLabel(title: String) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (title) {
        stringResource(R.string.release_group_new) -> colors.primaryContainer to colors.onPrimaryContainer
        stringResource(R.string.release_group_fixed) -> colors.tertiaryContainer to colors.onTertiaryContainer
        else -> colors.secondaryContainer to colors.onSecondaryContainer
    }
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = content,
        modifier = Modifier
            .background(container, CircleShape)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

@Composable
private fun ReleaseNoteRow(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(start = 4.dp)) {
        Box(
            modifier = Modifier
                .padding(top = 8.dp)
                .size(5.dp)
                .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
