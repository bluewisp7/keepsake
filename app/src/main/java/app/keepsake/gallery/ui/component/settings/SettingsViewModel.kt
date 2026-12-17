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
import app.keepsake.gallery.data.repository.BackupInfo
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.data.security.AuthRepository
import app.keepsake.gallery.data.security.biometric.LockTimeout
import app.keepsake.gallery.ui.base.AndroidBaseViewModel
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.AppConstants.THEME_DARK
import app.keepsake.gallery.utils.AppConstants.THEME_LIGHT
import app.keepsake.gallery.utils.AppLog as Log
import app.keepsake.gallery.utils.UiEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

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
    private val tagRepository: TagRepository,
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

    // State for dialogs
    private val _showBackupConfirmDialog = MutableStateFlow(false)
    val showBackupConfirmDialog: StateFlow<Boolean> = _showBackupConfirmDialog

    private val _showRestoreConfirmDialog = MutableStateFlow(false)
    val showRestoreConfirmDialog: StateFlow<Boolean> = _showRestoreConfirmDialog

    private val _backupInfo = MutableStateFlow<BackupInfo?>(null)
    val backupInfo: StateFlow<BackupInfo?> = _backupInfo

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

    /**
     * Check for existing backup and show confirmation dialog
     */
    fun initiateBackup() {
        viewModelScope.launch {
            try {
                val backupDir = dataStore.data.map { it[backupDirKey] }.firstOrNull()
                val hasExisting = tagRepository.hasExistingBackup(getApplication(), backupDir)

                if (hasExisting) {
                    val info = tagRepository.getBackupInfo(getApplication(), backupDir)
                    _backupInfo.value = info
                    _showBackupConfirmDialog.value = true
                } else {
                    // No existing backup, proceed directly
                    performBackup()
                }
            } catch (e: Exception) {
                Log.e("SettingsViewModel", "Error checking existing backup: ${e.message}")
                _uiEvent.emit(UiEvent.ShowToast(str(R.string.backup_check_failed, e.message.orEmpty())))
            }
        }
    }

    /**
     * User confirmed backup - proceed with overwrite
     */
    fun confirmBackup() {
        _showBackupConfirmDialog.value = false
        performBackup()
    }

    /**
     * User cancelled backup
     */
    fun cancelBackup() {
        _showBackupConfirmDialog.value = false
        _backupInfo.value = null
    }

    /**
     * Perform the actual backup
     */
    private fun performBackup() {
        viewModelScope.launch {
            try {
                val backupDir = dataStore.data.map { it[backupDirKey] }.firstOrNull()
                val success = tagRepository.backupTagsAndCrossRefs(
                    context = getApplication(),
                    backupDirUri = backupDir
                )
                if (success) {
                    _uiEvent.emit(UiEvent.ShowToast(str(R.string.backup_done)))
                } else {
                    _uiEvent.emit(UiEvent.ShowToast(str(R.string.backup_failed_plain)))
                }
            } catch (e: Exception) {
                Log.e("SettingsViewModel", "Error during backup: ${e.message}")
                _uiEvent.emit(UiEvent.ShowToast(str(R.string.backup_failed, e.message.orEmpty())))
            }
        }
    }

    /**
     * Initiate restore with safety confirmation
     */
    fun initiateRestore() {
        viewModelScope.launch {
            try {
                val backupDir = dataStore.data.map { it[backupDirKey] }.firstOrNull()
                val hasBackup = tagRepository.hasExistingBackup(getApplication(), backupDir)

                if (hasBackup) {
                    val info = tagRepository.getBackupInfo(getApplication(), backupDir)
                    _backupInfo.value = info
                    _showRestoreConfirmDialog.value = true
                } else {
                    _uiEvent.emit(UiEvent.ShowToast(str(R.string.backup_none_found)))
                }
            } catch (e: Exception) {
                Log.e("SettingsViewModel", "Error checking backup files: ${e.message}")
                _uiEvent.emit(UiEvent.ShowToast(str(R.string.backup_check_failed, e.message.orEmpty())))
            }
        }
    }

    /**
     * User confirmed restore - this is DANGEROUS!
     */
    fun confirmRestore() {
        _showRestoreConfirmDialog.value = false
        performRestore()
    }

    /**
     * User cancelled restore
     */
    fun cancelRestore() {
        _showRestoreConfirmDialog.value = false
        _backupInfo.value = null
    }

    /**
     * Perform the actual restore (DANGEROUS - overwrites all tags!)
     */
    private fun performRestore() {
        viewModelScope.launch {
            try {
                val backupDir = dataStore.data.map { it[backupDirKey] }.firstOrNull()
                val success = tagRepository.restoreTagsAndCrossRefs(
                    context = getApplication(),
                    backupDirUri = backupDir
                )
                if (success) {
                    _uiEvent.emit(UiEvent.ShowToast(str(R.string.restore_done)))
                } else {
                    _uiEvent.emit(UiEvent.ShowToast(str(R.string.restore_failed_plain)))
                }
            } catch (e: Exception) {
                Log.e("SettingsViewModel", "Error during restore: ${e.message}")
                _uiEvent.emit(UiEvent.ShowToast(str(R.string.restore_failed, e.message.orEmpty())))
            }
        }
    }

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
