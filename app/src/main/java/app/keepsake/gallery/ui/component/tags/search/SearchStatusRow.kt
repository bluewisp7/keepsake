package app.keepsake.gallery.ui.component.tags.search

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R

/**
 * Project: Keepsake
 * File: SearchStatusRow
 *
 * Small status line showing the active search mode (AND/OR) and result order
 * (Random/Ordered). Extracted from TagsSearchScreen (IMPROVEMENTS.md #6 —
 * oversized screen files).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun SearchStatusRow(isExclusiveSearch: Boolean, isRandomOrder: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (isExclusiveSearch)
                stringResource(R.string.and_search)
            else
                stringResource(R.string.or_search),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = if (isRandomOrder) stringResource(R.string.random)
            else
                stringResource(R.string.ordered),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
