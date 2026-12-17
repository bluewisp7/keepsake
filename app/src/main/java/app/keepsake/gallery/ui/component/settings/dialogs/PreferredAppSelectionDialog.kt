package app.keepsake.gallery.ui.component.settings.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.utils.FileOpenUtils

/**
 * Dialog to select preferred app for opening images, videos, or audio files.
 * Shows "System default" plus all apps that can handle the given MIME type.
 */
@Composable
fun PreferredAppSelectionDialog(
    mimeType: String,
    currentPackageName: String?,
    onAppSelected: (String?) -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val appList = remember(mimeType) { FileOpenUtils.listAppsForMimeType(context, mimeType) }
    val listState = rememberLazyListState()
    val itemCount = 1 + appList.size
    val showScrollbar = itemCount > 5

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(
                text = when {
                    mimeType.startsWith("image") -> stringResource(R.string.select_preferred_app_images)
                    mimeType.startsWith("audio") -> stringResource(R.string.select_preferred_app_audio)
                    else -> stringResource(R.string.select_preferred_app_videos)
                }
            )
        },
        text = {
            Box(modifier = Modifier.height(300.dp)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .clickable { onAppSelected(null) }
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = currentPackageName == null,
                                onClick = { onAppSelected(null) }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.system_default))
                        }
                    }
                    items(appList) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .clickable { onAppSelected(app.packageName) }
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = currentPackageName == app.packageName,
                                onClick = { onAppSelected(app.packageName) }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = app.label)
                        }
                    }
                }
                if (showScrollbar) {
                    val layoutInfo = listState.layoutInfo
                    val totalItems = layoutInfo.totalItemsCount
                    val visibleItems = layoutInfo.visibleItemsInfo.size
                    if (totalItems > visibleItems) {
                        val listHeightDp = 300f
                        val thumbHeightDp = listHeightDp * (visibleItems.toFloat() / totalItems).coerceIn(0.1f, 1f)
                        val scrollRange = (totalItems - visibleItems).toFloat().coerceAtLeast(1f)
                        val thumbOffsetDp = (listHeightDp - thumbHeightDp) *
                            (listState.firstVisibleItemIndex.toFloat() / scrollRange).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(4.dp)
                                .padding(end = 4.dp)
                                .clip(MaterialTheme.shapes.extraSmall)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = thumbOffsetDp.dp)
                                    .width(4.dp)
                                    .height(thumbHeightDp.dp)
                                    .clip(MaterialTheme.shapes.extraSmall)
                                    .background(MaterialTheme.colorScheme.outline)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismissRequest) {
                Text(stringResource(R.string.back))
            }
        }
    )
}
