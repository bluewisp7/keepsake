package app.keepsake.gallery.ui.component.common.dropdown_menus

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuItemColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.utils.AppConstants

/**
 * Project: Keepsake
 * File: CompactDropdownMenuItem
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * Use this instead of material3 DropdownMenuItem for every dropdown/suggestion menu.
 */
@Composable
fun CompactDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: MenuItemColors = MenuDefaults.itemColors(),
) {
    // material3 DropdownMenuItem hard-codes a 48dp min height inside its own modifier chain
    // that an outer heightIn cannot undercut, so the row is built here instead
    Row(
        modifier = modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .fillMaxWidth()
            .widthIn(min = 112.dp, max = 280.dp)
            .heightIn(min = AppConstants.DROPDOWN_ITEM_MIN_HEIGHT)
            .padding(
                horizontal = AppConstants.DROPDOWN_ITEM_HORIZONTAL_PADDING,
                vertical = AppConstants.DROPDOWN_ITEM_VERTICAL_PADDING
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(
                LocalContentColor provides
                    if (enabled) colors.leadingIconColor else colors.disabledLeadingIconColor
            ) {
                Box(modifier = Modifier.padding(end = 8.dp)) { leadingIcon() }
            }
        }
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) colors.textColor else colors.disabledTextColor,
            LocalTextStyle provides MaterialTheme.typography.labelLarge
        ) {
            Box(modifier = Modifier.weight(1f, fill = false)) { text() }
        }
        if (trailingIcon != null) {
            CompositionLocalProvider(
                LocalContentColor provides
                    if (enabled) colors.trailingIconColor else colors.disabledTrailingIconColor
            ) {
                Box(modifier = Modifier.padding(start = 8.dp)) { trailingIcon() }
            }
        }
    }
}
