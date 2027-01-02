package app.keepsake.gallery.ui

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import android.content.Intent
import android.os.Bundle
import androidx.core.view.WindowCompat
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.keepsake.gallery.data.encrypted.EncryptedFolderAccess
import app.keepsake.gallery.data.encrypted.EncryptedFolderIdleLock
import app.keepsake.gallery.data.security.AuthRepository
import app.keepsake.gallery.ui.component.auth.ui.AuthGuardScreen
import app.keepsake.gallery.ui.component.settings.SettingsViewModel
import app.keepsake.gallery.ui.theme.AppTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private val settingsViewModel: SettingsViewModel by viewModels()

    @Inject lateinit var authRepository: AuthRepository

    @Inject lateinit var encryptedFolderAccess: EncryptedFolderAccess

    @Inject lateinit var encryptedFolderIdleLock: EncryptedFolderIdleLock

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // said outright: when the night mode recreated the activity at start, the window went back to
        // padding for the system bars, and the bottom bar came out taller in the dark theme
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // no runtime permission request here: files are read through the all-files permission,
        // which the first-run screen explains and asks for

        lifecycleScope.launch {
            // never while stopped: the folders lock on leaving, and a preview taken after that
            // would still show the last frame
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    settingsViewModel.isHideInRecentsEnabled,
                    encryptedFolderAccess.isPreviewHidden
                ) { isChosen, isNeeded -> isChosen || isNeeded }.collectLatest { hide ->
                    if (!hide) delay(PREVIEW_RESTORE_DELAY_MS)
                    applyHideInRecents(hide)
                }
            }
        }

        lifecycleScope.launch {
            settingsViewModel.themePreference.collect { themePreference ->
                applyTheme(themePreference)
                setContent {
                    val isDarkTheme = themePreference == "dark" ||
                            (themePreference == "system_default" && isSystemInDarkTheme())
                    AppTheme(darkTheme = isDarkTheme) {
                        // Wrap MainScreen in AuthGuardScreen for biometric authentication
                        AuthGuardScreen {
                            MainScreen(isDarkTheme = isDarkTheme)
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        authRepository.onAppForegrounded()
        encryptedFolderAccess.onAppStarted()
        encryptedFolderIdleLock.onUserInteraction()
    }

    // a rotation or other recreation is not leaving the app
    override fun onStop() {
        if (!isChangingConfigurations) {
            authRepository.onAppBackgrounded()
            encryptedFolderAccess.onAppStopped()
        }
        super.onStop()
    }

    // swiped away from the recent apps, which doesn't always end the process
    override fun onDestroy() {
        if (isFinishing) encryptedFolderAccess.lockNow()
        super.onDestroy()
    }

    // every touch and key press in this window; dialogs have windows of their own and don't count
    override fun onUserInteraction() {
        super.onUserInteraction()
        encryptedFolderIdleLock.onUserInteraction()
    }

    // pickers, the app chooser and permission pages all start through here; their return must not lock
    override fun startActivity(intent: Intent?, options: Bundle?) {
        authRepository.markHandoff()
        super.startActivity(intent, options)
    }

    @Deprecated("Deprecated in Java")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        authRepository.markHandoff()
        @Suppress("DEPRECATION")
        super.startActivityForResult(intent, requestCode, options)
    }

    // only the recent apps preview is hidden. screenshots are never blocked
    private fun applyHideInRecents(hide: Boolean) {
        setRecentsScreenshotEnabled(!hide)
    }

    private fun applyTheme(themePreference: String) {
        when (themePreference) {
            "light" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            "dark" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            "system_default" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        }
    }

    private companion object {
        // long enough for the lock screen to have replaced the pictures
        const val PREVIEW_RESTORE_DELAY_MS = 500L
    }
}
