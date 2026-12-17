package app.keepsake.gallery.ui.component.slideshow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NewLabel
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import app.keepsake.gallery.R
import app.keepsake.gallery.utils.AppConstants

/**
 * Slideshow controls shown over the current slide: position counter, a quiet [statusText] line
 * (paused, when the slide moves on), previous / next, pause / resume and add tag. Only the buttons take pointer input, so touches elsewhere on the
 * overlay fall through to the slide underneath.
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
            OverlayIconButton(Icons.Filled.SkipPrevious, stringResource(R.string.previous), onPrevious)
            OverlayIconButton(
                icon = if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                label = stringResource(if (isPaused) R.string.slideshow_resume else R.string.slideshow_pause),
                onClick = onTogglePause
            )
            OverlayIconButton(Icons.Filled.SkipNext, stringResource(R.string.next), onNext)
            OverlayIconButton(Icons.Filled.NewLabel, stringResource(R.string.add_tag), onAddTag)
        }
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
