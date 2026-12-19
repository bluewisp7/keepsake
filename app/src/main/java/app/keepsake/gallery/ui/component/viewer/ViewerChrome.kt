package app.keepsake.gallery.ui.component.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import app.keepsake.gallery.ui.component.common.items.FileNameText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.common.dropdown_menus.CompactDropdownMenuItem
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.DateUtils
import java.util.Date

/**
 * Project: Keepsake
 * File: ViewerChrome
 *
 * The viewer's bars, drawn as translucent gradients over the media like Telegram's: back, position
 * and the ⋮ menu on top; video seek bar, thumbnail strip, file name/date and actions below.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

private val TopScrim = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent))
private val BottomScrim = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ViewerTopBar(
    position: Int,
    total: Int,
    isVideo: Boolean,
    chosenSpeed: Float,
    onBack: () -> Unit,
    onOpenExternally: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onSpeedChosen: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var isMenuExpanded by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(TopScrim)
            // ignoring visibility: the bars hide with the system bars, and must not jump while fading
            .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.back),
                tint = Color.White
            )
        }
        Text(
            text = stringResource(R.string.viewer_position, position, total),
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp)
        )
        Box {
            IconButton(onClick = { isMenuExpanded = true }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.viewer_more_options),
                    tint = Color.White
                )
            }
            DropdownMenu(expanded = isMenuExpanded, onDismissRequest = { isMenuExpanded = false }) {
                CompactDropdownMenuItem(
                    text = { Text(stringResource(R.string.share)) },
                    leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                    onClick = {
                        isMenuExpanded = false
                        onShare()
                    }
                )
                CompactDropdownMenuItem(
                    text = { Text(stringResource(R.string.open_with_external_app)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                    onClick = {
                        isMenuExpanded = false
                        onOpenExternally()
                    }
                )
                CompactDropdownMenuItem(
                    text = { Text(stringResource(R.string.delete)) },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                    onClick = {
                        isMenuExpanded = false
                        onDelete()
                    }
                )
                if (isVideo) {
                    HorizontalDivider()
                    AppConstants.VIEWER_PLAYBACK_SPEEDS.forEach { speed ->
                        CompactDropdownMenuItem(
                            text = { Text(stringResource(R.string.viewer_speed_option, speed.formatSpeed())) },
                            leadingIcon = {
                                if (speed == chosenSpeed) {
                                    Icon(Icons.Filled.Check, contentDescription = null)
                                } else {
                                    Icon(Icons.Filled.Speed, contentDescription = null, tint = Color.Transparent)
                                }
                            },
                            onClick = {
                                isMenuExpanded = false
                                onSpeedChosen(speed)
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ViewerBottomBar(
    item: ViewerItem,
    onAddTag: () -> Unit,
    modifier: Modifier = Modifier,
    aboveInfo: @Composable () -> Unit = {}
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(BottomScrim)
            .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        aboveInfo()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                FileNameText(
                    name = item.name,
                    color = Color.White,
                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                )
                Text(
                    text = DateUtils.formatLongDateWithTime(Date(item.modifiedTime)),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 13.sp
                )
            }
            IconButton(onClick = onAddTag) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Label,
                    contentDescription = stringResource(R.string.add_tag),
                    tint = Color.White
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
        }
    }
}
