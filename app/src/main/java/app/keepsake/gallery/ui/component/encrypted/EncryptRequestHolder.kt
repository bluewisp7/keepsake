package app.keepsake.gallery.ui.component.encrypted

import android.content.Context
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/**
 * Project: Keepsake
 * File: EncryptRequestHolder
 *
 * Carries a selection from a library screen to the Encrypted folders screen, which may first have
 * to be set up or unlocked. Only in memory: after process death there is nothing left to confirm,
 * and nothing has been moved.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
data class EncryptRequest(
    val files: List<FileEntity>,
    val directories: List<DirectoryEntity>,
    /** The bottom bar tab to go back to when it is cancelled; null for a screen of the Menu's tab. */
    val originTab: String? = null
) {

    /** Without what a selected folder brings along anyway, so nothing is asked for twice. */
    fun withoutOverlaps(): EncryptRequest {
        fun isInside(path: String) = directories.any { path.startsWith(it.uri.trimEnd('/') + "/") }
        return copy(
            files = files.filterNot { isInside(it.uri) },
            directories = directories.filterNot { isInside(it.uri) }
        )
    }
}

@Singleton
class EncryptRequestHolder @Inject constructor() {

    private val _request = MutableStateFlow<EncryptRequest?>(null)
    val request: StateFlow<EncryptRequest?> = _request.asStateFlow()

    fun handOver(request: EncryptRequest) {
        _request.value = request
    }

    /** Hands the request out once, so confirming twice can't start it twice. */
    fun take(): EncryptRequest? = _request.getAndUpdate { null }

    /** Forgets [request] when its screen is gone; a newer one stays. */
    fun clear(request: EncryptRequest?) {
        _request.update { current -> if (current === request) null else current }
    }
}

/** Lets navigation code reach the singleton without adding it to every caller's ViewModel. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface EncryptRequestHolderEntryPoint {
    fun encryptRequestHolder(): EncryptRequestHolder
}

fun encryptRequestHolder(context: Context): EncryptRequestHolder =
    EntryPointAccessors
        .fromApplication(context.applicationContext, EncryptRequestHolderEntryPoint::class.java)
        .encryptRequestHolder()
