package app.keepsake.gallery.ui.component.encrypted.access

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.R
import app.keepsake.gallery.data.encrypted.EncryptedFolderAccess
import app.keepsake.gallery.data.encrypted.EncryptedFolderResult
import app.keepsake.gallery.data.encrypted.EncryptedFolderState
import app.keepsake.gallery.data.encrypted.FingerprintPrompt
import app.keepsake.gallery.data.encrypted.FingerprintUnlock
import app.keepsake.gallery.data.encrypted.RecoveryKeyToConfirm
import app.keepsake.gallery.data.repository.LibraryFiles
import app.keepsake.gallery.utils.AppStrings
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Arrays
import javax.crypto.Cipher
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the screens show besides the folders' state. [problem] is the last result that was not a
 * success, [notice] a sentence about the fingerprint.
 */
data class EncryptedAccessForm(
    val isWorking: Boolean = false,
    val problem: EncryptedFolderResult? = null,
    val notice: String? = null,
    /** Until a password may be tried again. */
    val waitSeconds: Long = 0,
    val isFingerprintSupported: Boolean = false,
    val isFingerprintOn: Boolean = false
)

/**
 * Project: Keepsake
 * File: EncryptedFoldersAccessViewModel
 *
 * Connects the gate and the settings of the encrypted folders to [EncryptedFolderAccess] and
 * [FingerprintUnlock]. Holds no password: every CharArray goes straight on and is wiped there.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@HiltViewModel
class EncryptedFoldersAccessViewModel @Inject constructor(
    private val access: EncryptedFolderAccess,
    private val fingerprint: FingerprintUnlock,
    private val libraryFiles: LibraryFiles,
    private val strings: AppStrings
) : ViewModel() {

    val state: StateFlow<EncryptedFolderState> = access.state
    val recoveryKeyToConfirm: StateFlow<RecoveryKeyToConfirm?> = access.recoveryKeyToConfirm
    val needsNewPassword: StateFlow<Boolean> = access.needsNewPassword

    private val _form = MutableStateFlow(EncryptedAccessForm())
    val form: StateFlow<EncryptedAccessForm> = _form.asStateFlow()

    /** Whether the lists show encrypted files while these are open; null until it is read. */
    val showsEncrypted: StateFlow<Boolean?> =
        libraryFiles.showsEncrypted.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setShowsEncrypted(isShown: Boolean) {
        viewModelScope.launch { libraryFiles.setShowsEncrypted(isShown) }
    }

    private var countdown: Job? = null

    init {
        viewModelScope.launch { access.state.collect { updateFingerprint() } }
    }

    fun refresh() {
        viewModelScope.launch {
            access.refresh()
            updateFingerprint()
            countDown()
        }
    }

    fun clearProblem() = _form.update { it.copy(problem = null, notice = null) }

    fun setUp(password: CharArray) = work(password) { access.setUp(password) }

    fun confirmRecoveryKey(typedGroups: List<CharArray>) =
        work(*typedGroups.toTypedArray()) { access.confirmRecoveryKey(typedGroups) }

    fun cancelRecoveryKey() {
        clearProblem()
        viewModelScope.launch { access.cancelRecoveryKey() }
    }

    fun unlock(password: CharArray) = work(password) { access.unlock(password) }

    fun unlockWithRecoveryKey(recoveryKey: CharArray) =
        work(recoveryKey) { access.unlockWithRecoveryKey(recoveryKey) }

    fun setNewPassword(password: CharArray) = work(password) { access.setNewPassword(password) }

    fun cancelNewPassword() {
        clearProblem()
        access.cancelNewPassword()
    }

    fun changePassword(currentPassword: CharArray, newPassword: CharArray, onDone: () -> Unit) =
        work(currentPassword, newPassword, onDone = onDone) { access.changePassword(currentPassword, newPassword) }

    fun replaceRecoveryKey(password: CharArray, onDone: () -> Unit) =
        work(password, onDone = onDone) { access.replaceRecoveryKey(password) }

    fun lockNow() = access.lockNow()

    fun turnOffFingerprint() {
        clearProblem()
        viewModelScope.launch {
            fingerprint.turnOff()
            updateFingerprint()
        }
    }

    /** Runs in the caller's scope, so the prompt closes with the screen that showed it. */
    suspend fun turnOnFingerprint(activity: FragmentActivity) {
        clearProblem()
        val cipher = fingerprint.beginTurningOn()
        val accepted = cipher?.let {
            acceptedByFingerprint(activity, it, strings.get(R.string.encrypted_fingerprint_prompt_on))
        }
        viewModelScope.launch {
            val isOn = accepted != null && fingerprint.finishTurningOn(accepted)
            if (!isOn) fingerprint.turnOff()
            // closing the prompt is no failure worth a message
            if (cipher == null || (accepted != null && !isOn)) {
                showNotice(strings.get(R.string.encrypted_error_fingerprint_not_on))
            }
            updateFingerprint()
        }
    }

    /** Runs in the caller's scope, like [turnOnFingerprint]. */
    suspend fun unlockWithFingerprint(activity: FragmentActivity) {
        clearProblem()
        val cipher = fingerprint.beginUnlock()
        if (cipher == null) {
            showNotice(strings.get(R.string.encrypted_error_fingerprint))
            updateFingerprint()
            return
        }
        val accepted = acceptedByFingerprint(activity, cipher, strings.get(R.string.encrypted_unlock_title)) ?: return
        work { fingerprint.finishUnlock(accepted) }
    }

    private suspend fun acceptedByFingerprint(activity: FragmentActivity, cipher: Cipher, subtitle: String): Cipher? {
        access.onPromptShown()
        val answer = try {
            FingerprintPrompt.show(
                activity,
                cipher,
                title = strings.get(R.string.encrypted_folders),
                subtitle = subtitle,
                cancelLabel = strings.get(R.string.cancel)
            )
        } finally {
            access.onPromptClosed()
        }
        return when (answer) {
            is FingerprintPrompt.Answer.Accepted -> answer.cipher
            is FingerprintPrompt.Answer.Refused -> {
                answer.message?.let(::showNotice)
                null
            }
        }
    }

    private fun showNotice(text: String) = _form.update { it.copy(notice = text) }

    private suspend fun updateFingerprint() {
        val isSupported = fingerprint.isSupported()
        val isOn = isSupported && fingerprint.isOn()
        _form.update { it.copy(isFingerprintSupported = isSupported, isFingerprintOn = isOn) }
    }

    private fun work(
        vararg secrets: CharArray,
        onDone: () -> Unit = {},
        block: suspend () -> EncryptedFolderResult
    ) {
        if (_form.value.isWorking) {
            secrets.forEach { Arrays.fill(it, '\u0000') }
            return
        }
        _form.update { it.copy(isWorking = true, problem = null, notice = null) }
        viewModelScope.launch {
            var result: EncryptedFolderResult? = null
            try {
                result = block()
            } finally {
                _form.update { it.copy(isWorking = false, problem = result.takeIf { it != EncryptedFolderResult.Done }) }
            }
            if (result == EncryptedFolderResult.Done) onDone()
            updateFingerprint()
            countDown()
        }
    }

    private fun countDown() {
        countdown?.cancel()
        countdown = viewModelScope.launch {
            do {
                val waitMs = access.remainingWaitMs()
                _form.update { it.copy(waitSeconds = (waitMs + 999) / 1000) }
                delay(minOf(waitMs, 1000))
            } while (waitMs > 0)
        }
    }
}
