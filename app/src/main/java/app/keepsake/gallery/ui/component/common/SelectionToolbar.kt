package app.keepsake.gallery.ui.component.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarExitDirection
import androidx.compose.material3.FloatingToolbarScrollBehavior
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.common.dropdown_menus.CompactDropdownMenuItem
import app.keepsake.gallery.utils.AppConstants
import androidx.compose.runtime.LaunchedEffect

/**
 * Project: Keepsake
 * File: SelectionToolbar
 *
 * One action of the [SelectionToolbar]: an icon button (or, in the overflow, a text row).
 */
data class SelectionToolbarAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

/**
 * Scroll behavior for [SelectionToolbar]: the toolbar slides off the bottom while the content
 * scrolls down and returns on scroll up. Attach it to the scrolling content with
 * `Modifier.nestedScroll(behavior)`. Only finger scrolls reach it: drag-to-select and the
 * fast-scroll thumb consume their pointer events and scroll programmatically, so the toolbar
 * stays put during both.
 */
@Composable
fun rememberSelectionToolbarScrollBehavior(): FloatingToolbarScrollBehavior =
    FloatingToolbarDefaults.exitAlwaysScrollBehavior(FloatingToolbarExitDirection.Bottom)

/**
 * Floating toolbar shown only while a selection is active, sitting above the bottom nav.
 * [playSelected] takes the FAB slot, [playAll] and [actions] are icon buttons next to it, and
 * [overflowActions] (rarer ones) go into a compact dropdown. Pass it in a Scaffold's
 * floatingActionButton slot with FabPosition.Center.
 */
@Composable
fun SelectionToolbar(
    visible: Boolean,
    scrollBehavior: FloatingToolbarScrollBehavior,
    actions: List<SelectionToolbarAction>,
    modifier: Modifier = Modifier,
    playSelected: SelectionToolbarAction? = null,
    playAll: SelectionToolbarAction? = null,
    overflowActions: List<SelectionToolbarAction> = emptyList(),
) {
    // the scroll behavior keeps hiding state from scrolling done before the selection started,
    // which left the toolbar off-screen until the next scroll up; show it fully on every new selection
    LaunchedEffect(visible) {
        if (visible) scrollBehavior.state.offset = 0f
    }
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier.padding(bottom = AppConstants.FAB_BOTTOM_PADDING_FROM_NAV),
    ) {
        val content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
            playAll?.let { ToolbarIconButton(it) }
            actions.forEach { ToolbarIconButton(it) }
            if (overflowActions.isNotEmpty()) {
                var menuOpen by remember { mutableStateOf(false) }
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more_options))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    overflowActions.forEach { action ->
                        CompactDropdownMenuItem(
                            text = { Text(action.label) },
                            onClick = {
                                menuOpen = false
                                action.onClick()
                            }
                        )
                    }
                }
            }
        }
        if (playSelected != null) {
            HorizontalFloatingToolbar(
                expanded = true,
                floatingActionButton = {
                    FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = playSelected.onClick) {
                        Icon(playSelected.icon, contentDescription = playSelected.label)
                    }
                },
                colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                scrollBehavior = scrollBehavior,
                content = content,
            )
        } else {
            HorizontalFloatingToolbar(
                expanded = true,
                colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                scrollBehavior = scrollBehavior,
                content = content,
            )
        }
    }
}

@Composable
private fun ToolbarIconButton(action: SelectionToolbarAction) {
    IconButton(onClick = action.onClick) {
        Icon(action.icon, contentDescription = action.label)
    }
}
