package app.keepsake.gallery.ui.component.help

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Pinch
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.SwipeDown
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R

/**
 * Project: Keepsake
 * File: HelpIllustrations
 *
 * The pictures of the Help pages, drawn in Compose from the theme's colour scheme so they follow
 * light, dark and dynamic colour. No bitmaps, no text but a folder name. Each illustration is its
 * own small composable built from the shared pieces below (tile, tag pill, arrow, document,
 * phone); a few move gently, and stand still when the system's animations are off.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** Which picture an [HelpBlock.Illustration] shows. */
enum class HelpIllustration {
    HIDDEN_TAG,
    CONTENT_FINGERPRINT,
    FILE_MOVE,
    IDENTICAL_COPIES,
    TAG_GROUP,
    TAG_SEARCH,
    VIEWER_GESTURES,
    SLIDESHOW_GESTURES,
    RANGE_SELECTION,
    MOVE_CONFLICT,
    TAG_BACKUP,
    APP_LOCK,
    DOT_FOLDER,
}

private val FrameHeight = 168.dp
private val TileSize = 40.dp
private val TileShape = RoundedCornerShape(10.dp)

/** The rounded panel every illustration sits on; the caption under it carries the meaning. */
@Composable
fun HelpIllustrationView(kind: HelpIllustration, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(FrameHeight)
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(20.dp))
            .padding(16.dp)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        when (kind) {
            HelpIllustration.HIDDEN_TAG -> HiddenTagIllustration()
            HelpIllustration.CONTENT_FINGERPRINT -> ContentFingerprintIllustration()
            HelpIllustration.FILE_MOVE -> FileMoveIllustration()
            HelpIllustration.IDENTICAL_COPIES -> IdenticalCopiesIllustration()
            HelpIllustration.TAG_GROUP -> TagGroupIllustration()
            HelpIllustration.TAG_SEARCH -> TagSearchIllustration()
            HelpIllustration.VIEWER_GESTURES -> GesturesIllustration(
                listOf(Icons.Outlined.Pinch, Icons.Outlined.SwipeDown, Icons.Outlined.Forward10)
            )
            HelpIllustration.SLIDESHOW_GESTURES -> GesturesIllustration(
                listOf(Icons.Outlined.TouchApp, Icons.Outlined.Pause, Icons.Outlined.Shuffle)
            )
            HelpIllustration.RANGE_SELECTION -> RangeSelectionIllustration()
            HelpIllustration.MOVE_CONFLICT -> MoveConflictIllustration()
            HelpIllustration.TAG_BACKUP -> TagBackupIllustration()
            HelpIllustration.APP_LOCK -> AppLockIllustration()
            HelpIllustration.DOT_FOLDER -> DotFolderIllustration()
        }
    }
}

// ── motion ──────────────────────────────────────────────────────────────────

/** False when the user turned animations off (animator duration scale 0). */
@Composable
private fun rememberMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
}

/**
 * 0 → 1 and back, with a rest at both ends so each state can be read; a constant 1 (the end
 * state, which tells the story on its own) when motion is off.
 */
@Composable
private fun loopFraction(label: String, moveMillis: Int = 1200, restMillis: Int = 900): Float {
    if (!rememberMotionEnabled()) return 1f
    val transition = rememberInfiniteTransition(label = label)
    val fraction by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = restMillis + moveMillis + restMillis
                0f at restMillis using FastOutSlowInEasing
                1f at restMillis + moveMillis
            },
            repeatMode = RepeatMode.Reverse,
        ),
        label = label,
    )
    return fraction
}

// ── shared pieces ───────────────────────────────────────────────────────────

