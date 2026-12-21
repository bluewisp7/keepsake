package app.keepsake.gallery.ui.component.settings

import android.content.Context
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.documentfile.provider.DocumentFile
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.common.GroupedChevron
import app.keepsake.gallery.ui.component.common.GroupedDivider
import app.keepsake.gallery.ui.component.common.GroupedRow
import app.keepsake.gallery.ui.component.common.GroupedSection

/**
 * Project: Keepsake
 * File: BackupSection
 *
 * Two Settings sections: the library (scan folder and rebuild) and tag backup (folder, back up,
 * restore).
 * Extracted from SettingsScreen (IMPROVEMENTS.md #6 — oversized screen files).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun LibrarySection(
    scanFolderPath: String?,
    onSelectScanFolder: () -> Unit,
    isRebuilding: Boolean,
    onRebuildDatabase: () -> Unit,
) {
    val context = LocalContext.current

    GroupedSection(header = stringResource(R.string.settings_section_library)) {
        // Select scan folder path
        GroupedRow(
            title = stringResource(R.string.scan_folder),
            supportingText = scanFolderPath?.let { formatBackupDirectoryUri(context, it) }
                ?: stringResource(R.string.not_set),
            icon = Icons.Default.Folder,
            onClick = onSelectScanFolder,
            trailing = { GroupedChevron() },
        )
        GroupedDivider()

        // Database rebuild
        GroupedRow(
            title = stringResource(R.string.rebuild_database),
            supportingText = if (isRebuilding) stringResource(R.string.rebuilding_library)
                else stringResource(R.string.database_rebuild_description),
            icon = Icons.Default.Build,
            onClick = onRebuildDatabase,
            trailing = { GroupedChevron() },
        )
    }
}

/** Everything about tag backups: where they go, making one, and restoring one. */
@Composable
fun TagBackupSection(
    backupDirectory: String?,
    onSelectBackupDirectory: () -> Unit,
    onInitiateBackup: () -> Unit,
    onInitiateRestore: () -> Unit,
) {
    val context = LocalContext.current

    GroupedSection(header = stringResource(R.string.settings_section_tag_backup)) {
        // Select backup directory
        GroupedRow(
            title = stringResource(R.string.backup_folder),
            supportingText = backupDirectory?.let { formatBackupDirectoryUri(context, it) } ?: stringResource(R.string.not_set),
            icon = Icons.Default.Folder,
            onClick = onSelectBackupDirectory,
            trailing = { GroupedChevron() },
        )
        GroupedDivider()

        // Trigger backup
        GroupedRow(
            title = stringResource(R.string.backup_tags),
            supportingText = stringResource(R.string.backup_tags_desc),
            icon = Icons.Default.Save,
            onClick = onInitiateBackup,
            trailing = { GroupedChevron() },
        )
        GroupedDivider()

        // Trigger restore
        GroupedRow(
            title = stringResource(R.string.restore_tags),
            supportingText = stringResource(R.string.restore_tags_desc),
            icon = Icons.Default.Restore,
            onClick = onInitiateRestore,
            trailing = { GroupedChevron() },
        )
    }
}

/**
 * Formats a backup directory URI for display
 */
private fun formatBackupDirectoryUri(context: Context, uriString: String): String {
    return try {
        val uri = Uri.parse(uriString)
        val documentFile = DocumentFile.fromTreeUri(context, uri)
        documentFile?.name ?: uriString
    } catch (e: Exception) {
        uriString
    }
}
