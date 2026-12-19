# Keepsake data layer

Reference for anyone (human or AI agent) about to touch the scan folder, file handling, database, thumbnails or backups. Written from the code as of v0.2.9 (2026-12-16), updated for the release blockers fixes (same day). Paths are relative to `app/src/main/java/app/keepsake/gallery/`.

## The owner's position

This is the owner's review, and it is binding:

- **Rebuild DB is a routine action, not a rare repair.** He rebuilds often. Anything that makes a rebuild slower, riskier or lossy is a regression.
- **The scan folder, the file system handling, the database and the backups are the base of the app.** "The complicated file system and database that keeps stuff and backups" exists so his files and tags are never lost.
- **Changes here need the most care and his explicit go-ahead.** Don't fold a data-layer change into an unrelated task.
- **Before risky database work he backs up his tags.** He did so on 2026-12-16 before allowing the auto-backup and incremental-sync work.

## Files

| Area | Files |
|---|---|
| Schema | `data/database/AppDatabase.kt`, `data/database/entity/*` |
| DAOs | `data/database/dao/FileDao.kt`, `DirectoryDao.kt`, `TagDao.kt`, `FileTagCrossRefDao.kt`, `TagGroupDao.kt`, `FileHashCacheDao.kt`, `FileDaoExtensions.kt` |
| Migrations | `data/database/DatabaseMigrations.kt` (used by `di/DatabaseModule.kt`), exported schemas in `app/schemas/` |
| Repositories | `data/repository/FileRepository.kt`, `DirectoryRepository.kt`, `TagRepository.kt`, `ThumbnailRepository.kt`, `FileHashRepository.kt` |
| Hashing | `utils/FileHashUtils.kt` |
| Thumbnails on disk | `utils/ThumbnailsUtility.kt`, `utils/AppConstants.kt` |
| Caches | `data/cache/CacheManager.kt`, `CacheEvents.kt`, `ThreadSafeLruCache.kt` |
| Rebuild UI | `ui/component/databaseReBuilding/FileLoadingScreen.kt`, `FileLoadingScreenViewModel.kt`, `ui/component/menu/MenuScreen.kt` (Rebuild DB tile) |
| Backup UI, folder pickers | `ui/component/settings/SettingsViewModel.kt`, `BackupSection.kt`, `dialogs/BackupConfirmationDialogs.kt` |

Note: despite older wording elsewhere, files are **not** read through MediaStore. The scan walks the scan folder with `java.io.File` (the app holds `MANAGE_EXTERNAL_STORAGE`).

## Schema

`AppDatabase` is version **5**, database file `file_tree_database`, `exportSchema = true` (KSP arg `room.schemaLocation` = `app/schemas`; `app/schemas/<AppDatabase>/5.json` is committed and is the baseline).

| Table | Key | Notes |
|---|---|---|
| `files` (`FileEntity`) | `fileId` (content hash) | unique index on `(parentUri, name)`. Columns: uri, name, mimeType, parentUri, relativePath, createdTime, modifiedTime, size. createdTime and modifiedTime are both `File.lastModified()`. |
| `directories` (`DirectoryEntity`) | `uri` (absolute path) | parentUri, name, times. `subDirectories`/`files` are `@Transient`, not stored. |
| `tags` (`TagEntity`) | `tagId` autoincrement | tagName, isHidden, isCategory |
| `file_tag_cross_ref` | `(fileId, tagId)` | **only FK is `tagId → tags` with CASCADE.** No FK to `files`. |
| `tag_group_cross_ref` | `(categoryTagId, memberTagId)` | both FKs to `tags`, CASCADE |
| `file_hash_cache` | `cacheKey` = `"<absolutePath>-<lastModified>"` | hash string |

