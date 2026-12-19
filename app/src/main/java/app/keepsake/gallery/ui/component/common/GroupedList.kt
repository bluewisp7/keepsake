package app.keepsake.gallery.ui.component.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * iOS-Settings-style grouped lists, shared by Settings and Menu: a small header above one
 * rounded surface whose rows are separated by dividers inset to the text start.
 * The caller supplies the 16dp side margins from the screen edge.
 */
val GroupedShape = RoundedCornerShape(16.dp)

/**
 * A header (optional), the rounded group below it and an optional [footer]: a short explanation
 * in small text under the group, like the footers of iOS Settings.
 */
@Composable
fun GroupedSection(
    header: String?,
    modifier: Modifier = Modifier,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (header != null) {
            GroupedSectionHeader(header)
        }
        Surface(
            shape = GroupedShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(content = content)
        }
        if (footer != null) {
            GroupedSectionFooter(footer)
        }
    }
}

/** Small explanation under a group, aligned with [GroupedSectionHeader]. */
@Composable
fun GroupedSectionFooter(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp),
    )
}

/** Small section label above a group; 12dp inside the 16dp margin, so 28dp from the screen edge. */
@Composable
fun GroupedSectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 12.dp, top = 4.dp, bottom = 6.dp),
    )
}

/** Divider between two rows, inset to where the row text starts (past the icon badge). */
@Composable
fun GroupedDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 64.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

private val GROUPED_ROW_PROGRESS_GAP = 6.dp
// gap plus the progress bar's own 4dp height
private val GROUPED_ROW_PROGRESS_SLOT = GROUPED_ROW_PROGRESS_GAP + 4.dp

/**
 * One row of a [GroupedSection]: tonal icon badge, [title], optional [supportingText], optional
 * [progress] (a fraction, or negative for an indeterminate bar) and a [trailing] slot filled with
 * [GroupedSwitch], [GroupedValue] or [GroupedChevron].
 *
 * A row whose text or progress changes while it is on screen (the Menu's scan row) passes
 * [supportingLines] (the supporting text always takes exactly that many lines, the title one) and
 * [reserveProgressSpace] (the bar's slot is kept while there is no progress), so the row and the
 * card around it keep their size.
 */
@Composable
fun GroupedRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    enabled: Boolean = true,
    progress: Float? = null,
    trailing: @Composable (() -> Unit)? = null,
    supportingLines: Int? = null,
    reserveProgressSpace: Boolean = false,
) {
    Surface(onClick = onClick, enabled = enabled, color = Color.Transparent, modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (supportingLines != null) 1 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                )
                if (supportingText != null) {
                    Text(
                        supportingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        minLines = supportingLines ?: 1,
                        maxLines = supportingLines ?: Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (progress == null && reserveProgressSpace) {
                    // the bar's slot stays, so the row keeps its height when progress starts and stops
                    Spacer(Modifier.height(GROUPED_ROW_PROGRESS_SLOT))
                } else if (progress != null) {
                    Spacer(Modifier.height(GROUPED_ROW_PROGRESS_GAP))
                    if (progress >= 0f) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
                    trailing()
                }
            }
        }
    }
}

/** Trailing switch; the row's own click should toggle the same state. */
@Composable
fun GroupedSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(checked = checked, onCheckedChange = onCheckedChange)
}

/** Trailing current value in onSurfaceVariant, usually followed by a [GroupedChevron]. */
@Composable
fun GroupedValue(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 140.dp),
    )
}

/** Trailing chevron for rows that open something. */
@Composable
fun GroupedChevron() {
    Icon(
        Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Value text plus chevron, the usual trailing for a row that shows a choice and opens its picker. */
@Composable
fun GroupedValueChevron(text: String) {
    GroupedValue(text)
    GroupedChevron()
}
