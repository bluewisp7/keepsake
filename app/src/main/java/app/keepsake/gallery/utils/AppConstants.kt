package app.keepsake.gallery.utils

import androidx.compose.ui.unit.dp

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

object AppConstants {
    const val THEME_PREFERENCE = "theme_preference"
    const val FILE_LIST_GRID_VIEW = "file_list_grid_view"
    const val FOLDERS_GRID_VIEW = "folders_grid_view"
    const val TAGGER_GRID_VIEW = "tagger_grid_view"
    const val THEME_LIGHT = "light"
    const val THEME_DARK = "dark"
    const val THEME_SYSTEM_DEFAULT = "system_default"
    const val SECURE_SCREEN_PREFERENCE = "secure_screen_enabled"

    /** DataStore key holding the scan folder's tree URI. Read through ScanFolderResolver, never directly. */
    const val SCAN_FOLDER_PREFERENCE = "scan_folder_path"

    /** DataStore flag set once the first scan from the first-run screen finished (an empty folder is then fine). */
    const val FIRST_SCAN_DONE_PREFERENCE = "first_scan_done"

    val SUPPORTED_IMAGE_FORMATS = listOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heif", "heic", "avif")
    val SUPPORTED_VIDEO_FORMATS = listOf("mp4", "avi", "mkv", "webm", "m4v", "mov", "3gp")
    // an Intent carries every shared uri through one binder transaction, which fails past ~1 MB
    const val SHARE_MAX_FILES = 100

    val SUPPORTED_AUDIO_FORMATS = listOf("mp3", "wav", "ogg", "m4a", "aac", "flac", "opus", "wma")
    const val THUMBNAIL_SHORT_SIDE_PX = 360
    const val THUMBNAIL_DIRECTORY = "thumbnails"

    val SLIDESHOW_AUTO_SKIP_TIMER_PRESETS = listOf(5f, 10f, 15f, 30f, 60f, 300f)
    const val DEFAULT_AUTO_SKIP_TIMER_SECONDS = 15f
    const val SLIDESHOW_ROTATE_LANDSCAPE_MEDIA = "slideshow_rotate_landscape_media"
    const val SLIDESHOW_ROTATE_CLOCKWISE = "slideshow_rotate_clockwise"
    // DataStore counter: in how many slideshows the long-press guide was shown (it stops at the limit)
    const val SLIDESHOW_PHOTO_GUIDE_COUNT = "slideshow_photo_guide_count"
    const val SLIDESHOW_PHOTO_GUIDE_LIMIT = 2
    // DataStore: versionCode of the last version whose "What's new" was shown or skipped
    const val WHATS_NEW_LAST_VERSION_PREFERENCE = "whats_new_last_version"

    // add-tag dialog suggestions: recent tags are persisted in DataStore, most-used ones are counted from the db
    const val RECENT_TAGS_PREFERENCE = "recent_tag_names"
    const val MAX_RECENT_TAGS = 20
    const val TAG_PANEL_SORT_PREFERENCE = "tag_panel_sort_order"
    const val RECENT_CATEGORIES_PREFERENCE = "recent_category_names"
    // DataStore: the saved tag searches the Menu offers as chips, a JSON list (SavedSearchRepository)
    const val SAVED_SEARCHES_PREFERENCE = "saved_tag_searches"

    /** Categories offered as one-tap choices in the group-into-category dialog. */
    const val QUICK_CATEGORY_COUNT = 5
    const val MAX_SUGGESTED_TAG_CHIPS = 10

    // FileRepository paging (see getFileWithTagsList / getFileWithTagsListExcludingHidden).
    // A phone shows roughly 30 grid cells at once. A page covers two to three such screens, and the
    // next one is asked for about two screens before the loaded rows end, so a normal fling meets
    // rows, not placeholders. The first load is two pages: paging centres it on the current
    // position after a jump or a change, which leaves about a page on either side.
    const val FILE_LIST_PAGE_SIZE = 80
    const val FILE_LIST_INITIAL_LOAD_SIZE = FILE_LIST_PAGE_SIZE * 2
    const val FILE_LIST_PREFETCH_DISTANCE = 60

