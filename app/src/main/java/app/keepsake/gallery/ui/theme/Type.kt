package app.keepsake.gallery.ui.theme

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight

private val base = Typography()

/**
 * Base slots stay at the library defaults so no screen reflows. Only the emphasized slots
 * Expressive uses for titles and selected states are set: same size as their base slot,
 * heavier weight, default font family.
 */
val AppTypography = Typography(
    titleLargeEmphasized = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMediumEmphasized = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLargeEmphasized = base.labelLarge.copy(fontWeight = FontWeight.Bold),
    bodyLargeEmphasized = base.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
)