/** A stylised photo: a tonal square with a sun and two hills, in one of three tones. */
@Composable
private fun MediaTile(tone: Int, modifier: Modifier = Modifier, size: Dp = TileSize) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (tone % 3) {
        0 -> colors.primaryContainer to colors.onPrimaryContainer
        1 -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    Canvas(modifier = modifier.size(size)) {
        val corner = CornerRadius(this.size.minDimension * 0.25f)
        drawRoundRect(container, cornerRadius = corner)
        val w = this.size.width
        val h = this.size.height
        drawCircle(content.copy(alpha = 0.55f), radius = w * 0.1f, center = Offset(w * 0.7f, h * 0.3f))
        val hills = Path().apply {
            moveTo(w * 0.1f, h * 0.85f)
            lineTo(w * 0.38f, h * 0.48f)
            lineTo(w * 0.58f, h * 0.72f)
            lineTo(w * 0.7f, h * 0.6f)
            lineTo(w * 0.9f, h * 0.85f)
            close()
        }
        drawPath(hills, content.copy(alpha = 0.45f))
    }
}

/** A tag chip without words: an icon and a rounded bar where the name would be. */
@Composable
private fun TagPill(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    barWidth: Dp = 28.dp,
) {
    Row(
        modifier = modifier
            .height(26.dp)
            .background(container, CircleShape)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .size(width = barWidth, height = 6.dp)
                .background(content.copy(alpha = 0.5f), CircleShape)
        )
    }
}

/** A plain right-pointing arrow in the muted content colour. */
@Composable
private fun FlowArrow(modifier: Modifier = Modifier, length: Dp = 32.dp) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier = modifier.size(width = length, height = 16.dp)) {
        val y = size.height / 2
        val stroke = 2.dp.toPx()
        drawLine(color, Offset(0f, y), Offset(size.width - stroke, y), stroke, StrokeCap.Round)
        val head = 6.dp.toPx()
        drawLine(color, Offset(size.width - head, y - head), Offset(size.width - stroke, y), stroke, StrokeCap.Round)
        drawLine(color, Offset(size.width - head, y + head), Offset(size.width - stroke, y), stroke, StrokeCap.Round)
    }
}

/**
 * A file seen as a page of data: a folded-corner sheet with rows of "bytes". With
 * [highlightEnds] the first and last rows are in the accent colour, the part Keepsake reads.
 */
@Composable
private fun DocumentSheet(modifier: Modifier = Modifier, highlightEnds: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier = modifier.size(width = 60.dp, height = 80.dp)) {
        val w = size.width
        val h = size.height
        val fold = w * 0.26f
        val sheet = Path().apply {
            moveTo(0f, 0f)
            lineTo(w - fold, 0f)
            lineTo(w, fold)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(sheet, colors.surfaceContainerHighest)
        drawPath(sheet, colors.outline, style = Stroke(1.5.dp.toPx()))
        drawPath(
            Path().apply { moveTo(w - fold, 0f); lineTo(w - fold, fold); lineTo(w, fold) },
            colors.outline,
            style = Stroke(1.5.dp.toPx()),
        )
        val rows = 7
        val top = fold + 4.dp.toPx()
        val gap = (h - top - 6.dp.toPx()) / rows
        val rowHeight = gap * 0.5f
        for (i in 0 until rows) {
            val isEnd = i == 0 || i == rows - 1
            val color = if (highlightEnds && isEnd) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.3f)
            drawRoundRect(
                color,
                topLeft = Offset(w * 0.14f, top + i * gap),
                size = Size(w * 0.72f, rowHeight),
                cornerRadius = CornerRadius(rowHeight / 2),
            )
        }
    }
}

/** A round tonal badge holding one icon. */
@Composable
private fun IconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    content: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    Box(
        modifier = modifier
            .size(size)
            .background(container, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.5f))
    }
}