    /**
     * Items scrolled past the loaded pages before paging reloads at the new position instead of
     * loading every page in between (fast-scroll jumps). Up to this distance, filling the gap plus
     * the prefetch takes at most as many rows as that reload; past it, reloading is cheaper.
     */
    const val FILE_LIST_JUMP_THRESHOLD = FILE_LIST_INITIAL_LOAD_SIZE - FILE_LIST_PREFETCH_DISTANCE

    /** Characters typed in a tag field before autocomplete suggestions appear. */
    const val MIN_TAG_SUGGESTION_CHARS = 2

    /** Photos after the current slide that the slideshow decodes ahead of time (each up to screen size). */
    const val SLIDESHOW_PREFETCH_IMAGES = 2

    /** Slides ahead the slideshow looks for those photos; a longer run of videos ends the search. */
    const val SLIDESHOW_PREFETCH_LOOK_AHEAD = 5

    /** Shortest gap between two "new files found" checks (a stat-only walk of the scan folder) for the Menu badge. */
    const val NEW_FILES_CHECK_MIN_INTERVAL_MS = 60_000L

    /** Largest count the Menu's new-files bubble shows before it reads "999+". */
    const val NEW_FILES_BADGE_MAX = 999

    /** Horizontal padding inside the Tag Manager's "Members" button on group rows. */
    val TAG_MANAGER_MEMBERS_BUTTON_PADDING = 14.dp

    /** Fade between screens. Navigation's own default is 700 ms, which makes every tab switch feel slow. */
    const val SCREEN_FADE_MS = 200

    // Padding and layout
    /** Gap between the selection toolbar and the bottom navigation bar it sits above. */
    val TOOLBAR_GAP_ABOVE_NAV = 8.dp

    /** Space a Material3 Scaffold leaves under its floating action button slot (not configurable). */
    val SCAFFOLD_FAB_SPACING = 16.dp

    /** Height of the app's bottom navigation bar; the system navigation inset below it comes on top. */
    val BOTTOM_NAV_BAR_HEIGHT = 48.dp

    /** Gap between a snackbar and the bottom navigation bar it sits above. */
    val SNACKBAR_GAP_ABOVE_NAV = 8.dp

    /** Bottom content padding so the last list item clears the bottom navigation bar and the tallest
     *  system inset under it (48dp, three buttons). */
    val BOTTOM_NAV_CONTENT_PADDING = 104.dp

    /** Side of the thumbnail in a file list row. */
    val FILE_ROW_THUMBNAIL_SIZE = 112.dp

    /** From the left screen edge to the end of that thumbnail: where a long press starts drag-to-select. */
    val FILE_ROW_DRAG_START_WIDTH = 132.dp

    /** Horizontal content padding of a compact dropdown row (Material3 default is 12dp). */
    val DROPDOWN_ITEM_HORIZONTAL_PADDING = 8.dp

    /** Vertical content padding of a compact dropdown row. */
    val DROPDOWN_ITEM_VERTICAL_PADDING = 2.dp

    /** Minimum height of a compact dropdown row (Material3 default is 48dp). */
    val DROPDOWN_ITEM_MIN_HEIGHT = 36.dp

    /** Height of a saved-search chip on the Menu; kept small, the Menu must fit one screen. */
    val SAVED_SEARCH_CHIP_HEIGHT = 32.dp

    /** Gap between saved-search chips on the Menu. */
    val SAVED_SEARCH_CHIP_SPACING = 8.dp

    /** Longest a saved-search chip's name grows before it is cut with an ellipsis. */
    val SAVED_SEARCH_CHIP_MAX_TEXT_WIDTH = 180.dp

    /** Gap between a switch and the label that follows it in the slideshow settings dialog. */
    val SLIDESHOW_SETTINGS_SWITCH_LABEL_GAP = 8.dp

    /** Tag Manager rows are separate tonal cards: this gap between them, small inner corners, large ends. */
    val TAG_MANAGER_ROW_GAP = 2.dp
    val TAG_MANAGER_ROW_INNER_CORNER = 4.dp
    val TAG_MANAGER_ROW_OUTER_CORNER = 16.dp
    val TAG_MANAGER_BADGE_SIZE = 40.dp

    /** Gap between the status bar and the slideshow controls overlay. */
    val SLIDESHOW_OVERLAY_TOP_PADDING = 12.dp