Migrations in `DatabaseMigrations`: `MIGRATION_2_3` (tags.isHidden), `MIGRATION_3_4` (index on `file_tag_cross_ref.tagId`), `MIGRATION_4_5` (tags.isCategory + tag_group_cross_ref), so installs on versions 2, 3 and 4 migrate to 5 with their tags. **There is no destructive fallback.** The one exception is `fallbackToDestructiveMigrationFrom(true, 1)`: version 1 came from early builds that were never distributed and has no recoverable schema. A future version bump without a migration fails loudly instead of wiping tags. `MigrationTest` checks the exported 5.json through `MigrationTestHelper` and opens hand-built databases of versions 1 to 4 through the real `DatabaseModule`. Any new schema change must still ship a real `Migration` and a test (see rules below).

## fileId: identity by content

`FileRepository.scanFolderRecursively` calls `FileHashRepository.getFileHash(file)` for each file:

1. In-memory `CacheManager` hash cache, key `"<absolutePath>-<lastModified>"`.
2. Room `file_hash_cache`, same key.
3. Otherwise `FileHashUtils.calculateFileHash`: MurmurHash3 128-bit over the **first 1 MB and last 1 MB** (`PARTIAL_HASH_SIZE`). Files of 2 MB or less are hashed whole, zero-padded to a 2 MB buffer. The result is stored in both caches.

Consequences:

- The same bytes give the same `fileId` wherever the file lives. Tags (`file_tag_cross_ref.fileId`) and thumbnails (`<fileId>-thumbnail.webp`) are keyed by it, so they survive rebuilds, renames and moves done outside the app.
- **Partial hashing is accepted risk** (IMPROVEMENTS.md "9. Partial file hashing"): two files that differ only in the middle collide. Changing the algorithm would change every `fileId` and orphan all tags, thumbnails and backups. Don't touch `FileHashUtils.kt`, not even to move the constant.
- Byte-identical copies share one `fileId`. `insertFiles` is `REPLACE`, so only one row survives a scan and the other copy is invisible in the app.
- `file_hash_cache` is never cleared. `FileHashRepository.clearAllCaches()` exists but nothing calls it, and `clearDatabase` clears only the in-memory cache. That's why a repeat rebuild is fast: unchanged path + mtime means no file reads. A file that moved or whose mtime changed is re-hashed (2 MB read at most). Stale keys pile up but are harmless.

## Scan folder

- Picked in Settings with the system folder picker. `SettingsViewModel.setScanFolderPath(uri)` stores the tree URI string in DataStore under `scan_folder_path` (null clears it).
- `ScanFolderResolver` is the one place that reads it and converts it with `FilePathUtils.uriToFilePath` (SAF tree document id → `/storage/emulated/0/...` for `primary:`, `/storage/<volume id>/...` for an SD card or SSD). `getStatus()` gives `NotSet`, `Unavailable` (set, but nothing readable there, e.g. the card is out) or `Available(path)`. The rebuild and sync flows report the first two as messages instead of throwing, and `ui/component/firstRun` shows the setup screen: it blocks the app when no folder is set, the all-files permission is missing, or an empty library was never scanned or its folder is out. There is no fallback folder.
- Everything under it is scanned recursively, dot-files and dot-folders included.

## Rebuild DB, step by step

Entry points: the Menu tile (`MenuScreen`, confirm dialog → navigate to `Screen.FileLoading` → `scanHiddenFolder()`), the button on `FileLoadingScreen`, and Settings. All call `FileRepository.rebuildDatabase(folderPath)`:

1. **Guard**: `_isRebuilding.compareAndSet(false, true)`. A second call while one is running returns immediately. Screens show busy state from `isRebuilding`.
2. `ThumbnailRepository.clearIfFormatOutdated()`: if DataStore `thumbnail_format` < `CURRENT_THUMBNAIL_FORMAT` (3), it deletes every thumbnail once and stores 3.
3. `clearDatabase()`: `fileDao.clearAllFiles()`, `directoryDao.clearAllDirectories()`, `cacheManager.clearAllCaches()` (emits `AllCachesCleared`). Errors are logged, not thrown.
4. `scanHiddenFolder(folderPath)`: counts files for progress (`totalFiles`), walks the tree building `FileEntity`/`DirectoryEntity` lists **in memory**, hashes each file and generates its thumbnail if missing (skipped when `<fileId>-thumbnail.webp` exists), then inserts all directories and all files at the end (`REPLACE`).
5. `finally`: `_isRebuilding = false`.

