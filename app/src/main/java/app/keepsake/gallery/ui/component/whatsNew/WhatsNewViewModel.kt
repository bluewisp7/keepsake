package app.keepsake.gallery.ui.component.whatsNew

import android.annotation.SuppressLint
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.BuildConfig
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.utils.AppConstants
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Project: Keepsake
 * File: WhatsNewViewModel
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** The news of one version: its versionName and the text of its `whats_new_<versionCode>` string. */
data class WhatsNewContent(val versionName: String, val text: String)

@HiltViewModel
class WhatsNewViewModel @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val fileDao: FileDao,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val lastShownVersionKey = intPreferencesKey(AppConstants.WHATS_NEW_LAST_VERSION_PREFERENCE)
    private val firstScanDoneKey = booleanPreferencesKey(AppConstants.FIRST_SCAN_DONE_PREFERENCE)
    private var isChecked = false

    private val _content = MutableStateFlow<WhatsNewContent?>(null)

    /** Non-null while the dialog should be on screen. */
    val content: StateFlow<WhatsNewContent?> = _content.asStateFlow()

    /** Runs the check once per process. MainScreen calls it, so only once the app is unlocked. */
    fun checkOnStart() {
        if (isChecked) return
        isChecked = true
        viewModelScope.launch {
            val preferences = dataStore.data.first()
            val storedVersion = preferences[lastShownVersionKey]
            // read here rather than from FirstRunState, whose defaults count as set up until its
            // first check finished; a library with files counts too (set up before the flag existed)
            val setupDone = preferences[firstScanDoneKey] == true || fileDao.observeHasFiles().first()
            val text = textForVersion(BuildConfig.VERSION_CODE)
            when (decideWhatsNew(storedVersion, BuildConfig.VERSION_CODE, setupDone, text != null)) {
                WhatsNewDecision.Show -> _content.value = WhatsNewContent(BuildConfig.VERSION_NAME, text.orEmpty())
                WhatsNewDecision.StoreSilently -> storeCurrentVersion()
                WhatsNewDecision.None -> Unit
            }
        }
    }

    fun dismiss() {
        _content.value = null
        viewModelScope.launch { storeCurrentVersion() }
    }

    private suspend fun storeCurrentVersion() {
        dataStore.edit { it[lastShownVersionKey] = BuildConfig.VERSION_CODE }
    }

    // looked up by name so a version bump only adds a string; res/raw/keep.xml keeps these
    // strings from the release build's resource shrinking
    @SuppressLint("DiscouragedApi")
    private fun textForVersion(versionCode: Int): String? {
        val resourceId = context.resources.getIdentifier(
            "$WHATS_NEW_RESOURCE_PREFIX$versionCode", "string", context.packageName
        )
        return if (resourceId == 0) null else context.getString(resourceId).takeIf { it.isNotBlank() }
    }

    private companion object {
        const val WHATS_NEW_RESOURCE_PREFIX = "whats_new_"
    }
}
