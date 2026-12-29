package app.keepsake.gallery.ui.component.slideshow

import app.keepsake.gallery.data.encrypted.EncryptedFolderSession
import app.keepsake.gallery.data.encrypted.EncryptedMediaUri
import app.keepsake.gallery.data.repository.LibraryFiles
import app.keepsake.gallery.utils.AppStrings
import app.keepsake.gallery.R
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.AppLog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val defaultAutoSkip = 15f
private const val TAG = "SlideshowViewModel"

/** State of the slideshow's add-tag dialog. Any state other than [Closed] suspends auto-advance. */
sealed class SlideshowTagDialogState {
    data object Closed : SlideshowTagDialogState()

    /** Resolving the file row behind the tapped slide; the dialog is not shown yet. */
    data object Loading : SlideshowTagDialogState()

    data class Open(val fileId: String) : SlideshowTagDialogState()
}

/**
 * ViewModel for slideshow state and preferences.
 */
@HiltViewModel
class SlideshowViewModel @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val tagRepository: TagRepository,
    private val libraryFiles: LibraryFiles,
    encryptedFolderSession: EncryptedFolderSession,
    private val appStrings: AppStrings,
) : ViewModel() {

    private val rotateLandscapeKey = booleanPreferencesKey(AppConstants.SLIDESHOW_ROTATE_LANDSCAPE_MEDIA)

    val rotateLandscapeMedia = dataStore.data
        .map { it[rotateLandscapeKey] ?: true }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    fun setRotateLandscapeMedia(enabled: Boolean) {
        viewModelScope.launch {
            dataStore.edit { it[rotateLandscapeKey] = enabled }
        }
    }

    private val rotateClockwiseKey = booleanPreferencesKey(AppConstants.SLIDESHOW_ROTATE_CLOCKWISE)

    val rotateClockwise = dataStore.data
        .map { it[rotateClockwiseKey] ?: true }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    fun setRotateClockwise(clockwise: Boolean) {
        viewModelScope.launch {
            dataStore.edit { it[rotateClockwiseKey] = clockwise }
        }
    }

    private val _showPhotos = MutableStateFlow(true)
    val showPhotos: StateFlow<Boolean> = _showPhotos.asStateFlow()

    private val _showVideos = MutableStateFlow(true)
    val showVideos: StateFlow<Boolean> = _showVideos.asStateFlow()

    private val _autoSkipTimer = MutableStateFlow(defaultAutoSkip)
    val autoSkipTimer: StateFlow<Float> = _autoSkipTimer.asStateFlow()

    private val _autoSkipEnabled = MutableStateFlow(false)
    val autoSkipEnabled: StateFlow<Boolean> = _autoSkipEnabled.asStateFlow()

    private val _allowVideoSound = MutableStateFlow(false)
    val allowVideoSound: StateFlow<Boolean> = _allowVideoSound.asStateFlow()

    private val _randomVideoStart = MutableStateFlow(false)
    val randomVideoStart: StateFlow<Boolean> = _randomVideoStart.asStateFlow()

    // play the slides in a random order (the default) or in the order they came in
    private val _shuffle = MutableStateFlow(true)
    val shuffle: StateFlow<Boolean> = _shuffle.asStateFlow()

    // Setup dialog values (the rotate pair is stored above); loaded once from the DataStore
    private val showPhotosKey = booleanPreferencesKey("slideshow_show_photos")
    private val showVideosKey = booleanPreferencesKey("slideshow_show_videos")
    private val autoSkipTimerKey = floatPreferencesKey("slideshow_auto_skip_timer")
    private val autoSkipEnabledKey = booleanPreferencesKey("slideshow_auto_skip_enabled")
    private val allowVideoSoundKey = booleanPreferencesKey("slideshow_allow_video_sound")
    private val randomVideoStartKey = booleanPreferencesKey("slideshow_random_video_start")
    private val shuffleKey = booleanPreferencesKey("slideshow_shuffle")

    private val _isStoredSettingsLoaded = MutableStateFlow(false)
    /** True once the stored dialog values are applied, so the dialog opens with them. */
    val isStoredSettingsLoaded: StateFlow<Boolean> = _isStoredSettingsLoaded.asStateFlow()

    init {
        viewModelScope.launch {
            val prefs = dataStore.data.first()
            _showPhotos.value = prefs[showPhotosKey] ?: true
            _showVideos.value = prefs[showVideosKey] ?: true
            _autoSkipTimer.value = prefs[autoSkipTimerKey] ?: defaultAutoSkip
            _autoSkipEnabled.value = prefs[autoSkipEnabledKey] ?: false
            _allowVideoSound.value = prefs[allowVideoSoundKey] ?: false
            _randomVideoStart.value = prefs[randomVideoStartKey] ?: false
            _shuffle.value = prefs[shuffleKey] ?: true
            _isStoredSettingsLoaded.value = true
        }
    }

    private val _isSettingsConfigured = MutableStateFlow(false)
    val isSettingsConfigured: StateFlow<Boolean> = _isSettingsConfigured.asStateFlow()

    private val _isImagesPaused = MutableStateFlow(false)
    val isImagesPaused: StateFlow<Boolean> = _isImagesPaused.asStateFlow()

    // the overlay's pause: holds only the slideshow timer (image 5s, video auto-skip, advance at a
    // video's end); video playback itself keeps going, on purpose: it is for watching more of a
    // video than the auto-skip would show
    private val _isSlideshowPaused = MutableStateFlow(false)
    val isSlideshowPaused: StateFlow<Boolean> = _isSlideshowPaused.asStateFlow()

    private val _currentPageIndex = MutableStateFlow(0)
    val currentPageIndex: StateFlow<Int> = _currentPageIndex.asStateFlow()

    private val _tagDialogState = MutableStateFlow<SlideshowTagDialogState>(SlideshowTagDialogState.Closed)
    val tagDialogState: StateFlow<SlideshowTagDialogState> = _tagDialogState.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun setSettingsFromDialog(
        showPhotos: Boolean,
        showVideos: Boolean,
        autoSkipTimer: Float,
        autoSkipEnabled: Boolean,
        allowVideoSound: Boolean,
        rotateLandscapeMedia: Boolean,
        randomVideoStart: Boolean = false,
        rotateClockwise: Boolean = true,
        shuffle: Boolean = true
    ) {
        _showPhotos.value = showPhotos
        _showVideos.value = showVideos
        _autoSkipTimer.value = autoSkipTimer
        _autoSkipEnabled.value = autoSkipEnabled
        _allowVideoSound.value = allowVideoSound
        _randomVideoStart.value = randomVideoStart
        _shuffle.value = shuffle
        viewModelScope.launch {
            dataStore.edit {
                it[showPhotosKey] = showPhotos
                it[showVideosKey] = showVideos
                it[autoSkipTimerKey] = autoSkipTimer
                it[autoSkipEnabledKey] = autoSkipEnabled
                it[allowVideoSoundKey] = allowVideoSound
                it[randomVideoStartKey] = randomVideoStart
                it[shuffleKey] = shuffle
            }
        }
        setRotateLandscapeMedia(rotateLandscapeMedia)
        setRotateClockwise(rotateClockwise)
        _isSettingsConfigured.value = true
    }

    fun toggleImagesPaused() {
        _isImagesPaused.value = !_isImagesPaused.value
    }

    fun pauseSlideshow() {
        _isSlideshowPaused.value = true
    }

    /** Resumes from the overlay; also ends an image long-press pause, which holds the timer too. */
    fun resumeSlideshow() {
        _isSlideshowPaused.value = false
        _isImagesPaused.value = false
    }

    fun setCurrentPageIndex(index: Int) {
        _currentPageIndex.value = index
    }

    private val _isWithoutEncrypted = MutableStateFlow(!encryptedFolderSession.isOpen.value)

    /**
     * True once the encrypted folders locked: their slides are gone for the rest of this slideshow,
     * even when the folders are opened again, so the slides don't shift a second time.
     */
    val isWithoutEncrypted: StateFlow<Boolean> = _isWithoutEncrypted.asStateFlow()

    private var isTagDialogForEncrypted = false

    init {
        viewModelScope.launch {
            encryptedFolderSession.isOpen.first { !it }
            _isWithoutEncrypted.value = true
            if (isTagDialogForEncrypted) closeTagDialog()
        }
    }

    /**
     * Opens the add-tag dialog for the file shown at [mediaUri]. The target is fixed here, so a
     * page change while the dialog is up cannot redirect the tags to another file.
     */
    fun openTagDialog(mediaUri: String) {
        if (_tagDialogState.value != SlideshowTagDialogState.Closed) return
        _tagDialogState.value = SlideshowTagDialogState.Loading
        isTagDialogForEncrypted = EncryptedMediaUri.idOf(mediaUri) != null
        viewModelScope.launch {
            runCatching { libraryFiles.getFileWithTagsByUri(mediaUri) }
                .onSuccess { fileWithTags ->
                    // locked while it was looked up: the dialog is closed already
                    if (isTagDialogForEncrypted && _isWithoutEncrypted.value) return@onSuccess
                    if (fileWithTags == null) {
                        _tagDialogState.value = SlideshowTagDialogState.Closed
                        _errorMessage.value = appStrings.get(R.string.error_file_not_in_library)
                    } else {
                        _tagDialogState.value = SlideshowTagDialogState.Open(fileId = fileWithTags.file.fileId)
                    }
                }
                .onFailure { e ->
                    AppLog.e(TAG, "Failed to look up file for tagging", e)
                    _tagDialogState.value = SlideshowTagDialogState.Closed
                    _errorMessage.value = appStrings.get(R.string.error_load_file, e.message.orEmpty())
                }
        }
    }

    fun closeTagDialog() {
        _tagDialogState.value = SlideshowTagDialogState.Closed
    }

    /** Adds [tagNames] to the file the open dialog targets (same path as addTagToSingleFile), then closes it. */
    fun addTagsToDialogFile(tagNames: List<String>) {
        val openState = _tagDialogState.value as? SlideshowTagDialogState.Open ?: return
        _tagDialogState.value = SlideshowTagDialogState.Closed
        viewModelScope.launch {
            runCatching { tagNames.forEach { tagRepository.addTagToFile(openState.fileId, it) } }
                .onFailure { e -> _errorMessage.value = appStrings.get(R.string.error_add_tags, e.message.orEmpty()) }
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    // Beginner's guide for the long press: shown in the first SLIDESHOW_PHOTO_GUIDE_LIMIT slideshows
    // in which a photo is on screen. "Got it" sets the counter to the limit, so it never comes back.
    private val photoGuideCountKey = intPreferencesKey(AppConstants.SLIDESHOW_PHOTO_GUIDE_COUNT)
    private var photoGuideChecked = false

    private val _showPhotoGuide = MutableStateFlow(false)
    val showPhotoGuide: StateFlow<Boolean> = _showPhotoGuide.asStateFlow()

    /** Called when a photo is on screen; counts this slideshow once and shows the guide if still due. */
    fun onPhotoShown() {
        if (photoGuideChecked) return
        photoGuideChecked = true
        viewModelScope.launch {
            var due = false
            dataStore.edit { prefs ->
                val shown = prefs[photoGuideCountKey] ?: 0
                if (shown < AppConstants.SLIDESHOW_PHOTO_GUIDE_LIMIT) {
                    prefs[photoGuideCountKey] = shown + 1
                    due = true
                }
            }
            _showPhotoGuide.value = due
        }
    }

    /** Hides the guide; [forGood] ("Got it") also stops it from showing in later slideshows. */
    fun dismissPhotoGuide(forGood: Boolean) {
        _showPhotoGuide.value = false
        if (forGood) {
            viewModelScope.launch {
                dataStore.edit { it[photoGuideCountKey] = AppConstants.SLIDESHOW_PHOTO_GUIDE_LIMIT }
            }
        }
    }
}
