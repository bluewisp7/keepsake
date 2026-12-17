package app.keepsake.gallery.ui.component.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R

/**
 * Project: Keepsake
 *
 * Inline progress of a library scan (first run and the rebuild screen): a bar, determinate once
 * the file count is known, and one line of text under it.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun ScanProgress(progress: Int, total: Int, percentage: Int, modifier: Modifier = Modifier) {
    // cap at 1 so a count that runs past the estimate never overflows the bar
    val fraction = if (total > 0) minOf(1f, progress.toFloat() / total) else 0f
    Column(
        modifier = modifier.padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (total > 0) {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Text(
            text = if (total > 0) {
                stringResource(R.string.first_run_scan_progress, progress, total, percentage)
            } else {
                stringResource(R.string.first_run_scan_starting)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
