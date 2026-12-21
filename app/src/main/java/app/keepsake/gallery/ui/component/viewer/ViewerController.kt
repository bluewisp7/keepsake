package app.keepsake.gallery.ui.component.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Project: Keepsake
 * File: ViewerController
 *
 * Owns whether the full-window viewer overlay is open and what it shows. Grid screens open it
 * through rememberViewerLauncher; ViewerOverlay (hosted in MainScreen above everything) renders it.
 * The list lives only in memory (never in a nav route or saved state), so after process death the
 * viewer is simply closed.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** One opening of the viewer. [id] changes per opening, so the overlay restarts its state. */
data class ViewerSession(
    val id: Long,
    val items: List<ViewerItem>,
    val startIndex: Int
)

/** A change the viewer made to a file, so screens behind it can reload what they show. */
enum class ViewerFileChange { Deleted, Tagged }

@Singleton
class ViewerController @Inject constructor() {

    private val _session = MutableStateFlow<ViewerSession?>(null)
    val session: StateFlow<ViewerSession?> = _session.asStateFlow()

    private val _currentFileId = MutableStateFlow<String?>(null)

    /** The file in view while the viewer is open (null when closed); grids scroll along to it. */
    val currentFileId: StateFlow<String?> = _currentFileId.asStateFlow()

    private val _fileChanges = MutableSharedFlow<ViewerFileChange>(extraBufferCapacity = 8)
    val fileChanges: SharedFlow<ViewerFileChange> = _fileChanges.asSharedFlow()

    private val _notice = MutableStateFlow<String?>(null)

    /** A message to show whether or not the viewer is still open (ViewerOverlay shows it as a toast). */
    val notice: StateFlow<String?> = _notice.asStateFlow()

    fun showNotice(message: String) { _notice.value = message }

    fun clearNotice() { _notice.value = null }

    /** Page in view, kept here so a configuration change reopens on it. */
    var currentIndex: Int = 0
        private set

    /** Whether the open animation already ran for the current session (not replayed on rotation). */
    var hasPlayedOpenAnimation: Boolean = false
        private set

    private var nextSessionId = 1L

    fun open(mediaList: ViewerMediaList) {
        // a quick second tap on the grid must not restart a viewer that is already opening
        if (_session.value != null || mediaList.items.isEmpty()) return
        val startIndex = mediaList.startIndex.coerceIn(0, mediaList.items.lastIndex)
        currentIndex = startIndex
        hasPlayedOpenAnimation = false
        _currentFileId.value = mediaList.items[startIndex].fileId
        _session.value = ViewerSession(nextSessionId++, mediaList.items, startIndex)
    }

    fun close() {
        _session.value = null
        _currentFileId.value = null
    }

    fun markOpenAnimationPlayed() {
        hasPlayedOpenAnimation = true
    }

    fun onPageShown(index: Int) {
        val item = _session.value?.items?.getOrNull(index) ?: return
        currentIndex = index
        _currentFileId.value = item.fileId
    }

    /** Takes a deleted file out of the open viewer, closing it when nothing is left. */
    fun removeItem(fileId: String) {
        val session = _session.value ?: return
        val removedIndex = session.items.indexOfFirst { it.fileId == fileId }
        if (removedIndex < 0) return
        val nextIndex = indexAfterRemoval(removedIndex, session.items.size)
        if (nextIndex == null) {
            close()
            return
        }
        val items = session.items.filterIndexed { index, _ -> index != removedIndex }
        val shownIndex = when {
            currentIndex == removedIndex -> nextIndex
            currentIndex > removedIndex -> currentIndex - 1
            else -> currentIndex
        }
        currentIndex = shownIndex.coerceIn(0, items.lastIndex)
        _currentFileId.value = items[currentIndex].fileId
        _session.value = session.copy(items = items, startIndex = currentIndex)
    }

    fun notifyFileChange(change: ViewerFileChange) {
        _fileChanges.tryEmit(change)
    }
}

/** Lets composables reach the singleton controller without adding it to every caller's ViewModel. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ViewerControllerEntryPoint {
    fun viewerController(): ViewerController
}

@Composable
fun rememberViewerController(): ViewerController {
    val applicationContext = LocalContext.current.applicationContext
    return remember(applicationContext) {
        EntryPointAccessors
            .fromApplication(applicationContext, ViewerControllerEntryPoint::class.java)
            .viewerController()
    }
}
