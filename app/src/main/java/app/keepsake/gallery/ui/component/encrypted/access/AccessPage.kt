package app.keepsake.gallery.ui.component.encrypted.access

import android.text.format.DateUtils
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.encrypted.EncryptedFolderResult
import app.keepsake.gallery.data.encrypted.EncryptedKeyFile
import app.keepsake.gallery.ui.component.common.AppBarWithOptionalBackButton
import app.keepsake.gallery.utils.AppConstants

/**
 * Project: Keepsake
 * File: AccessPage
 *
 * The parts every screen in front of the encrypted folders is made of, in the look of the first-run
 * screen: a top bar, one scrolling column that stays above the keyboard, a header and cards.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
internal fun AccessPage(onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ResizeForKeyboard()
    Scaffold(
        topBar = {
            AppBarWithOptionalBackButton(title = stringResource(R.string.encrypted_folders), onBackClick = onBack)
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .padding(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                content = content
            )
        }
    }
}

// left to itself the system slides the whole window up, on top of the space imePadding makes
@Composable
private fun ResizeForKeyboard() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val before = window.attributes.softInputMode
        @Suppress("DEPRECATION")
        val resize = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        window.setSoftInputMode((before and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or resize)
        onDispose { window.setSoftInputMode(before) }
    }
}

@Composable
internal fun AccessHeader(icon: ImageVector, title: String, body: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(bottom = 4.dp)
                .size(64.dp)
                .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(30.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun AccessCard(
    icon: ImageVector,
    text: String,
    title: String? = null,
    containerColor: Color = MaterialTheme.colorScheme.tertiaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onTertiaryContainer,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = contentColor)
    ) {
        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(imageVector = icon, contentDescription = null)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (title != null) Text(text = title, style = MaterialTheme.typography.titleSmall)
                Text(text = text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** The main action. While it runs, which takes a second on purpose, the button says so. */
@Composable
internal fun AccessButton(text: String, enabled: Boolean, isWorking: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled && !isWorking, modifier = Modifier.fillMaxWidth()) {
        if (isWorking) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.encrypted_working), modifier = Modifier.padding(start = 8.dp))
        } else {
            Text(text)
        }
    }
}

/** What to say about the last attempt, or null when there is nothing to say. */
@Composable
internal fun EncryptedAccessForm.problemText(): String? {
    if (waitSeconds > 0 && (problem == null || problem.isAboutPassword())) {
        return stringResource(R.string.encrypted_error_wait, DateUtils.formatElapsedTime(waitSeconds))
    }
    return when (problem) {
        null, EncryptedFolderResult.Done -> notice
        is EncryptedFolderResult.WrongPassword -> stringResource(R.string.encrypted_error_wrong_password)
        // the wait is over
        is EncryptedFolderResult.TryLater -> null
        EncryptedFolderResult.PasswordTooShort ->
            stringResource(R.string.encrypted_strength_too_short, EncryptedKeyFile.MIN_PASSWORD_LENGTH)
        EncryptedFolderResult.WrongRecoveryKey -> stringResource(R.string.encrypted_error_wrong_recovery_key)
        EncryptedFolderResult.MistypedRecoveryKey -> stringResource(R.string.encrypted_error_mistyped_recovery_key)
        EncryptedFolderResult.WrongGroups -> stringResource(R.string.encrypted_error_wrong_groups)
        EncryptedFolderResult.AlreadySetUp -> stringResource(R.string.encrypted_error_already_set_up)
        EncryptedFolderResult.KeyFileMissing -> stringResource(R.string.encrypted_error_key_missing)
        EncryptedFolderResult.NewerVersion -> stringResource(R.string.encrypted_error_newer_version)
        EncryptedFolderResult.Interrupted -> stringResource(R.string.encrypted_error_interrupted)
        EncryptedFolderResult.Unavailable -> stringResource(R.string.encrypted_unavailable_title)
        EncryptedFolderResult.Failed -> stringResource(R.string.encrypted_error_failed)
    }
}

private fun EncryptedFolderResult.isAboutPassword(): Boolean =
    this is EncryptedFolderResult.WrongPassword || this is EncryptedFolderResult.TryLater