What is **not** cleared: `tags`, `file_tag_cross_ref`, `tag_group_cross_ref`, `file_hash_cache`, thumbnails (unless the format is outdated). The cross-ref's only FK cascades from `tags`, so deleting all files deletes no tag links. When the scan finds the same content again, it gets the same `fileId` and its tags reappear.

Safety properties:

- An interrupted rebuild loses no tags. It leaves `files`/`directories` empty (or never filled), and rerunning fixes that.
- It's not one transaction: screens see an empty gallery between step 3 and the final insert.
- Links for files that are gone stay as orphan rows in `file_tag_cross_ref`. They're harmless, reattach if the file comes back, and are included in backups.
- Thumbnails of files that are gone are never pruned by a rebuild.

## Sync new files

The routine, lighter alternative to Rebuild DB: Menu tile "Sync new files" → `FileLoadingScreenViewModel.syncNewFiles()` → `FileRepository.syncScanFolder(folderPath, confirmMassRemoval)`. Design and test oracle: `docs/plan-incremental-sync.md`. Rebuild is unchanged and stays the full reset (thumbnail format bump, bad state, new scan folder).

- **Invariant**: afterwards `files` and `directories` hold what a rebuild would produce, except that byte-identical duplicates keep the existing row. `tags`, `file_tag_cross_ref`, `file_hash_cache` and thumbnails are never cleared; a gone file keeps its tag links and thumbnail.
- **Flow**: refuse if a rebuild or sync is running (shares `_isRebuilding`, plus `isSyncing`) or the scan folder is missing, not a directory or unlistable → stat-only walk (`DiskEntry`, no reads; folders whose `listFiles()` is null go to `unreadableDirs`) → `SyncPlanner.plan` against `fileDao.getAllFiles()` → mass-removal guard → missing thumbnails (4 at a time) → `SyncDao.applySync` (one `@Transaction`: deletes, then moves and updates, then inserts, then directories replaced) → `cacheManager.clearAllCaches()`.
- **Hashing** only for new or size/mtime-changed paths (`FileHashRepository.getFileHash`, algorithm untouched). A new path whose hash matches a row whose path is gone is a **move**: that row is updated in place, so `fileId`, tags and thumbnail stay. Unchanged library = zero file reads.
- **Never removed**: rows under a folder that could not be listed (an unmounted card must not look like "everything deleted").
- **Mass-removal guard**: more than 50% of rows and more than 100 files → nothing is written and the UI asks first (`needsConfirmation`, `pendingMassRemoval`).
- **Row building** is shared with the rebuild: `buildFileEntity` / `DiskEntry.toEntity`, `buildDirectoryEntity` in `FileRepository.kt` / `SyncPlanner.kt`. Change both paths together or not at all.
- **Tests**: `SyncPlannerTest` (pure, incl. randomized oracle vs rebuild), `SyncDaoTest` (Robolectric + in-memory Room: ordering, tag links, rollback), `FileRepositorySyncTest`. Unit tests run on a Java 17 launcher because Robolectric's SDK 34 needs it.

## Folder move / rename / delete

`DirectoryRepository` (called through `BaseFileSelectionViewModel`):

