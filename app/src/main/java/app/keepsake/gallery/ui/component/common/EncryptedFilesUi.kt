package app.keepsake.gallery.ui.component.common

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.encrypted.EncryptedFolderAccess
import app.keepsake.gallery.data.encrypted.EncryptedFolderIdleLock
import app.keepsake.gallery.ui.component.common.dialogs.ConfirmationDialog
import app.keepsake.gallery.ui.component.viewer.rememberEncryptedFolderSession
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import app.keepsake.gallery.utils.FileOpenUtils
import app.keepsake.gallery.utils.actualMimeType
import app.keepsake.gallery.utils.isEncrypted
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNot

/**
 * Project: Keepsake
 * File: EncryptedFilesUi
 *
 * What the file screens share for the encrypted files among theirs (see LibraryFiles): the lock mark
 * on a thumbnail, the lock button in the top bar, and what happens on locking.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** Lock mark in the bottom-left corner; the video mark has the other bottom corner, the selection circle the top. */
@Composable
fun BoxScope.EncryptedBadge() {
    Icon(
        imageVector = KeepsakeIcons.Lock,
        contentDescription = stringResource(R.string.encrypted_mark),
        tint = Color.White,
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(4.dp)
            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
            .padding(3.dp)
            .size(14.dp)
    )
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface EncryptedFolderAccessEntryPoint {
    fun encryptedFolderAccess(): EncryptedFolderAccess
    fun encryptedFolderIdleLock(): EncryptedFolderIdleLock
}

/** While [isPlaying], an untouched screen doesn't lock the encrypted folders: someone is watching. */
@Composable
fun HoldEncryptedIdleLock(isPlaying: Boolean) {
    val applicationContext = LocalContext.current.applicationContext
    DisposableEffect(applicationContext, isPlaying) {
        val release = if (!isPlaying) null else EntryPointAccessors
            .fromApplication(applicationContext, EncryptedFolderAccessEntryPoint::class.java)
            .encryptedFolderIdleLock()
            .hold()
        onDispose { release?.invoke() }
    }
}

/** Locks the encrypted folders; there only while they are open. Unlocking stays in the Menu. */
@Composable
fun LockEncryptedButton() {
    val isOpen by rememberEncryptedFolderSession().isOpen.collectAsState()
    if (!isOpen) return
    val applicationContext = LocalContext.current.applicationContext
    val access = remember(applicationContext) {
        EntryPointAccessors
            .fromApplication(applicationContext, EncryptedFolderAccessEntryPoint::class.java)
            .encryptedFolderAccess()
    }
    IconButton(onClick = access::lockNow) {
        Icon(KeepsakeIcons.Lock, contentDescription = stringResource(R.string.encrypted_lock))
    }
}

/** Runs [onLocked] when the encrypted folders lock: for dialogs, which could name files that are locked now. */
@Composable
fun OnEncryptedFoldersLocked(onLocked: () -> Unit) {
    val session = rememberEncryptedFolderSession()
    val currentOnLocked by rememberUpdatedState(onLocked)
    LaunchedEffect(session) {
        session.isOpen.drop(1).filterNot { it }.collect { currentOnLocked() }
    }
}

@Composable
fun MoveBackToLibraryDialog(fileCount: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmationDialog(
        title = stringResource(R.string.encrypted_move_back),
        message = pluralStringResource(R.plurals.encrypted_move_back_message, fileCount, fileCount),
        confirmLabel = stringResource(R.string.encrypted_move_back_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}

/** Opens a file the viewer can't show in another app, or says why an encrypted one can't be opened. */
fun openOutsideViewer(context: Context, file: FileEntity) {
    if (file.isEncrypted) Toast.makeText(context, R.string.encrypted_no_viewer, Toast.LENGTH_LONG).show()
    else FileOpenUtils.openExternally(context, file.uri, file.actualMimeType)
}
