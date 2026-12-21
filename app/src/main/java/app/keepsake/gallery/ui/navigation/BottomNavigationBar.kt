package app.keepsake.gallery.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import app.keepsake.gallery.utils.AppConstants
import androidx.navigation.compose.currentBackStackEntryAsState
import app.keepsake.gallery.ui.component.common.BAR_ALPHA
import app.keepsake.gallery.ui.component.common.HAIRLINE

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Composable
fun BottomNavigationBar(navController: NavController, items: List<BottomNavItem>) {
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route

    fun isSelected(item: BottomNavItem): Boolean {
        // Tags route matches both "screen_tags" and "screen_tags?initialTag=..."
        return if (item.route == Screen.Tags.baseRoute) {
            currentRoute == Screen.Tags.baseRoute || currentRoute?.startsWith(Screen.Tags.baseRoute) == true
        } else {
            currentRoute == item.route
        }
    }

    // Translucent background (no blur) with a hairline on top, no selection pill
    // Icons only, no text labels: a deliberate design choice, not an omission. Screen readers speak the name
    Column {
        HorizontalDivider(thickness = HAIRLINE, color = MaterialTheme.colorScheme.outlineVariant)
        // a plain row instead of Material's NavigationBar, whose 80 dp is meant for icons with labels
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background.copy(alpha = BAR_ALPHA))
                .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                .height(AppConstants.BOTTOM_NAV_BAR_HEIGHT)
                .selectableGroup()
        ) {
            items.forEach { item ->
                val selected = isSelected(item)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            interactionSource = null,
                            indication = ripple(bounded = false, radius = 32.dp),
                            onClick = {
                                navController.navigate(item.route) {
                                    launchSingleTop = true
                                    restoreState = true
                                    popUpTo(navController.graph.startDestinationId) {
                                        saveState = true
                                    }
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (selected) item.selectedIcon else item.icon,
                        contentDescription = stringResource(item.nameRes),
                        tint = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}


data class BottomNavItem(
    val route: String,
    @param:StringRes val nameRes: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector
)