    /** Gap between the slideshow controls overlay and a screen edge that holds no player controls. */
    val SLIDESHOW_OVERLAY_EDGE_PADDING = 8.dp

    /**
     * Gap kept on the screen edge where a rotated landscape video's player bar (bottom bar plus
     * seek bar, about 100dp deep) ends up, so the overlay never covers it.
     */
    val SLIDESHOW_OVERLAY_PLAYER_BAR_INSET = 104.dp

    val SLIDESHOW_OVERLAY_CORNER_RADIUS = 10.dp
    val SLIDESHOW_OVERLAY_INNER_PADDING = 2.dp

    /** Slideshow overlay buttons are smaller than the 48dp default so they cover less of the slide. */
    val SLIDESHOW_OVERLAY_BUTTON_SIZE = 36.dp
    val SLIDESHOW_OVERLAY_ICON_SIZE = 20.dp

    /** Background of the slideshow overlay: light enough that the slide shows through it. */
    const val SLIDESHOW_OVERLAY_BACKGROUND_ALPHA = 0.3f

    // in-app viewer zoom (viewer pages; the slideshow's ViewerZoomGestures uses them too)
    const val VIEWER_MAX_ZOOM = 5f
    const val VIEWER_DOUBLE_TAP_ZOOM = 2.5f

    // in-app viewer motion (see ui/component/viewer/ViewerOverlay)
    const val VIEWER_OPEN_DURATION_MS = 240
    const val VIEWER_CLOSE_DURATION_MS = 220
    const val VIEWER_CHROME_FADE_MS = 150
    const val VIEWER_DISMISS_DISTANCE_FRACTION = 1f / 6f    // of the viewport height
    const val VIEWER_DISMISS_FADE_DISTANCE_FRACTION = 0.5f  // drag that fades the background to its minimum
    const val VIEWER_DISMISS_MIN_BACKGROUND_ALPHA = 0.15f
    val VIEWER_DISMISS_MIN_FLING_VELOCITY = 1000.dp         // per second
    const val VIEWER_FALLBACK_CLOSE_SCALE = 0.85f            // close with no thumbnail on screen to fly to
    val VIEWER_PAGE_GAP = 16.dp

    // in-app viewer video
    const val VIEWER_SEEK_STEP_MS = 10_000L
    const val VIEWER_HOLD_SPEED = 2f
    val VIEWER_PLAYBACK_SPEEDS = listOf(0.5f, 1f, 1.5f, 2f)
    const val VIEWER_SEEK_INDICATOR_MS = 700L
    const val VIEWER_PROGRESS_TICK_MS = 50L

    // in-app viewer bottom thumbnail strip
    val VIEWER_STRIP_ITEM_WIDTH = 30.dp
    val VIEWER_STRIP_EXPANDED_WIDTH = 52.dp
    val VIEWER_STRIP_HEIGHT = 44.dp
    val VIEWER_STRIP_GAP = 2.dp
    const val VIEWER_STRIP_WINDOW = 14 // thumbnails composed on each side of the current one

    // fast-scroll thumb on the file grids/lists (see common/FastScroller)
    val FAST_SCROLL_THUMB_WIDTH = 6.dp
    val FAST_SCROLL_THUMB_HEIGHT = 48.dp

    /** Width of the thumb's touch target; the visible thumb sits at its right edge. */
    val FAST_SCROLL_TOUCH_WIDTH = 32.dp
    val FAST_SCROLL_THUMB_END_PADDING = 4.dp
    const val FAST_SCROLL_HIDE_DELAY_MS = 1500L

    /** How long rows in view must stay unloaded after a fast-scroll jump before the loading ring shows. */
    const val PAGING_LOADING_SHOW_DELAY_MS = 150L
    val PAGING_LOADING_INDICATOR_SIZE = 48.dp

    // drag-to-select on the file grids (see common/DragToSelect)
    /** Distance from the top/bottom edge of the visible grid where a selection drag starts auto-scrolling. */
    val DRAG_SELECT_AUTO_SCROLL_EDGE = 64.dp

    /** Auto-scroll distance per frame when the finger is right at the edge. */
    val DRAG_SELECT_AUTO_SCROLL_MAX_STEP = 16.dp
}
