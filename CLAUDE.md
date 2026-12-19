# Keepsake

Private, local-only Android gallery with biometric lock, tag-based organization, directory browsing, slideshow, and video playback. No external network calls. Privacy and performance are non-negotiable.

## stack

Kotlin, Jetpack Compose, Hilt, Room 2.8.5 (via KSP), Coil 2, ExoPlayer/media3, Paging 3, DataStore, Compose Foundation pager, Biometric, Guava (file hashing), Gson

## architecture

See CODESTYLE.md for comment and naming conventions

Before touching the scan folder, file handling, database, thumbnails or backups, read docs/data-layer.md (the owner's position, the rebuild steps, the rules for agents).

Four top-level layers: data, di, ui, utils.

data/cache: thread-safe LRU cache with invalidation events — used for thumbnails and file metadata across the app

data/database: Room with six entities (File, Directory, Tag, FileTagCrossRef, FileHashCache, TagGroupCrossRef) and corresponding DAOs. Schema export is on (app/schemas/<db>/<version>.json is committed, version 5 is the baseline); migrations live in DatabaseMigrations, there is no destructive fallback, and every schema change ships a Migration plus a test (MigrationTest). FileDaoExtensions handles complex queries not expressible as simple DAO methods. FileWithTags is the join result.

data/repository: five repositories — FileRepository (scan-folder walk + Room file ops), DirectoryRepository (folder structure), TagRepository (tag CRUD and cross-ref management), ThumbnailRepository (cached thumbnail access), FileHashRepository (dedup via Guava hashing)

data/backup: manual tag backup and restore (TagBackupRepository: SAF I/O, a new dated file per backup verified by reading it back, restore decoded fully then applied in one TagBackupDao transaction), TagBackupFormat (versioned JSON with tags, links and tag groups; reads the old two-file backup too), TagBackupCrypto (pure, optional PIN envelope: PBKDF2-HMAC-SHA256 + AES-256-GCM, header carries salt/iterations/nonce), BackupPinStore (optional remembered PIN, Keystore-encrypted, pre-fills the backup dialog only). See docs/data-layer.md

data/security: BiometricAuthManager orchestrates biometric prompts and tracks the unlock (and the lock timeout), BiometricAuthResult models outcomes, AuthRepository stores auth state and fronts the manager; LockTimeout/LockPolicy (pure, unit tested) decide when to lock. MainActivity reports onStart/onStop (not on rotation) and every activity it starts (pickers, chooser, permission pages count as a hand-off whose quick return does not lock); the timeout lives in the auth SharedPreferences, not DataStore, because the lock reads it synchronously at start

di: four Hilt modules — AppModule (app-wide singletons), DatabaseModule (Room), DataStoreModule (preferences), SecurityModule (biometric)

ui/component/firstRun: FirstRunScreen replaces MainScreen's content (gate driven by FirstRunViewModel/FirstRunState) until a scan folder is chosen and reachable, the all-files permission is granted and the first scan ran; an unreachable folder (card out) blocks only an empty library. The scan is the existing rebuild (FileLoadingScreenViewModel), its progress the shared common/ScanProgress; this screen is the reference for the look of explanatory screens (logo header, tonal tip card, numbered step cards, inline progress). ScanFolderResolver is the one place that turns the stored folder URI into a path and a ScanFolderStatus

ui/component/auth: AuthGuardScreen wraps protected content, BiometricPromptScreen triggers system prompt, AuthViewModel holds auth state

ui/component/databaseReBuilding: the rebuild screen (ScreenFileLoading), in the first-run style: header explaining a rebuild, a "tags are kept" tip card, the scan folder card (not set / unreachable in error colour, from ScanFolderResolver; checkPathStatus re-runs on resume), the one "Rebuild library" button that starts a rebuild, inline common/ScanProgress and a done line. Nothing else starts a rebuild: the Menu and Settings rows only navigate here (no confirmation dialog, no auto-start); the first-run screen starts the first scan itself. A running sync holds the same repository flag but is not shown as a rebuild here (the button is just disabled); a failed or refused rebuild keeps the screen open with the reason. Two routes: Settings uses `file_loading` (stays open after the rebuild); the Menu uses `file_loading_from_menu` (Screen.FileLoadingFromMenu), which pops back to the Menu once the rebuild it saw running finishes (and sets LIBRARY_REBUILT_KEY on the Menu's SavedStateHandle so the Menu shows a "Library rebuilt" snackbar), so a finished rebuild screen never lingers in the Menu tab's saved back stack

ui/component/menu: MenuScreen — hero "Slideshow all" card, Browse and Tags destination cards (MenuItems.kt), and a Library maintenance group (scan for changes with progress, rebuild — the rebuild row stays enabled during a rebuild so its screen can be reopened) with a footer explaining the two, built from common/GroupedList; must fit one phone screen without scrolling

ui/component/directoriesGrid: album/folder grid — top-level entry point after auth

ui/component/directoriesTree: hierarchical directory browser for nested folder navigation

ui/component/fileList: flat file list within a selected directory. Paged with placeholders, so loaded rows are only a window: anything that must cover every file (select all, the viewer's list, drag-to-select ranges, scroll-to-tagged-file) uses FileListViewModel.allFiles (FileDao.observeFilesExcludingHidden — non-paged twins of the paging queries with identical SQL/order), never peek()/itemSnapshotList. Its FAB's "Play all" selects everything and opens the arg-less `slideshow_all` route (same set: all non-hidden files). After a fast-scroll jump the rows in view are tonal placeholders; if they stay unloaded past PAGING_LOADING_SHOW_DELAY_MS, common/PagingLoadingOverlay shows a loading ring over the list (touch-transparent, so the thumb keeps dragging; PagingVisibility decides with peek, which never triggers a load)

ui/component/viewer: Telegram-style in-app media viewer — tapping an image or video in the file list, search-by-tags results, directories grid/tree (pages through the tapped file's folder, photos then videos) or Tagger (that one file) opens it instead of an external app (audio still goes external; "Open with external app" and Share are in its ⋮ menu). It is a full-window overlay, not a nav route: ViewerOverlay is hosted in MainScreen above the Scaffold so the screen behind stays composed (it shows through during swipe-to-dismiss and scrolls along via FollowViewerScroll in FileList/TagsSearch). Callers use rememberViewerLauncher(), which builds ViewerItems and calls the @Singleton ViewerController (session, current file, fileChanges for screens to reload after a viewer delete/tag — BaseFileSelectionViewModel.reloadAfterViewerChanges). Grid/list/tree/Tagger thumbnails carry Modifier.viewerThumbnail(fileId) (ViewerThumbnailRegistry) so media grows out of and flies back into them; thumbnails are stored aspect-preserving (shorter side 360 px, format version in ThumbnailRepository) and cropped to the box on display, older ones are squashed 150×150 until the next database rebuild, so MediaAspectRatios reads each file's real ratio. Pages: ViewerImagePage (telephoto ZoomableAsyncImage: zoom, fling, rubber-band, tiled large images) and ViewerVideoPage (one shared ViewerPlayer/ExoPlayer, media3-ui-compose PlayerSurface; double-tap sides ±10 s, hold for 2x, videos loop; a tap toggles the bars and the centre play/pause, paused or not, and they auto-hide after 3 s only while a video plays). ViewerChrome (top/bottom bars, tag, delete via ViewerViewModel which extends BaseFileSelectionViewModel) and ViewerThumbnailStrip. Geometry is pure in ViewerTransition (unit-tested). The slideshow's ImageSlide/VideoSlide are separate and untouched

ui/component/slideshow: full-screen media viewer with ImageSlide and VideoSlide, configurable via SlideshowSettingsDialog (including the slide order: shuffled by default, or in the order the caller passed; DataStore slideshow_shuffle). SlideshowScreen itself shows that setup dialog on entry (cancel pops back), so callers never show it. Two entry paths: selection-based callers use navigateToSlideshow, which hands the list (caller's order) to the @Singleton SlideshowMediaHolder and opens the `slideshow?showBottomNav=` route, which carries no uris; SelectedMediaSlideshowViewModel (scoped to that back stack entry, so rotation keeps it) reads it and clears its own hand-over in onCleared, and a slideshow restored after process death finds the holder empty and shows the EmptyState; the Menu's "Slideshow (all)" tile uses the arg-less `slideshow_all` route via AllMediaSlideshowScreen / AllMediaSlideshowViewModel, which load the list from Room. Its tap overlay (SlideshowControlsOverlay: position, prev/next, pause, add tag) and, on a video, the player controls share one visibility in SlideshowScreen: a tap toggles both, they hide after 3 s while the slideshow runs and stay until the next tap while it is paused. Its pause (isSlideshowPaused) holds image/auto-skip/end-of-video advancing and pauses the video; the player's own play/pause button pauses the slideshow too (VideoSlide syncs user play/pause into togglePause). The add-tag dialog only holds the timer, so a video keeps playing on a loop behind it. The overlay's second line under the position counter says what the timer does on the current slide (Paused / Next slide in 5 s / Auto-skip after N s / Plays to the end); there is no always-on status label. While slides are on screen the system bars are hidden (WindowInsetsControllerCompat, BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE) and restored on leave; the overlay pads with statusBarsIgnoringVisibility. An empty slideshow shows an EmptyState with the reason and a back button (straight away when nothing came in, before the setup dialog). SlideshowPhotoGuide is the beginner's card (long press stays on a photo, tap shows the controls), shown in the first 2 slideshows in which a photo is on screen (DataStore counter slideshow_photo_guide_count; "Got it" sets it to the limit)

ui/component/tags/tagger: assign tags to files. A top-bar toggle (persisted, TAGGER_GRID_VIEW) switches the one-file view to a grid of the same filtered files (TaggerGrid); tapping a cell opens it in the one-file view (back returns to the grid), long-press/drag selects, and the SelectionToolbar offers play, add tag, remove tag (tags of all selected files, BaseFileSelectionViewModel.removeTagFromSelectedFiles), delete and select all. TaggerViewModel extends BaseFileSelectionViewModel for this

ui/component/tags/search: browse and filter files by tag

ui/component/tags/manager: Tag Manager — list/search/sort tags; long-press selects (selection is by tagId over all tags) for bulk merge-into / group / delete; per-row overflow menu for single-tag actions

ui/component/settings: iOS-style grouped inset lists (common/GroupedList: GroupedSection/GroupedRow/GroupedSwitch/GroupedChevron) — theme, biometric toggle, PIN, lock timeout, privacy screen (FLAG_SECURE, opt-in, applied in MainActivity before first frame — covers only Keepsake's own windows, not external viewer apps), and backup/restore/rebuild settings (the rebuild row only opens the rebuild screen), with GroupedSection footers for the security group (lock timeout sentence only while a lock is on, privacy screen) and the library group (what a tag backup holds, and that a backup PIN protects the backup file only). Back up tags opens BackupDialog (optional PIN of digits, at least PinManager.MIN_PIN_LENGTH, no maximum, plus confirm; "Remember this PIN on this device"); Restore tags opens a chooser of the backups in the folder (newest first) and, for a protected file, RestorePinDialog — no Settings row of its own, split into ThemeSection / SecuritySection / BackupSection composables plus confirmation dialogs

ui/component/common: shared Compose components — app bars, buttons, text fields, dialogs (add/remove tag, confirm, directory chooser, move conflict), dropdown menus (every dropdown/suggestion row must use CompactDropdownMenuItem — never material3 DropdownMenuItem, whose 48dp rows waste screen space; dp values live in AppConstants), grid/list/tree item renderers (all Coil-based, in items/), FastScroller (draw-phase fast-scroll thumb modifiers for lazy grids/lists) and DragToSelect (long-press + drag range selection: lazy grids, lazy lists — the file lists start it only from a row's left half so tag-chip long presses keep working — and the non-lazy folder screens through DragSelectTargets/dragSelectTarget; file screens use BaseFileSelectionViewModel's start/update/endRangeSelection, the Tag manager its own tag-id set; cells under it take no long-click of their own), ErrorSnackbar (rememberErrorSnackbarState — see "errors" data flow below), GroupedList (Apple-style grouped inset sections, used by Settings and the Menu; GroupedSection takes an optional footer: one or two plain sentences under the card), EmptyState (centred icon, title, hint and optional action for screens with nothing to show: Library, folder tree, tag search before searching, tag manager without tags, empty slideshow), ScanProgress (inline bar, a "what is happening" line from FileRepository.scanStep held at least 1.8 s per line, and a count line, shared by the first-run and rebuild screens; the Menu's sync row shows the same step lines), SelectionIndicator (iOS-style selection circle on grid/list cells), FileNameText (items/: file names and relative paths that don't fit are cut in the middle so the extension stays visible, "holiday_at...mp4"; pure logic in utils/FileNameEllipsis, unit-tested — use it for any new file-name text)

ui/viewmodel: TagsViewModel — small, provides allTags/visibleTags for AddTagDialog's autocomplete (visibleTags) plus suggestedTags/recentTagNames for its one-tap chip row (SuggestedTagChips), loadTagsCommonToFiles() for its "already on" row, and recordRecentTags(). No FileViewModel exists (despite the name suggesting otherwise); each screen below has its own dedicated ViewModel instead.

ui/navigation: MainScreen's scaffold does not inset content for the bottom nav bar — every scrolling screen must end with AppConstants.BOTTOM_NAV_CONTENT_PADDING (contentPadding on lazy lists, padding after verticalScroll) or its last item hides behind the bar. For the same reason a tab screen's Scaffold uses common/BottomNavSnackbarHost (ErrorSnackbar.kt), not a plain SnackbarHost, or its snackbars sit behind the bar. NavGraph defines all routes, BottomNavigationBar for primary navigation, SelectionBackHandler for multi-select back press

ui/base: BaseViewModel/AndroidBaseViewModel provide shared loading state (via internal LoadingStateHelper) plus launchDataLoad. BaseFileSelectionViewModel builds on BaseViewModel and is the real shared core — file/directory selection, tag ops, rename, delete, move, and the errorMessage StateFlow — extended by DirectoriesGridViewModel, DirectoriesTreeViewModel, FileListViewModel, and TagsSearchScreenViewModel. Extend or modify it rather than duplicating its logic in a screen ViewModel. It also owns the open-folder state for the two directory screens (expandedStateMap, directoryFilesMap, refreshDirectoryViews()): the grid and tree ViewModels only override the three onAfter* hooks to call refreshDirectoryViews(), which reloads the directory list and the files of every open folder.

utils: AppConstants, AppLog (Log wrapper — see "logging" below), DateUtils, FileHashUtils (Guava), FileOpenUtils (Intent dispatch, and shareFiles: the system share sheet with FileProvider uris, used by the viewer ⋮ menu and every selection toolbar overflow; files only, at most AppConstants.SHARE_MAX_FILES per share), FilePathUtils, ThumbnailsUtility, UiEvent (one-shot UI event wrapper)

Several screens (TagsSearchScreen, FileListScreen, DirectoriesGridScreen, SettingsScreen) are split across multiple files in their own package/directory — e.g. TagsSearchScreen's search bar, tag chip panel, results grid, top-bar actions, and dialogs each live in their own file alongside TagsSearchScreen.kt. Don't assume a screen's whole UI is in one file; check the directory.

## data flows

media loading: scan-folder walk (java.io.File, not MediaStore) → FileRepository → Room → each screen's own ViewModel (e.g. FileListViewModel) → StateFlow → Compose UI (Coil renders from URI)

slideshow (all media): MenuScreen tile → `slideshow_all` route → AllMediaSlideshowViewModel → FileRepository.getAllFilesExcludingHidden() → toMediaUris() (image/video only, audio excluded) → SlideshowScreen. "Hidden" means the file carries a tag with isHidden = true (see HiddenTagUtils), not a flag on the file

tags (search hides files carrying a hidden tag unless that tag is searched for — TagRepository.searchFilesByTags): TagRepository manages Tag + FileTagCrossRef → TaggerViewModel (assign, via TaggerScreen) / TagsSearchScreenViewModel (query, via TagsSearchScreen); ui/viewmodel/TagsViewModel separately feeds AddTagDialog: autocomplete from visibleTags, one-tap chips = recent tag names (RecentTagsRepository, MRU list in DataStore — no db column) then most-used (TagDao.getMostUsedVisibleTags, counted from FileTagCrossRef); AddTagDialog's confirm records recents for all call sites. Every call site passes targetFileIds (the files the tags go to; empty for a folder selection): the dialog lists the non-hidden tags they all carry at the top as read-only chips (common/ExistingTagChips, "Already on this file" / "On all selected files", nothing when none are shared) and leaves them out of the one-tap chips; TagRepository.getVisibleTagsCommonToFiles computes it from the ids through Room in chunks (pure intersection in data/repository/CommonTags), never from loaded rows

thumbnails: ThumbnailRepository → ThreadSafeLruCache → DirectoryTreeItemCoil / FileGridItemCoil / FileListItemCoil, each overlaying VideoIndicatorBadge (bottom-right play icon) when the file's mimeType is a video — photos get no badge

auth: BiometricAuthManager → AuthViewModel → AuthGuardScreen gates all protected content

db rebuild: the button on the rebuild screen (or the first-run scan step) → FileLoadingScreenViewModel.scanHiddenFolder triggers a full scan-folder rescan → repopulates Room (tags survive: see docs/data-layer.md) → emits completion to unblock navigation

tag backup: Settings → SettingsViewModel → TagBackupRepository.backup (TagBackupDao.snapshot → TagBackupFormat.encodeFile, PIN envelope if given → new dated file in the backup folder → read back and decode → success; BackupPinStore remembers or forgets the PIN) / restore (listBackups → readBackup decodes fully, asks for the PIN if the header says so → TagBackupDao.replaceAll in one transaction). No automatic backup. Never log the PIN, key, content or file names

sync new files: Menu tile → FileLoadingScreenViewModel.syncNewFiles → FileRepository.syncScanFolder (stat-only walk → SyncPlanner → SyncDao.applySync in one transaction) picks up added/removed/moved files without clearing anything; moved files keep their row so tags and thumbnails stay attached. See docs/data-layer.md

folder move/rename/delete: DirectoryRepository renames on disk, then rewrites uri/parentUri/relativePath of every directory and file row in the subtree in one Room transaction (DirectoryDao.applyRelocation) and rolls the disk rename back if that fails. File rows are updated in place, never re-created, so fileId-keyed tags and thumbnails stay attached. Moving a folder into itself is refused. A move (files or folders) whose name is taken in the destination is asked about first, before anything moves: BaseFileSelectionViewModel lists the destination (DirectoryRepository.getDestinationEntries: disk plus rows), data/repository/move/MoveConflictPlanner (pure, unit-tested) gives the next clash or the steps, and common/dialogs/MoveConflictDialog (hosted by the four move screens through MoveConflictDialogHost) offers keep both ("name (n).ext", next free number, names compared ignoring case), replace (a file over a file only, behind a confirmation naming it and its tags), skip, cancel and apply-to-all; folders are never replaced or merged. FileRepository.replaceFile sets the existing file aside, moves the incoming one in, deletes the replaced row and its tag links and moves the incoming row in one transaction (FileDao.replaceFileAt), and only then deletes the set-aside file and its thumbnail; a replaced copy with the same fileId keeps the shared tags. Every move path still refuses to land on a taken name. Delete removes the subtree's rows, tag links and thumbnails for entries that are really gone. After any of these the base ViewModel remaps/forgets the open-folder uris and calls the onAfter* hook.

cache invalidation: CacheEvents flow signals consumers to evict/reload on file operations

errors: repository failures (delete/move/rename/tag ops) propagate as thrown exceptions → BaseFileSelectionViewModel catches into its errorMessage StateFlow → screens call rememberErrorSnackbarState() (ui/component/common/ErrorSnackbar.kt) to show a Snackbar and clear it. User-facing text lives in res/values/strings.xml (sentence case); view models that are not AndroidViewModels get it through utils/AppStrings. The error text can carry file names, so it is not logged

logging: utils/AppLog wraps android.util.Log — d/i/w no-op in release (BuildConfig.DEBUG gated), e always logs (no crash-reporting/analytics pipeline exists, so it only ever reaches the device's own logcat). Most files route through it via `import app.keepsake.gallery.utils.AppLog as Log`, so call sites still read `Log.d(...)`/`Log.e(...)`. The auth-flow files use it too and log no auth outcomes or state; keep it that way.

## current state

v0.3.0, active development; 0.3.0 is the first public release. User-facing name is Keepsake, the applicationId is `io.github.bluewisp7.keepsake` (it matches the public GitHub identity, so it needs no domain), and the code package and namespace stay `app.keepsake.gallery` (database version 5 is the baseline). Core browse, tag, and auth flows are built and stable. Slideshow and settings are present. No network code exists anywhere. If IMPROVEMENTS.md is present, it tracks tech debt, accepted-risk decisions, and what's already been cleaned up — check it before assuming something listed there is still broken.

## private journal

If a `JOURNAL.md` exists in the repo root, it is the maintainer's private, untracked journal: decisions, release plans and notes for the maintainer and their agents. Read it at the start of work; it overrides this file where they differ. Add an entry there for every new decision. Never commit it, never quote it in tracked files, commit messages or anything published.

## how to verify

```
./gradlew test
./gradlew assembleDebug
```

## ci and releases

- CI runs on GitHub only (`.github/workflows/ci.yml`): `./gradlew test assembleRelease` on every pull request and every push to main, with the actions pinned to a commit. Dependabot (`.github/dependabot.yml`) opens weekly Gradle and actions updates, with Room held back on purpose. GitLab is a mirror for downloads and has no CI (its shared runners need an account verification the maintainer chose not to do), and no Dependabot.
- `origin` pushes to both hosts, so one `git push origin` keeps them in sync. A pull request merged on a host's web page reaches the other only after a local `git pull` and `git push origin`.
- Releases: `scripts/release.sh X.Y.Z` (see its header). It builds and signs locally with the release keystore, refuses an APK that is not signed with the key whose fingerprint is in README.md, tags, pushes, and publishes the release and its checksum on both hosts. `--dry-run` stops before anything is tagged or published. The release key and the API tokens never go into CI or the repo.
- Release notes: the fastlane changelog for the versionCode, then `scripts/release-notes.sh` (commits since the last tag grouped by conventional-commit type with emojis: new, fixes, faster, the rest under "Under the hood"), so commit subjects are what users read.
- `.github/workflows/release-verify.yml` runs on every pushed `v*` tag (or by hand for an older tag): it rebuilds the unsigned release APK from the tag, waits for the published APK and runs `apksigcopier compare`; on a match it adds a "Reproducible build" line to the GitHub release. It holds no key and no token beyond its own GITHUB_TOKEN.
- AGP stamps the git commit into the APK, so a release must be built from the commit it is tagged at (the script does); that is what keeps the F-Droid style reproducible check passing.

## commits

- One logical change per commit. Never bundle a version bump with a feature or fix.
- Conventional commits, lowercase, imperative or descriptive: `feat: …`, `fix: …`, `docs: …`, `test: …`, `chore: …`, `refactor: …`. No version numbers in feature/fix subjects.
- AI-assisted commits end with the trailer `Assisted-by: Claude (Anthropic)` (and the Co-Authored-By line). AI agents commit unsigned (`git commit --no-gpg-sign`); never sign with a personal key.
- Docs updates that describe a feature (this file) go in their own `docs:` commit unless they are a one-line part of the change itself.
- Version bump: its own commit after the commits it releases, subject `chore: up version to X.Y.Z`, body only the trailers, touching exactly three lines: `versionName` in `app/build.gradle`, `versionName` in `version.properties`, and the version at the start of "current state" above. `versionCode` is never edited by hand: `app/build.gradle` derives it from `versionName` (X.Y.Z → X*10000 + Y*100 + Z, so 0.3.0 is 300).

## constraints

- Room is on 2.8.5 via KSP — past bumps have broken kspDebugKotlin, so re-run `./gradlew assembleDebug` after any Room version change before trusting it
- Jetpack Compose only — no XML layouts
- JetBrains IDE only (Android Studio / IntelliJ)
- No external network calls — all operations are local
- No personal identifiers (names, emails, usernames, account handles, employer, home-folder or other local paths, device names, SD-card volume ids) in code, tests, comments, docs, commit messages or screenshots. Storage paths come from the user's scan folder, never from constants
- Biometric and AuthRepository are security-critical — treat any change as high risk
- DirectoriesGridViewModel, DirectoriesTreeViewModel, FileListViewModel, and TagsSearchScreenViewModel each extend BaseFileSelectionViewModel for shared selection/tag/rename/delete/move logic — extend or modify the base, don't duplicate it in a screen ViewModel

## release build rules

Do not undo these: `allowBackup="false"` (the Room database holds tags and file names and must not reach a cloud backup); release signing is optional (a build with no keystore configured must still work, for reproducible F-Droid/IzzyOnDroid builds); no dependency metadata in the APK; no `INTERNET` permission and no other network permission (`ACCESS_NETWORK_STATE`, which media3 merges in, is removed with `tools:node="remove"`); no media permissions and no runtime permission request at startup: files are read through `MANAGE_EXTERNAL_STORAGE`, which the first-run screen explains (`USE_FINGERPRINT`, merged by androidx.biometric for Android 8 and older, is removed the same way). The release APK holds exactly MANAGE_EXTERNAL_STORAGE, USE_BIOMETRIC, WAKE_LOCK (media3, screen on during video) and the app-private DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION; the README lists them; no Google Fonts or other network-backed dependency; `versionCode` derived from `versionName`. The Room baseline is version 5 with `app/schemas/.../5.json` committed and no destructive fallback: every schema change ships a real `Migration` plus a test in `MigrationTest`, because a wipe would delete users' tags (tags exist only in Room).

## never do

- Add XML layouts or Views alongside Compose
- Log image URIs, file paths, or biometric results — route new logging through utils/AppLog (see "logging" data flow above) so it no-ops in release, and never log an auth outcome or state
- Introduce network access of any kind without explicit task
- Modify auth flow (BiometricAuthManager, AuthRepository, AuthViewModel, AuthGuardScreen, BiometricPromptScreen, BiometricPromptUtils) outside a task that specifically names it
- Push to any branch unless asked
- Touch `~/.ssh`, `gh` logins, git remotes or signing keystores