/** A phone outline; [content] is centred on its screen. */
@Composable
private fun PhoneFrame(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .size(width = 58.dp, height = 104.dp)
            .border(2.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .padding(6.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(9.dp)),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** A small check or other mark in a filled circle, for the corner of a tile. */
@Composable
private fun CornerMark(icon: ImageVector, container: Color, content: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(18.dp)
            .background(container, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(12.dp))
    }
}

// ── the illustrations ───────────────────────────────────────────────────────

/** A grid of tiles; the two carrying the eye-off tag fade away. */
@Composable
private fun HiddenTagIllustration() {
    val fade = loopFraction("hiddenTag")
    val hidden = setOf(1, 6)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in 0 until 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (col in 0 until 4) {
                        val index = row * 4 + col
                        val isHidden = index in hidden
                        Box {
                            // only the photo fades; its eye-off mark stays to say why
                            MediaTile(tone = index, modifier = Modifier.alpha(if (isHidden) 1f - 0.82f * fade else 1f))
                            if (isHidden) {
                                CornerMark(
                                    Icons.Outlined.VisibilityOff,
                                    MaterialTheme.colorScheme.inverseSurface,
                                    MaterialTheme.colorScheme.inverseOnSurface,
                                    Modifier.align(Alignment.BottomEnd).offset(4.dp, 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        TagPill(
            Icons.Outlined.VisibilityOff,
            container = MaterialTheme.colorScheme.inverseSurface,
            content = MaterialTheme.colorScheme.inverseOnSurface,
        )
    }
}

/** A file whose first and last rows light up, becoming a fingerprint that the tags hang on. */
@Composable
private fun ContentFingerprintIllustration() {
    val glow = loopFraction("fingerprint")
    Row(verticalAlignment = Alignment.CenterVertically) {
        DocumentSheet(highlightEnds = true)
        Spacer(Modifier.width(10.dp))
        FlowArrow()
        Spacer(Modifier.width(10.dp))
        IconBadge(
            Icons.Filled.Fingerprint,
            size = 60.dp,
            container = MaterialTheme.colorScheme.primaryContainer,
            content = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Spacer(Modifier.width(8.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.alpha(0.35f + 0.65f * glow),
        ) {
            TagPill(Icons.AutoMirrored.Outlined.Label, barWidth = 22.dp)
            TagPill(Icons.AutoMirrored.Outlined.Label, barWidth = 30.dp)
        }
    }
}

/** A photo with its tag travels from one folder to another, the tag staying with it. */
@Composable
private fun FileMoveIllustration() {
    val travel = loopFraction("fileMove", moveMillis = 1500)
    val folderColor = MaterialTheme.colorScheme.secondary
    BoxWithConstraints(Modifier.width(240.dp).height(FrameHeight - 32.dp)) {
        val folderSize = 56.dp
        Icon(
            Icons.Filled.Folder,
            contentDescription = null,
            tint = folderColor,
            modifier = Modifier.size(folderSize).align(Alignment.BottomStart),
        )
        Icon(
            Icons.Filled.Folder,
            contentDescription = null,
            tint = folderColor,
            modifier = Modifier.size(folderSize).align(Alignment.BottomEnd),
        )
        val carriedWidth = 64.dp
        val start = (folderSize - carriedWidth) / 2
        val end = maxWidth - folderSize + start
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(carriedWidth)
                .offset(x = start + (end - start) * travel),
        ) {
            MediaTile(tone = 0)
            Spacer(Modifier.height(4.dp))
            TagPill(Icons.AutoMirrored.Outlined.Label, barWidth = 18.dp)
        }
    }
}

/** Two identical copies slide together and become one tile with one fingerprint. */
@Composable
private fun IdenticalCopiesIllustration() {
    val merge = loopFraction("identicalCopies")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(100.dp), contentAlignment = Alignment.Center) {
            MediaTile(tone = 2, size = 48.dp, modifier = Modifier.offset(x = (-26).dp * (1f - merge)))
            MediaTile(
                tone = 2,
                size = 48.dp,
                modifier = Modifier
                    .offset(x = 26.dp * (1f - merge))
                    .alpha(1f - 0.6f * merge),
            )
        }
        Spacer(Modifier.width(8.dp))
        FlowArrow()
        Spacer(Modifier.width(12.dp))
        Box {
            MediaTile(tone = 2, size = 56.dp)
            CornerMark(
                Icons.Filled.Fingerprint,
                MaterialTheme.colorScheme.primary,
                MaterialTheme.colorScheme.onPrimary,
                Modifier.align(Alignment.BottomEnd).offset(5.dp, 5.dp),
            )
        }
    }
}

/** A group chip branching to its member tags, one of which is a group itself. */
@Composable
private fun TagGroupIllustration() {
    val lineColor = MaterialTheme.colorScheme.outline
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        TagPill(
            Icons.Filled.Folder,
            container = colors.primaryContainer,
            content = colors.onPrimaryContainer,
            barWidth = 32.dp,
        )
        Canvas(Modifier.size(width = 28.dp, height = 96.dp)) {
            val stroke = 2.dp.toPx()
            val midY = size.height / 2
            val ys = listOf(size.height * 0.14f, midY, size.height * 0.86f)
            drawLine(lineColor, Offset(0f, midY), Offset(size.width / 2, midY), stroke, StrokeCap.Round)
            drawLine(lineColor, Offset(size.width / 2, ys.first()), Offset(size.width / 2, ys.last()), stroke, StrokeCap.Round)
            ys.forEach { y -> drawLine(lineColor, Offset(size.width / 2, y), Offset(size.width, y), stroke, StrokeCap.Round) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            TagPill(Icons.AutoMirrored.Outlined.Label, barWidth = 26.dp)
            TagPill(Icons.AutoMirrored.Outlined.Label, barWidth = 34.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TagPill(
                    Icons.Filled.Folder,
                    container = colors.primaryContainer,
                    content = colors.onPrimaryContainer,
                    barWidth = 20.dp,
                )
                Spacer(Modifier.width(6.dp))
                FlowArrow(length = 16.dp)
                Spacer(Modifier.width(4.dp))
                TagPill(Icons.AutoMirrored.Outlined.Label, barWidth = 14.dp)
            }
        }
    }
}

/** Two tags to include, one to exclude, the AND/OR switch, and the matching photos. */
@Composable
private fun TagSearchIllustration() {
    val colors = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            TagPill(Icons.AutoMirrored.Outlined.Label, barWidth = 22.dp)
            TagPill(Icons.AutoMirrored.Outlined.Label, barWidth = 18.dp)
            TagPill(Icons.Filled.Remove, container = colors.errorContainer, content = colors.onErrorContainer, barWidth = 18.dp)
            IconBadge(Icons.Outlined.FilterList, size = 28.dp, container = colors.surfaceContainerHighest, content = colors.primary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(4) { MediaTile(tone = it) }
        }
    }
}

/** Three phones, each showing one gesture icon. */
@Composable
private fun GesturesIllustration(icons: List<ImageVector>) {
    val pulse = loopFraction("gestures", moveMillis = 700, restMillis = 500)
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        icons.forEachIndexed { index, icon ->
            PhoneFrame {
                IconBadge(
                    icon,
                    size = 36.dp + 4.dp * if (index % 2 == 0) pulse else 1f - pulse,
                    container = MaterialTheme.colorScheme.primaryContainer,
                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

/** A grid where a run of tiles gets selected one after another, as a drag would do. */
@Composable
private fun RangeSelectionIllustration() {
    val progress = loopFraction("rangeSelection", moveMillis = 1600)
    val selectedCount = (progress * 5).toInt().coerceIn(0, 5)
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in 0 until 2) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (col in 0 until 5) {
                    val index = row * 5 + col
                    // the run starts at the second tile, like a long press followed by a drag
                    val isSelected = index in 1..selectedCount
                    Box(
                        Modifier.then(
                            if (isSelected) Modifier.border(2.dp, colors.primary, TileShape) else Modifier
                        )
                    ) {
                        MediaTile(tone = index)
                        if (isSelected) {
                            CornerMark(
                                Icons.Filled.Check,
                                colors.primary,
                                colors.onPrimary,
                                Modifier.align(Alignment.TopEnd).offset(4.dp, (-4).dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** An incoming photo meets one with the same name; the three answers as icons. */
@Composable
private fun MoveConflictIllustration() {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            MediaTile(tone = 1)
            Spacer(Modifier.height(4.dp))
            Box(Modifier.size(width = 30.dp, height = 6.dp).background(colors.onSurfaceVariant.copy(alpha = 0.5f), CircleShape))
        }
        Spacer(Modifier.width(8.dp))
        FlowArrow(length = 24.dp)
        Spacer(Modifier.width(8.dp))
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Folder, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(84.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.offset(y = 6.dp)) {
                MediaTile(tone = 0, size = 30.dp)
                Spacer(Modifier.height(3.dp))
                Box(Modifier.size(width = 30.dp, height = 5.dp).background(colors.onSecondary.copy(alpha = 0.7f), CircleShape))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TagPill(Icons.Outlined.ContentCopy, container = colors.primaryContainer, content = colors.onPrimaryContainer, barWidth = 26.dp)
            TagPill(Icons.Outlined.SwapHoriz, container = colors.errorContainer, content = colors.onErrorContainer, barWidth = 20.dp)
            TagPill(Icons.Outlined.SkipNext, container = colors.surfaceContainerHighest, content = colors.onSurfaceVariant, barWidth = 14.dp)
        }
    }
}

/** Tags flow into a new locked backup file stacked on the older ones. */
@Composable
private fun TagBackupIllustration() {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TagPill(Icons.AutoMirrored.Outlined.Label, barWidth = 24.dp)
            TagPill(Icons.Filled.Folder, container = colors.primaryContainer, content = colors.onPrimaryContainer, barWidth = 18.dp)
            TagPill(Icons.AutoMirrored.Outlined.Label, barWidth = 30.dp)
        }
        Spacer(Modifier.width(12.dp))
        FlowArrow()
        Spacer(Modifier.width(12.dp))
        Box {
            DocumentSheet(Modifier.offset(x = 16.dp, y = (-12).dp).alpha(0.45f))
            DocumentSheet(Modifier.offset(x = 8.dp, y = (-6).dp).alpha(0.7f))
            DocumentSheet()
            CornerMark(
                Icons.Outlined.Lock,
                colors.tertiary,
                colors.onTertiary,
                Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp).size(24.dp),
            )
        }
    }
}

/** The lock on a phone, the blank app-switcher card of the privacy screen, and no network. */
@Composable
private fun AppLockIllustration() {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
        PhoneFrame { IconBadge(Icons.Filled.Fingerprint, size = 40.dp) }
        // an app-switcher card with nothing visible on it
        Box(
            modifier = Modifier
                .size(width = 60.dp, height = 92.dp)
                .background(colors.surfaceContainerHighest, RoundedCornerShape(12.dp))
                .border(1.5.dp, colors.outlineVariant, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.VisibilityOff, contentDescription = null, tint = colors.onSurfaceVariant)
        }
        IconBadge(Icons.Outlined.WifiOff, size = 52.dp, container = colors.tertiaryContainer, content = colors.onTertiaryContainer)
    }
}

/** A dot folder: other galleries skip it, Keepsake shows it. */
@Composable
private fun DotFolderIllustration() {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Folder, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(56.dp))
            Text(
                stringResource(R.string.help_illustration_dot_folder),
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurface,
            )
        }
        Spacer(Modifier.width(14.dp))
        FlowArrow(length = 24.dp)
        Spacer(Modifier.width(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Outlined.PhotoLibrary, size = 44.dp, container = colors.surfaceContainerHighest, content = colors.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                CornerMark(Icons.Outlined.VisibilityOff, colors.inverseSurface, colors.inverseOnSurface, Modifier.size(24.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(colors.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    // the adaptive foreground has wide empty margins, so it is drawn larger than its box
                    Image(
                        painterResource(R.mipmap.ic_launcher_foreground),
                        contentDescription = null,
                        modifier = Modifier.requiredSize(64.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                CornerMark(Icons.Filled.Check, colors.primary, colors.onPrimary, Modifier.size(24.dp))
            }
        }
    }
}
