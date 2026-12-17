package app.keepsake.gallery.ui.component.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.ui.component.common.items.ClickableChip

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** One-tap tag suggestions; tags whose lowercase name is in [recentTagNames] get a history icon. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SuggestedTagChips(
    tags: List<TagEntity>,
    recentTagNames: Set<String>,
    onTagClick: (TagEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    if (tags.isEmpty()) return
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tags.forEach { tag ->
            ClickableChip(
                text = tag.tagName,
                onClick = { onTagClick(tag) },
                onLongClick = {},
                icon = if (tag.tagName.lowercase() in recentTagNames) Icons.Default.History else null
            )
        }
    }
}
