package app.keepsake.gallery.ui.component.slideshow

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.data.repository.LibraryFiles
import app.keepsake.gallery.ui.navigation.toMediaUris
import app.keepsake.gallery.utils.AppLog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val TAG = "AllMediaSlideshowVM"

/** Loading state of the library-wide slideshow media list. */
sealed class AllMediaSlideshowState {
    data object Loading : AllMediaSlideshowState()
    data class Loaded(val mediaUris: List<SlideshowMedia>) : AllMediaSlideshowState()
}

/**
 * Supplies every image and video that is not hidden (not carrying a hidden tag) for a
 * library-wide slideshow, encrypted ones included while they are unlocked and shown in the library.
 *
 * The list is read again, so this route needs no hand-over through
 * SlideshowMediaHolder and still plays after process death.
 */
@HiltViewModel
class AllMediaSlideshowViewModel @Inject constructor(
    private val libraryFiles: LibraryFiles
) : ViewModel() {

    private val _state = MutableStateFlow<AllMediaSlideshowState>(AllMediaSlideshowState.Loading)
    val state: StateFlow<AllMediaSlideshowState> = _state.asStateFlow()

    init {
        loadAllVisibleMedia()
    }

    private fun loadAllVisibleMedia() {
        viewModelScope.launch {
            val mediaUris = try {
                libraryFiles.getAllFiles().toMediaUris()
            } catch (e: Exception) {
                AppLog.e(TAG, "Failed to load media for slideshow", e)
                emptyList()
            }
            _state.value = AllMediaSlideshowState.Loaded(mediaUris)
        }
    }
}
