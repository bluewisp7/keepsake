package app.keepsake.gallery.ui.component.slideshow

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Reads the selection-based slideshow's list from [SlideshowMediaHolder]. Scoped to the
 * `slideshow` back stack entry, so it survives rotation and is cleared only when the slideshow
 * really leaves the back stack; that is when the holder lets go of the list.
 */
@HiltViewModel
class SelectedMediaSlideshowViewModel @Inject constructor(
    private val mediaHolder: SlideshowMediaHolder
) : ViewModel() {

    private val session: SlideshowMediaSession? = mediaHolder.session

    /** Empty after process death: the holder starts empty and nothing hands a list over again. */
    val mediaUris: List<SlideshowMedia> = session?.mediaUris.orEmpty()

    override fun onCleared() {
        session?.let { mediaHolder.clear(it.id) }
    }
}
