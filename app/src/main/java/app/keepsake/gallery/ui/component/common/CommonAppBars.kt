package app.keepsake.gallery.ui.component.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import app.keepsake.gallery.R
import androidx.compose.ui.unit.dp

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

enum class AppBarStyle { Small, MediumFlexible }

/** A touch shorter than material3's 64dp default; the default felt too tall. */
private val COMPACT_BAR_HEIGHT = 56.dp

/** Bar background opacity and hairline thickness, shared with the bottom navigation bar. */
internal const val BAR_ALPHA = 0.94f
internal val HAIRLINE = 0.5.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeepsakeTopAppBar(
    title: String,
    onBackClick: (() -> Unit)?,
    actions: @Composable (RowScope.() -> Unit),
    style: AppBarStyle = AppBarStyle.Small,
    scrollBehavior: TopAppBarScrollBehavior? = null
) {
    // Translucent background (no blur), black/white title, accent-tinted icons
    val barColor = MaterialTheme.colorScheme.background.copy(alpha = BAR_ALPHA)
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = barColor,
        scrolledContainerColor = barColor,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        navigationIconContentColor = MaterialTheme.colorScheme.primary,
        actionIconContentColor = MaterialTheme.colorScheme.primary
    )
    val titleContent: @Composable () -> Unit = {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    val navigationIcon: @Composable () -> Unit = {
        if (onBackClick != null) {
            IconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back)
                )
            }
        }
    }
    Column {
        when (style) {
            AppBarStyle.Small -> TopAppBar(
                title = titleContent,
                navigationIcon = navigationIcon,
                actions = actions,
                colors = colors,
                scrollBehavior = scrollBehavior,
                expandedHeight = COMPACT_BAR_HEIGHT
            )
            AppBarStyle.MediumFlexible -> MediumFlexibleTopAppBar(
                title = titleContent,
                navigationIcon = navigationIcon,
                actions = actions,
                colors = colors,
                scrollBehavior = scrollBehavior,
                collapsedHeight = COMPACT_BAR_HEIGHT
            )
        }
        HorizontalDivider(thickness = HAIRLINE, color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBarWithOptionalBackButton(
    title: String,
    onBackClick: (() -> Unit)? = null,
    actions: @Composable (RowScope.() -> Unit) = {},
    style: AppBarStyle = AppBarStyle.Small,
    scrollBehavior: TopAppBarScrollBehavior? = null
) {
    KeepsakeTopAppBar(title, onBackClick, actions, style, scrollBehavior)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBarWithoutActions(
    title: String,
    style: AppBarStyle = AppBarStyle.Small,
    scrollBehavior: TopAppBarScrollBehavior? = null
) {
    KeepsakeTopAppBar(title, null, {}, style, scrollBehavior)
}
