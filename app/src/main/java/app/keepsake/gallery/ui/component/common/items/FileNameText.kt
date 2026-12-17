package app.keepsake.gallery.ui.component.common.items

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import app.keepsake.gallery.utils.FileNameEllipsis

/**
 * Project: Keepsake
 * File: FileNameText
 *
 * Text for a file name or relative path that, when too long for its space, is cut in the
 * middle so the extension stays visible ("holiday_at...mp4"). See FileNameEllipsis.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun FileNameText(
    name: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
    maxLines: Int = 1,
) {
    val measurer = rememberTextMeasurer()
    val mergedStyle = LocalTextStyle.current.merge(style)
    BoxWithConstraints(modifier = modifier) {
        val maxWidth = constraints.maxWidth
        val shown = remember(name, mergedStyle, maxWidth, maxLines) {
            if (maxWidth == Constraints.Infinity) {
                name
            } else {
                FileNameEllipsis.ellipsize(name) { candidate ->
                    !measurer.measure(
                        text = candidate,
                        style = mergedStyle,
                        overflow = TextOverflow.Clip,
                        maxLines = maxLines,
                        constraints = Constraints(maxWidth = maxWidth),
                    ).hasVisualOverflow
                }
            }
        }
        Text(
            text = shown,
            style = mergedStyle,
            color = color,
            textAlign = textAlign,
            maxLines = maxLines,
            // fallback only; the shortened name already fits
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
