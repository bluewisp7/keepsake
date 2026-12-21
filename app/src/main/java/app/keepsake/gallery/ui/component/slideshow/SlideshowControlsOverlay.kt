package app.keepsake.gallery.ui.component.slideshow

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import app.keepsake.gallery.utils.AppConstants

/**
 * Slideshow controls shown over the current slide: position counter, a quiet [statusText] line
 * (paused, when the slide moves on), previous / next, pause / resume and add tag. Pause is a
 * labelled pill, because it pauses the slideshow and not the video, which has its own button.
 * Only the buttons take pointer input, so touches elsewhere on the overlay fall through to the
 * slide underneath.
 */
@Composable
fun SlideshowControlsOverlay(
    position: Int,
    total: Int,
    statusText: String?,
    isPaused: Boolean,
    onPrevious: () -> Unit,
    onTogglePause: () -> Unit,
    onNext: () -> Unit,
    onAddTag: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .background(
                color = MaterialTheme.colorScheme.scrim.copy(alpha = AppConstants.SLIDESHOW_OVERLAY_BACKGROUND_ALPHA),
                shape = RoundedCornerShape(AppConstants.SLIDESHOW_OVERLAY_CORNER_RADIUS)
            )
            .padding(AppConstants.SLIDESHOW_OVERLAY_INNER_PADDING)
    ) {
        Text(
            text = stringResource(R.string.slideshow_position, position, total),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium
        )
        if (statusText != null) {
            Text(
                text = statusText,
                color = Color.White.copy(alpha = 0.75f),
                style = MaterialTheme.typography.labelSmall
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OverlayIconButton(KeepsakeIcons.Previous, stringResource(R.string.previous), onPrevious)
            SlideshowPausePill(isPaused = isPaused, onClick = onTogglePause)
            OverlayIconButton(KeepsakeIcons.Next, stringResource(R.string.next), onNext)
            OverlayIconButton(KeepsakeIcons.TagAdd, stringResource(R.string.add_tag), onAddTag)
        }
    }
}

/** Pauses the slideshow; filled while it is paused. */
@Composable
private fun SlideshowPausePill(isPaused: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (isPaused) R.string.slideshow_resume else R.string.slideshow_pause)
    val contentColor = if (isPaused) Color.Black else Color.White
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(AppConstants.SLIDESHOW_OVERLAY_BUTTON_SIZE)
            .padding(vertical = 2.dp)
            .clip(CircleShape)
            .background(if (isPaused) Color.White else Color.White.copy(alpha = 0.16f))
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick { onClick(); true }
            }
            .padding(horizontal = 10.dp)
    ) {
        Icon(
            imageVector = if (isPaused) KeepsakeIcons.Play else KeepsakeIcons.Pause,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = stringResource(R.string.slideshow_pause_pill),
            color = contentColor,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}

@Composable
private fun OverlayIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(AppConstants.SLIDESHOW_OVERLAY_BUTTON_SIZE)) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(AppConstants.SLIDESHOW_OVERLAY_ICON_SIZE)
        )
    }
}