- **Rename / move** (`renameDirectory`, `moveDirectory` → `relocateDirectory`): it refuses a missing source or destination, an invalid name, moving into itself (`isSameOrInside`) and an existing target name. It computes `DirectoryRelocation`/`FileRelocation` for the whole subtree (`DirectoryDao.getDirectorySubtree` / `getFilesInSubtree`, prefix match on `uri + "/"` via `substr`, not `LIKE`), renames on disk, then calls `DirectoryDao.applyRelocation` (`@Transaction`). If that throws, it renames back on disk and throws "Folder change rolled back". File rows are updated in place and `fileId` is never touched, so tags and thumbnails stay attached.
- **Delete** (`deleteDirectory`): deletes on disk, then removes rows, tag links and thumbnails only for entries that are really gone, in chunks of `DELETE_CHUNK_SIZE` through `DirectoryDao.deleteEntries` (`@Transaction`: links → files → directories). A partial failure throws.
- Single files (`FileRepository.renameFile` / `moveFile` / `deleteFile`): rename or move on disk → update the row → roll the disk change back if the DB update fails. `deleteFile` removes the file, its links, its row and its thumbnail.
- **Name clashes on move** (approved data-layer change, 2026-12-19): nothing is overwritten silently; every move path (`moveFile`, `replaceFile`, `moveDirectory`) still refuses to land on a name that exists on disk. Before anything moves, `BaseFileSelectionViewModel` reads `DirectoryRepository.getDestinationEntries` (disk entries plus rows, since a stale row still holds its `(parentUri, name)`), and `move/MoveConflictPlanner` (pure, `MoveConflictPlannerTest`) asks per clash: keep both (`name (n).ext`, compared ignoring case as shared storage does), replace, skip, or cancel. Cancel happens before any disk change. Each executed item is its own disk-then-Room step with rollback, so a failure halfway leaves earlier items moved and the library consistent.
  - **Replace** is only a file over a file that was already there (never a folder, never another item of the same move). `replaceFile` renames the existing file to `.keepsake-replacing-<n>` in the destination, moves the incoming file in, then `FileDao.replaceFileAt` (`@Transaction`) deletes the replaced row and its tag links and updates the incoming row in place. Only after that commit are the set-aside file and the replaced thumbnail deleted. If the move or Room fails, both files go back. If the replaced file shares the incoming `fileId` (identical bytes: it has no row of its own), no links or thumbnail are removed. A crash between the commit and the delete leaves a `.keepsake-replacing-*` file that the next scan lists.
  - **Folders**: keep both (relocation under the free name) or skip. Replacing or merging a subtree is deliberately not offered.
  - Tests: `FileRepositoryMoveTest` (Robolectric + in-memory Room + temp folder: keep both, replace, identical copy, skip, refusals, rollbacks, folder keep both).
- `relativePath` is always relative to the scan folder: the scan, sync, single-file rename/move and folder relocation all call `FilePathUtils.getRelativePath(absolutePath, scanFolderPath)`, and the scan folder comes from `ScanFolderResolver` (DataStore `scan_folder_path` → `uriToFilePath`). Rows written before this by a single-file move or rename may hold a storage-root-relative or absolute path; the next rebuild normalises them. New code that writes rows must use the same function.

## Thumbnails

- Stored in app-private `filesDir/thumbnails/<fileId>-thumbnail.webp`, WebP quality 80 (`ThumbnailsUtility.saveThumbnailToInternalStorage`). `clearAllThumbnails` also removes legacy PNGs.
- Format 2 (`ThumbnailRepository.CURRENT_THUMBNAIL_FORMAT`): aspect-preserving, shorter side `AppConstants.THUMBNAIL_SHORT_SIDE_PX` = 360 px, cropped to the box on display. Format 1 thumbnails were squashed 150×150. Bumping the format makes the next rebuild regenerate everything, which is slow.
- Video frame (`ThumbnailsUtility.generateVideoThumbnail`): a fixed point between 10% and 90% of the duration, derived from `fileId.hashCode()` (stable per file, avoids black first frames). It uses `OPTION_CLOSEST_SYNC` and falls back to frame 0.
- Generation happens only during the scan, and only when the file is missing (`thumbnailExists`).

## Caches and CacheEvents

`CacheManager` (`@Singleton`) holds LRU file lists (50), directory lists (20), a directory→files map, and the in-memory hash map. Operations emit `CacheEvent`s on a `SharedFlow` (`FilesUpdated/Invalidated`, `DirectoriesUpdated/Invalidated`, `DirectoryFilesUpdated/Invalidated`, `AllCachesCleared`). `invalidateFileOperation(file, FileOperation.Deleted|Moved|Renamed|Tagged)` is called after single-file operations. Today nothing outside `data/cache` collects `cacheEvents`. Screens refresh through Room `Flow`/`PagingSource` invalidation and their own reloads (`refreshDirectoryViews`, `reloadAfterViewerChanges`). Anything that changes `files`/`directories` outside these paths (sync does) must call `clearAllCaches()` or the matching invalidation, or screens show stale lists.

