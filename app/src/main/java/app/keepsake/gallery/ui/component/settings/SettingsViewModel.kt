package app.keepsake.gallery.ui.component.settings

import app.keepsake.gallery.R
import androidx.annotation.StringRes
import android.app.Application
import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.data.backup.BackupPinStore
import app.keepsake.gallery.data.backup.TagBackupEntry
import app.keepsake.gallery.data.backup.TagBackupException
import app.keepsake.gallery.data.backup.TagBackupRepository
import app.keepsake.gallery.data.security.AuthRepository
import app.keepsake.gallery.data.security.biometric.LockTimeout
import app.keepsake.gallery.data.security.pin.PinManager
import app.keepsake.gallery.ui.base.AndroidBaseViewModel
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.AppConstants.THEME_DARK
import app.keepsake.gallery.utils.AppConstants.THEME_LIGHT
import app.keepsake.gallery.utils.AppLog as Log
import app.keepsake.gallery.utils.UiEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Arrays
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    application: Application,
    private val tagBackupRepository: TagBackupRepository,
    private val backupPinStore: BackupPinStore,
    private val authRepository: AuthRepository
) : AndroidBaseViewModel(application) {

    // For theme
    private val themeKey = stringPreferencesKey(AppConstants.THEME_PREFERENCE)

    private val secureScreenKey = booleanPreferencesKey(AppConstants.SECURE_SCREEN_PREFERENCE)

    // For directory
    private val backupDirKey = stringPreferencesKey("backup_directory")

    // For scan folder path
    private val scanFolderPathKey = stringPreferencesKey(AppConstants.SCAN_FOLDER_PREFERENCE)

    // For biometric auth
    private val _isBiometricEnabled = MutableStateFlow(false)
    val isBiometricEnabled: StateFlow<Boolean> = _isBiometricEnabled

    // For PIN auth
    private val _isPinEnabled = MutableStateFlow(false)
    val isPinEnabled: StateFlow<Boolean> = _isPinEnabled

    enum class PinDialog { SET, CHANGE, DISABLE, SWITCH_TO_BIOMETRIC }

    private val _pinDialog = MutableStateFlow<PinDialog?>(null)
    val pinDialog: StateFlow<PinDialog?> = _pinDialog

    // Expose the chosen directory as a Flow so we can display it
    val backupDirectory: Flow<String?> = dataStore.data
        .map { preferences -> preferences[backupDirKey] }

    // Expose the scan folder path
    val scanFolderPath: Flow<String?> = dataStore.data
        .map { preferences -> preferences[scanFolderPathKey] }

    // Expose theme preference — default to dark unless user has set a different choice
    val themePreference: Flow<String> = dataStore.data
        .map { preferences -> preferences[themeKey] ?: AppConstants.THEME_DARK }

    // privacy screen is opt-in: defaults to off (screenshots allowed) when unset or unreadable
    val isSecureScreenEnabled: Flow<Boolean> = dataStore.data
        .map { preferences -> preferences[secureScreenKey] ?: false }
        .catch { error ->
            Log.e("SettingsViewModel", "Error reading secure screen preference: ${error.message}")
            emit(false)
        }
        .distinctUntilChanged()

    // UiEvents for toasts, snack-bars, etc.
    private val _uiEvent = MutableSharedFlow<UiEvent>()
    val uiEvent: Flow<UiEvent> = _uiEvent

    // null while the dialog is closed
    private val _backupDialog = MutableStateFlow<BackupDialogState?>(null)
    val backupDialog: StateFlow<BackupDialogState?> = _backupDialog

    private val _restoreDialog = MutableStateFlow<RestoreDialogState?>(null)
    val restoreDialog: StateFlow<RestoreDialogState?> = _restoreDialog

    private val _lockTimeout = MutableStateFlow(authRepository.getLockTimeout())
    val lockTimeout: StateFlow<LockTimeout> = _lockTimeout

    fun setLockTimeout(timeout: LockTimeout) {
        authRepository.setLockTimeout(timeout)
        _lockTimeout.value = timeout
    }

    init {
        // Initialize biometric state from repository
        _isBiometricEnabled.value = authRepository.isBiometricEnabled()
        _isPinEnabled.value = authRepository.isPinEnabled()
    }

    /** Opens the backup dialog, pre-filled with the remembered PIN if there is one. */
    fun initiateBackup() {
        viewModelScope.launch {
            if (currentBackupDir() == null) {
                toast(str(R.string.backup_no_folder))
                return@launch
            }
            val savedPin = withContext(Dispatchers.IO) { backupPinStore.load() }
            _backupDialog.value = BackupDialogState(savedPin = savedPin?.let { String(it) })
            savedPin?.let { Arrays.fill(it, '\u0000') }
        }
    }

    fun cancelBackup() {
        if (_backupDialog.value?.isWorking == true) return
        _backupDialog.value = null
    }

    /**
     * Writes a new backup, protected when [pin] is not empty. On success the PIN is
     * remembered when [rememberPin] is ticked and forgotten otherwise.
     */
    fun confirmBackup(pin: String, rememberPin: Boolean) {
        val dialog = _backupDialog.value ?: return
        if (dialog.isWorking) return
        if (pin.isNotEmpty() && !isValidBackupPin(pin)) return
        _backupDialog.value = dialog.copy(isWorking = true)
        viewModelScope.launch {
            val pinChars = pin.takeIf { it.isNotEmpty() }?.toCharArray()
            try {
                tagBackupRepository.backup(currentBackupDir(), pinChars)
                withContext(Dispatchers.IO) {
                    if (rememberPin && pinChars != null) backupPinStore.remember(pinChars) else backupPinStore.forget()
                }
                _backupDialog.value = null
                toast(str(if (pinChars != null) R.string.backup_done_with_pin else R.string.backup_done))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SettingsViewModel", "Backup failed: ${e.javaClass.simpleName}")
                _backupDialog.value = _backupDialog.value?.copy(isWorking = false)
                toast(backupErrorMessage(e))
            } finally {
                pinChars?.let { Arrays.fill(it, '\u0000') }
            }
        }
    }

    /** "Forget the saved PIN" in the backup dialog: deletes it and its key at once. */
    fun forgetSavedBackupPin() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { backupPinStore.forget() }
            _backupDialog.value = _backupDialog.value?.copy(savedPin = null)
            toast(str(R.string.backup_saved_pin_forgotten))
        }
    }

    /** Lists the backups in the folder and asks which one to restore. */
    fun initiateRestore() {
        viewModelScope.launch {
            val backupDir = currentBackupDir()
            if (backupDir == null) {
                toast(str(R.string.backup_no_folder))
                return@launch
            }
            try {
                val backups = tagBackupRepository.listBackups(backupDir)
                if (backups.isEmpty()) {
                    toast(str(R.string.backup_none_found))
                } else {
                    _restoreDialog.value = RestoreDialogState.ChooseBackup(backups)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SettingsViewModel", "Listing backups failed: ${e.javaClass.simpleName}")
                toast(backupErrorMessage(e))
            }
        }
    }

    fun cancelRestore() {
        val dialog = _restoreDialog.value
        if (dialog is RestoreDialogState.ChooseBackup && dialog.isWorking) return
        if (dialog is RestoreDialogState.EnterPin && dialog.isWorking) return
        _restoreDialog.value = null
    }

    /** User confirmed replacing the tags with [backup]; a protected file asks for its PIN first. */
    fun confirmRestore(backup: TagBackupEntry) {
        val dialog = _restoreDialog.value as? RestoreDialogState.ChooseBackup ?: return
        if (dialog.isWorking) return
        _restoreDialog.value = dialog.copy(isWorking = true)
        viewModelScope.launch {
            try {
                // the file's header decides: a protected file throws PinRequired before anything is read further
                tagBackupRepository.restore(tagBackupRepository.readBackup(backup, pin = null))
                _restoreDialog.value = null
                toast(str(R.string.restore_done))
            } catch (_: TagBackupException.PinRequired) {
                _restoreDialog.value = RestoreDialogState.EnterPin(backup)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SettingsViewModel", "Restore failed: ${e.javaClass.simpleName}")
                _restoreDialog.value = dialog.copy(isWorking = false)
                toast(restoreErrorMessage(e))
            }
        }
    }

    /** The PIN for the protected backup being restored. A wrong PIN changes nothing and asks again. */
    fun submitRestorePin(pin: String) {
        val dialog = _restoreDialog.value as? RestoreDialogState.EnterPin ?: return
        if (dialog.isWorking || pin.isEmpty()) return
        _restoreDialog.value = dialog.copy(isWorking = true, isWrongPin = false)
        viewModelScope.launch {
            val pinChars = pin.toCharArray()
            try {
                val data = tagBackupRepository.readBackup(dialog.backup, pinChars)
                tagBackupRepository.restore(data)
                _restoreDialog.value = null
                toast(str(R.string.restore_done))
            } catch (_: TagBackupException.WrongPin) {
                _restoreDialog.value = dialog.copy(isWorking = false, isWrongPin = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SettingsViewModel", "Restore failed: ${e.javaClass.simpleName}")
                _restoreDialog.value = null
                toast(restoreErrorMessage(e))
            } finally {
                Arrays.fill(pinChars, '\u0000')
            }
        }
    }

    private suspend fun currentBackupDir(): String? = dataStore.data.map { it[backupDirKey] }.firstOrNull()

    private fun backupErrorMessage(e: Exception): String = str(
        when (e) {
            is TagBackupException.NoFolder -> R.string.backup_folder_unreachable
            is TagBackupException.WriteFailed -> R.string.backup_write_failed
            else -> R.string.backup_failed_plain
        }
    )

    // every failure below is raised before the database is touched, or rolled back with it
    private fun restoreErrorMessage(e: Exception): String = str(
        when (e) {
            is TagBackupException.NoFolder -> R.string.backup_folder_unreachable
            is TagBackupException.NotABackup -> R.string.restore_not_a_backup
            is TagBackupException.UnsupportedVersion -> R.string.restore_newer_version
            else -> R.string.restore_failed_unchanged
        }
    )

    /**
     * Toggles biometric authentication on/off
     */
    fun toggleBiometricAuth() {
        // A PIN has to be removed (with its PIN) before fingerprint can take over
        if (_isPinEnabled.value) {
            _pinDialog.value = PinDialog.SWITCH_TO_BIOMETRIC
            return
        }
        val newValue = !_isBiometricEnabled.value
        authRepository.setBiometricEnabled(newValue)
        _isBiometricEnabled.value = newValue
        viewModelScope.launch {
            _uiEvent.emit(UiEvent.ShowToast(
                str(if (newValue) R.string.biometric_unlock_on else R.string.biometric_unlock_off)
            ))
        }
    }

    fun onTogglePin() {
        _pinDialog.value = if (_isPinEnabled.value) PinDialog.DISABLE else PinDialog.SET
    }

    fun onChangePin() {
        _pinDialog.value = PinDialog.CHANGE
    }

    fun dismissPinDialog() {
        _pinDialog.value = null
    }

    /** Sets a new PIN (turning biometric off). Returns false if it could not be saved. */
    fun setPin(newPin: String): Boolean {
        if (!authRepository.setPin(newPin)) return false
        _isBiometricEnabled.value = false
        _isPinEnabled.value = true
        _pinDialog.value = null
        toast(str(R.string.pin_on))
        return true
    }

    /** Returns false if [currentPin] is wrong. */
    fun changePin(currentPin: String, newPin: String): Boolean {
        if (!authRepository.changePin(currentPin, newPin)) return false
        _pinDialog.value = null
        toast(str(R.string.pin_changed))
        return true
    }

    /** Returns false if [currentPin] is wrong. */
    fun disablePin(currentPin: String): Boolean {
        if (!authRepository.disablePin(currentPin)) return false
        _isPinEnabled.value = false
        _pinDialog.value = null
        toast(str(R.string.pin_off))
        return true
    }

    /** Removes the PIN (checking it) and turns fingerprint on. Returns false if the PIN was wrong. */
    fun switchToBiometric(currentPin: String): Boolean {
        if (!authRepository.disablePin(currentPin)) return false
        authRepository.setBiometricEnabled(true)
        _isPinEnabled.value = false
        _isBiometricEnabled.value = true
        _pinDialog.value = null
        toast(str(R.string.biometric_unlock_on))
        return true
    }

    private fun str(@StringRes id: Int, vararg args: Any): String = getApplication<Application>().getString(id, *args)

    private fun toast(message: String) {
        viewModelScope.launch { _uiEvent.emit(UiEvent.ShowToast(message)) }
    }

    fun setSecureScreenEnabled(enabled: Boolean) {
        viewModelScope.launch {
            dataStore.edit { preferences ->
                preferences[secureScreenKey] = enabled
            }
        }
    }

    /**
     * Sets the backup directory in DataStore
     */
    fun setBackupDirectory(uri: Uri?) {
        viewModelScope.launch {
            uri?.let {
                dataStore.edit { preferences ->
                    preferences[backupDirKey] = it.toString()
                }
                _uiEvent.emit(UiEvent.ShowToast(str(R.string.backup_folder_set)))
            }
        }
    }

    /**
     * Sets the scan folder path in DataStore using a URI (similar to backup directory)
     */
    fun setScanFolderPath(uri: Uri?) {
        viewModelScope.launch {
            uri?.let {
                dataStore.edit { preferences ->
                    preferences[scanFolderPathKey] = it.toString()
                }
                _uiEvent.emit(UiEvent.ShowToast(str(R.string.scan_folder_set)))
            } ?: run {
                // Clear the path if null
                dataStore.edit { preferences ->
                    preferences.remove(scanFolderPathKey)
                }
                _uiEvent.emit(UiEvent.ShowToast(str(R.string.scan_folder_cleared)))
            }
        }
    }

    /**
     * Gets the scan folder path, or null if not set
     */
    suspend fun getScanFolderPath(): String? {
        return dataStore.data.map { it[scanFolderPathKey] }.firstOrNull()
    }

    /**
     * Changes theme and triggers a Toast
     */
    fun changeTheme(theme: String) {
        viewModelScope.launch {
            dataStore.edit { preferences ->
                preferences[themeKey] = theme
            }
            Log.d("SettingsViewModel", "Theme changed to: $theme")
            applyTheme(theme)
            _uiEvent.emit(UiEvent.ShowToast(str(R.string.theme_changed)))
        }
    }

    /**
     * Applies the given theme at runtime
     */
    private fun applyTheme(theme: String) {
        when (theme) {
            THEME_LIGHT -> {
                Log.d("SettingsViewModel", "Applying Light Theme")
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            }

            THEME_DARK -> {
                Log.d("SettingsViewModel", "Applying Dark Theme")
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            }

            AppConstants.THEME_SYSTEM_DEFAULT -> {
                Log.d("SettingsViewModel", "Applying System Default Theme")
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
            }
        }
    }
}

/** The backup dialog: [savedPin] pre-fills the PIN fields when one is remembered on this device. */
data class BackupDialogState(val savedPin: String?, val isWorking: Boolean = false)

sealed interface RestoreDialogState {
    /** Pick a backup and confirm replacing the tags. */
    data class ChooseBackup(val backups: List<TagBackupEntry>, val isWorking: Boolean = false) : RestoreDialogState

    /** The chosen backup is protected: ask for its PIN. */
    data class EnterPin(
        val backup: TagBackupEntry,
        val isWorking: Boolean = false,
        val isWrongPin: Boolean = false,
    ) : RestoreDialogState
}

/** Digits only, at least the app PIN's minimum, any length above it. */
fun isValidBackupPin(pin: String): Boolean =
    pin.length >= PinManager.MIN_PIN_LENGTH && pin.all { it in '0'..'9' }
