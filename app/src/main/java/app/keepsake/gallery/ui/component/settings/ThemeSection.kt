package app.keepsake.gallery.ui.component.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.FileOpenUtils
import app.keepsake.gallery.ui.component.common.GroupedDivider
import app.keepsake.gallery.ui.component.common.GroupedRow
import app.keepsake.gallery.ui.component.common.GroupedSection
import app.keepsake.gallery.ui.component.common.GroupedValueChevron

/**
 * Project: Keepsake
 * File: ThemeSection
 *
 * Theme picker plus preferred apps for opening images, videos, and audio.
 * Extracted from SettingsScreen (IMPROVEMENTS.md #6 — oversized screen files).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun ThemeSection(
    themePreference: String,
    onThemeClick: () -> Unit,
    preferredImageApp: String?,
    onPreferredImageAppClick: () -> Unit,
    preferredVideoApp: String?,
    onPreferredVideoAppClick: () -> Unit,
    preferredAudioApp: String?,
    onPreferredAudioAppClick: () -> Unit,
) {
    val context = LocalContext.current
    val systemDefault = stringResource(R.string.system_default)

    GroupedSection(header = stringResource(R.string.settings_section_appearance)) {
        // Theme selection
        GroupedRow(
            title = stringResource(R.string.theme),
            icon = KeepsakeIcons.Theme,
            onClick = onThemeClick,
            trailing = { GroupedValueChevron(getThemeLabel(themePreference)) },
        )
        GroupedDivider()

        // Preferred app for images
        GroupedRow(
            title = stringResource(R.string.preferred_app_images),
            icon = KeepsakeIcons.Photo,
            onClick = onPreferredImageAppClick,
            trailing = {
                GroupedValueChevron(preferredImageApp?.let { FileOpenUtils.getAppLabel(context, it) } ?: systemDefault)
            },
        )
        GroupedDivider()

        // Preferred app for videos
        GroupedRow(
            title = stringResource(R.string.preferred_app_videos),
            icon = KeepsakeIcons.Video,
            onClick = onPreferredVideoAppClick,
            trailing = {
                GroupedValueChevron(preferredVideoApp?.let { FileOpenUtils.getAppLabel(context, it) } ?: systemDefault)
            },
        )
        GroupedDivider()

        // Preferred app for audio
        GroupedRow(
            title = stringResource(R.string.preferred_app_audio),
            icon = KeepsakeIcons.Audio,
            onClick = onPreferredAudioAppClick,
            trailing = {
                GroupedValueChevron(preferredAudioApp?.let { FileOpenUtils.getAppLabel(context, it) } ?: systemDefault)
            },
        )
    }
}

@Composable
fun getThemeLabel(theme: String): String {
    return when (theme) {
        AppConstants.THEME_LIGHT -> stringResource(R.string.light_theme)
        AppConstants.THEME_DARK -> stringResource(R.string.dark_theme)
        else -> stringResource(R.string.system_default)
    }
}