## Tag backup / restore

`TagRepository.backupTagsAndCrossRefs` / `restoreTagsAndCrossRefs`, driven by `SettingsViewModel`.

- **Location**: a user-picked SAF tree URI stored in DataStore `backup_directory` (`setBackupDirectory`). It's a shared-storage folder, not app-private data, so it isn't removed with the app's data.
- **Format**: two Gson JSON files, `tags_backup.json` (`List<TagEntity>`: tagId, tagName, isHidden, isCategory) and `cross_refs_backup.json` (`List<FileTagCrossRef>`: fileId, tagId). One fixed pair, so each backup overwrites the last.
- **Overwrite confirmation**: `initiateBackup()` checks `hasExistingBackup`. If both files exist, it shows `BackupConfirmationDialogs` with `getBackupInfo` (tags file `lastModified`, both sizes). Otherwise it writes directly. Writing (`saveFileWithOverwrite`) deletes the old file, then `createDocument` + write.
- **Restore**: confirmation dialog first. It reads both files, parses with Gson **before** touching data, then `fileTagCrossRefDao.clearAll()`, `tagDao.clearAll()`, `insertTags`, `insertFileTagCrossRefs`. tagIds are restored as-is, so links stay consistent.
- **Failures distinguished** (IMPROVEMENTS.md item 12): returns `false` for no directory set, an unresolvable URI, or (restore) missing/empty files. Throws `FileNotFoundException` (destination missing or inaccessible), `IOException` (I/O), and on restore `JsonSyntaxException` (corrupt file). `SettingsViewModel` toasts `e.message`.

Known gaps (verified in code, not yet tracked in IMPROVEMENTS.md):

1. **Category memberships are not backed up.** `tag_group_cross_ref` isn't written, and restore's `tagDao.clearAll()` cascades into it, so a restore leaves every category empty (the `isCategory` flag survives).
2. **Restore is not one transaction.** If it fails after the clears, tags are gone until the next restore.
3. **Overwrite deletes before writing.** A failure between delete and write leaves no backup. The two files are written separately and can end up from different moments.
4. **`createDocument` returning null is silent.** `saveFileWithOverwrite` returns and the backup reports success with no file written.

`docs/plan-auto-tag-backup.md` addresses 1, 3 and 4 (and 2 for restore).

## Rules for agents

- **Get the owner's explicit go-ahead** for any change to schema, hashing, the scan, rebuild, relocation, thumbnails' naming or format, or backup/restore. Don't fold it into another task.
- **Never change** `FileHashUtils.kt`, the `fileId` derivation, the thumbnail file name pattern, or the backup file names/JSON shape without a planned migration that remaps all of them.
- **Never add a foreign key from `file_tag_cross_ref` to `files`.** It would make every rebuild delete all tag links (`clearAllFiles` would cascade).
- **Schema changes**: bump `AppDatabase.version`, add a real `Migration` to `DatabaseMigrations.ALL` (there is no destructive fallback), commit the new `app/schemas/.../<version>.json` the build generates, extend `MigrationTest`, and make sure the owner has a fresh tag backup first. Run `./gradlew assembleDebug` after (KSP has broken on Room changes before).
- File rows are **updated in place** on moves/renames, never deleted and re-inserted.
- Disk change first, DB second, roll the disk back if the DB update fails. Wrap multi-row DB changes in `@Transaction`, with lists chunked under SQLite's variable limit.
- After changing `files`/`directories` rows, invalidate `CacheManager`.
- Don't log paths, URIs or file names (use `AppLog`; see CLAUDE.md).
- Don't inspect the database, logs or vault on the phone. Diagnose from code.
- **Test**: `./gradlew test` (JVM unit tests in `app/src/test/kotlin`, JUnit4 + MockK/Mockito) and `./gradlew assembleDebug`. DAO tests use `androidx.room:room-testing` + Robolectric (see `SyncDaoTest`). Keep new logic in pure functions where possible so it can be unit-tested without Room.
