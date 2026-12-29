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
| What the lists show | `data/repository/LibraryFiles.kt` (the library's files plus unlocked encrypted ones, merged in memory), `FileListPagingSource.kt`, `utils/EncryptedFiles.kt` |
| Encrypted folder | `data/repository/EncryptedItemRepository.kt` (moves in and out, the open list), `data/encrypted/EncryptedFolderStore.kt` (items on disk), `EncryptedDisk.kt` (every change on disk), `EncryptedFileFormat.kt`, `EncryptedItemMetadata.kt`, `EncryptedKeyFile.kt` |
| Thumbnails on disk | `utils/ThumbnailsUtility.kt`, `utils/AppConstants.kt` |
| Caches | `data/cache/CacheManager.kt`, `CacheEvents.kt`, `ThreadSafeLruCache.kt` |
| Rebuild UI | `ui/component/databaseReBuilding/FileLoadingScreen.kt`, `FileLoadingScreenViewModel.kt`, `ui/component/menu/MenuScreen.kt` (Rebuild DB tile) |
| Tag backup | `data/backup/TagBackupRepository.kt` (SAF I/O, backup, restore), `TagBackupFormat.kt` (JSON, file names), `TagBackupCrypto.kt` (PIN envelope), `BackupPinStore.kt` (remembered PIN), `data/database/dao/TagBackupDao.kt` |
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

Merging tags (`TagDao.mergeTags`, one `@Transaction` for the whole batch) copies the source tags' links to the target and deletes the source tags. Their group memberships go with them through the cascade; the target does not take them over.

Migrations in `DatabaseMigrations`: `MIGRATION_2_3` (tags.isHidden), `MIGRATION_3_4` (index on `file_tag_cross_ref.tagId`), `MIGRATION_4_5` (tags.isCategory + tag_group_cross_ref), so installs on versions 2, 3 and 4 migrate to 5 with their tags. **There is no destructive fallback.** The one exception is `fallbackToDestructiveMigrationFrom(true, 1)`: version 1 came from early builds that were never distributed and has no recoverable schema. A future version bump without a migration fails loudly instead of wiping tags. `MigrationTest` checks the exported 5.json through `MigrationTestHelper` and opens hand-built databases of versions 1 to 4 through the real `DatabaseModule`. Any new schema change must still ship a real `Migration` and a test (see rules below).

## fileId: identity by content

`FileRepository.scanFolderRecursively` calls `FileHashRepository.getFileHash(file)` for each file:

1. In-memory `CacheManager` hash cache, key `"<absolutePath>-<lastModified>"`.
2. Room `file_hash_cache`, same key.
3. Otherwise `FileHashUtils.calculateFileHash`: MurmurHash3 128-bit over the **first 1 MB and last 1 MB** (`PARTIAL_HASH_SIZE`). Files of 2 MB or less are hashed whole, zero-padded to a 2 MB buffer. The result is stored in both caches.

Consequences:

- The same bytes give the same `fileId` wherever the file lives. Tags (`file_tag_cross_ref.fileId`) and thumbnails (`<fileId>-thumbnail.webp`) are keyed by it, so they survive rebuilds, renames and moves done outside the app.
- **Partial hashing is accepted risk** (IMPROVEMENTS.md "9. Partial file hashing"): two files that differ only in the middle collide. Changing the algorithm would change every `fileId` and orphan all tags, thumbnails and backups. Don't touch `FileHashUtils.kt`, not even to move the constant.
- Byte-identical copies share one `fileId`. `insertFiles` is `REPLACE`, so only one row survives a scan and the other copy is invisible in the app. Deleting the copy that has the row moves the row to another one, see "Deleting one of several identical copies".
- `file_hash_cache` is never cleared. `FileHashRepository.clearAllCaches()` exists but nothing calls it, and `clearDatabase` clears only the in-memory cache. That's why a repeat rebuild is fast: unchanged path + mtime means no file reads. A file that moved or whose mtime changed is re-hashed (2 MB read at most). Stale keys pile up but are harmless.

## Scan folder

- Picked in Settings with the system folder picker. `SettingsViewModel.setScanFolderPath(uri)` stores the tree URI string in DataStore under `scan_folder_path` (null clears it).
- `ScanFolderResolver` is the one place that reads it and converts it with `FilePathUtils.uriToFilePath` (SAF tree document id → `/storage/emulated/0/...` for `primary:`, `/storage/<volume id>/...` for an SD card or SSD). `getStatus()` gives `NotSet`, `Unavailable` (set, but nothing readable there, e.g. the card is out) or `Available(path)`. The rebuild and sync flows report the first two as messages instead of throwing, and `ui/component/firstRun` shows the setup screen: it blocks the app when no folder is set, the all-files permission is missing, or an empty library was never scanned or its folder is out. There is no fallback folder.
- Everything under it is scanned recursively, dot-files and dot-folders included, except the encrypted folder.
- **Encrypted folder** (`EncryptedFolder.DIR_NAME`, approved data-layer change, 2026-12-29): a directory with this name, at any depth and in any case, is never entered or listed, so neither it nor its content gets a row. The rules are in `data/repository/EncryptedFolderRules.kt`:
  - The three walks (`walkScanFolder` for sync and the new-files check, `countFilesRecursively` and `scanFolderRecursively` for the rebuild) all list through `listForScan`. A new walk must too, or sync and rebuild disagree.
  - Rows an older version made for files in it go with the next sync or rebuild, like those of any file that is gone.
  - No file or folder can be renamed to its name and no folder moved onto it (`ReservedNameException`). It cannot be a source or destination of a move (`FileNotFoundException`), `getDestinationEntries` leaves it out, `FileCopyFinder` never moves a row to a copy in it, and as a scan folder it counts as unavailable.
  - `deleteDirectory` first walks the folder and refuses (`HoldsEncryptedFilesException`, nothing deleted) when the encrypted folder is anywhere in it, because the library does not show what would be lost. Moving or renaming a folder that contains it is allowed: that destroys nothing.
  - Tests: `EncryptedFolderHiddenTest`.

## Rebuild DB, step by step

Entry points: the Menu tile (`MenuScreen`, confirm dialog → navigate to `Screen.FileLoading` → `scanHiddenFolder()`), the button on `FileLoadingScreen`, and Settings. All call `FileRepository.rebuildDatabase(folderPath)`:

1. **Guard**: `isLibraryBusy.compareAndSet(false, true)`, one flag shared by rebuild, sync and batches of the encrypted folder (`withoutScans`). A second rebuild returns immediately; while a batch runs it throws `LibraryBusyException`. Screens show busy state from `isRebuilding`, which a batch does not set.
2. `ThumbnailRepository.clearIfFormatOutdated()`: if DataStore `thumbnail_format` < `CURRENT_THUMBNAIL_FORMAT` (3), it deletes every thumbnail once and stores 3.
3. `clearDatabase()`: `fileDao.clearAllFiles()`, `directoryDao.clearAllDirectories()`, `cacheManager.clearAllCaches()` (emits `AllCachesCleared`). Errors are logged, not thrown.
4. `scanHiddenFolder(folderPath)`: counts files for progress (`totalFiles`), walks the tree building `FileEntity`/`DirectoryEntity` lists **in memory**, hashes each file and generates its thumbnail if missing (skipped when `<fileId>-thumbnail.webp` exists), then inserts all directories and all files at the end (`REPLACE`).
5. `finally`: `_isRebuilding = false`, `isLibraryBusy = false`.

What is **not** cleared: `tags`, `file_tag_cross_ref`, `tag_group_cross_ref`, `file_hash_cache`, thumbnails (unless the format is outdated). The cross-ref's only FK cascades from `tags`, so deleting all files deletes no tag links. When the scan finds the same content again, it gets the same `fileId` and its tags reappear.

Safety properties:

- An interrupted rebuild loses no tags. It leaves `files`/`directories` empty (or never filled), and rerunning fixes that.
- It's not one transaction: screens see an empty gallery between step 3 and the final insert.
- Links for files that are gone stay as orphan rows in `file_tag_cross_ref`. They're harmless, reattach if the file comes back, and are included in backups.
- Tag counts leave those links out (approved data-layer change, 2026-12-29): `FileTagCrossRefDao.getFileCountPerTag` and `TagDao.getMostUsedVisibleTags` count only links whose `fileId` has a row in `files`. A tag with only orphan links comes back with a count of 0, a tag without any link has no entry. The Tag Manager's "Unused" filter means the second, so tags of files that are only out of reach are not offered for clean-up. Tests: `TagFileCountTest`.
- Thumbnails of files that are gone are never pruned by a rebuild.

## Sync new files

The routine, lighter alternative to Rebuild DB: Menu tile "Sync new files" → `FileLoadingScreenViewModel.syncNewFiles()` → `FileRepository.syncScanFolder(folderPath, confirmMassRemoval)`. Design and test oracle: `docs/plan-incremental-sync.md`. Rebuild is unchanged and stays the full reset (thumbnail format bump, bad state, new scan folder).

- **Invariant**: afterwards `files` and `directories` hold what a rebuild would produce, except that byte-identical duplicates keep the existing row. `tags`, `file_tag_cross_ref`, `file_hash_cache` and thumbnails are never cleared; a gone file keeps its tag links and thumbnail.
- **Flow**: refuse if a rebuild, a sync or a batch of the encrypted folder is running (`isLibraryBusy`; sets `isRebuilding` and `isSyncing`) or the scan folder is missing, not a directory or unlistable → stat-only walk (`DiskEntry`, no reads; folders whose `listFiles()` is null go to `unreadableDirs`) → `SyncPlanner.plan` against `fileDao.getAllFiles()` → mass-removal guard → missing thumbnails (4 at a time) → `SyncDao.applySync` (one `@Transaction`: deletes, then moves and updates, then inserts, then directories replaced) → `cacheManager.clearAllCaches()`.
- **Hashing** only for new or size/mtime-changed paths (`FileHashRepository.getFileHash`, algorithm untouched). A new path whose hash matches a row whose path is gone is a **move**: that row is updated in place, so `fileId`, tags and thumbnail stay. Unchanged library = zero file reads.
- **Never removed**: rows under a folder that could not be listed (an unmounted card must not look like "everything deleted").
- **Mass-removal guard**: more than 50% of rows and more than 100 files → nothing is written and the UI asks first (`needsConfirmation`, `pendingMassRemoval`).
- **Row building** is shared with the rebuild: `buildFileEntity` / `DiskEntry.toEntity`, `buildDirectoryEntity` in `FileRepository.kt` / `SyncPlanner.kt`. Change both paths together or not at all.
- **Tests**: `SyncPlannerTest` (pure, incl. randomized oracle vs rebuild), `SyncDaoTest` (Robolectric + in-memory Room: ordering, tag links, rollback), `FileRepositorySyncTest`. Unit tests run on a Java 17 launcher because Robolectric's SDK 34 needs it.

## Folder move / rename / delete

`DirectoryRepository` (called through `BaseFileSelectionViewModel`):

- **Rename / move** (`renameDirectory`, `moveDirectory` → `relocateDirectory`): it refuses a missing source or destination, an invalid name, moving into itself (`isSameOrInside`) and an existing target name. It computes `DirectoryRelocation`/`FileRelocation` for the whole subtree (`DirectoryDao.getDirectorySubtree` / `getFilesInSubtree`, prefix match on `uri + "/"` via `substr`, not `LIKE`), renames on disk, then calls `DirectoryDao.applyRelocation` (`@Transaction`). If that throws, it renames back on disk and throws "Folder change rolled back". File rows are updated in place and `fileId` is never touched, so tags and thumbnails stay attached.
- **Delete** (`deleteDirectory`): deletes on disk, then removes rows, tag links and thumbnails only for entries that are really gone, in chunks of `DELETE_CHUNK_SIZE` through `DirectoryDao.deleteEntries` (`@Transaction`: links → files → directories). A partial failure throws.
- Single files (`FileRepository.renameFile` / `moveFile` / `deleteFile`): rename or move on disk → update the row → roll the disk change back if the DB update fails. A rename (file or folder) refuses a blank name, `.`, `..` and any name with a separator (`requireValidEntryName`), so it can never leave its folder. `deleteFile` removes the file, its links, its row and its thumbnail, unless another identical copy is left (next point).
- **Deleting one of several identical copies** (approved data-layer change, 2026-12-21): every delete path (`FileRepository.deleteFile`/`deleteFiles`, `DirectoryRepository.deleteDirectory`, the file that `replaceFile` replaces) asks `FileCopyFinder` whether another copy is still on disk. If so, the row is updated in place to that copy (built with `buildFileEntity`, `fileId` untouched), so tag links and thumbnail stay; otherwise they are deleted as before.
  - Copies come from `file_hash_cache` (`hash` = `fileId`, looked up in chunks once per batch, before the disk delete), never from a disk walk. The path and time in the cache key must match a regular file inside the scan folder that no other row holds; of several, the first path wins. A copy that was never scanned, or was moved or renamed since the last scan or sync, is not found.
  - The look at the disk comes after the delete, so a copy inside the deleted folder is already gone. In a mixed delete a row can move to a copy in a folder that is deleted next; that delete then moves it on or removes it, so a delete that fails halfway still leaves the row on a file that exists.
  - The repositories return the moved rows and the view models tell the user where a copy is left. Tests: `DeleteWithCopiesTest`.
- **Name clashes on move** (approved data-layer change, 2026-12-19): nothing is overwritten silently; every move path (`moveFile`, `replaceFile`, `moveDirectory`) still refuses to land on a name that exists on disk. Before anything moves, `BaseFileSelectionViewModel` reads `DirectoryRepository.getDestinationEntries` (disk entries plus rows, since a stale row still holds its `(parentUri, name)`), and `move/MoveConflictPlanner` (pure, `MoveConflictPlannerTest`) asks per clash: keep both (`name (n).ext`, compared ignoring case as shared storage does), replace, skip, or cancel. Cancel happens before any disk change. Each executed item is its own disk-then-Room step with rollback, so a failure halfway leaves earlier items moved and the library consistent.
  - **Replace** is only a file over a file that was already there (never a folder, never another item of the same move). `replaceFile` renames the existing file to `.keepsake-replacing-<n>` in the destination, moves the incoming file in, then `FileDao.replaceFileAt` (`@Transaction`) deletes the replaced row and its tag links and updates the incoming row in place. Only after that commit are the set-aside file and the replaced thumbnail deleted. If the move or Room fails, both files go back. If the replaced file shares the incoming `fileId` (identical bytes: it has no row of its own), no links or thumbnail are removed. A crash between the commit and the delete leaves a `.keepsake-replacing-*` file that the next scan lists.
  - **Folders**: keep both (relocation under the free name) or skip. Replacing or merging a subtree is deliberately not offered.
  - Tests: `FileRepositoryMoveTest` (Robolectric + in-memory Room + temp folder: keep both, replace, identical copy, skip, refusals, rollbacks, folder keep both).
- `relativePath` is always relative to the scan folder: the scan, sync, single-file rename/move and folder relocation all call `FilePathUtils.getRelativePath(absolutePath, scanFolderPath)`, and the scan folder comes from `ScanFolderResolver` (DataStore `scan_folder_path` → `uriToFilePath`). Rows written before this by a single-file move or rename may hold a storage-root-relative or absolute path; the next rebuild normalises them. New code that writes rows must use the same function.

## Moving files into and out of the encrypted folder

Approved data-layer change, 2026-12-29. `EncryptedItemRepository` moves files of any kind between the library and the encrypted folder; `EncryptedFolderStore` does the work on disk. An encrypted item has no row anywhere: what Room would know is in its `.meta` file.

**The invariant**: at every moment at least one complete copy exists, and it was read back from disk and compared (SHA-256 of the whole content) before the other one is deleted. Tests stop both moves before every single change on disk and in Room and check exactly this (`EncryptedFolderStoreTest`, `EncryptedItemRepositoryTest`, through `StoppingDisk`). New code that changes something on disk here must go through `EncryptedDisk`, or those tests don't see it.

Files of an item, all named after its random id:

| Suffix | Meaning |
|---|---|
| `.data`, `.thumb` | content and thumbnail |
| `.meta` | the description. **An item exists exactly while this file does**: renamed into place last, taken away first |
| `.part` after any of these | being written; the source of it still exists |
| `.removed` | was `.meta`; the item was deleted on purpose and the rest is still to go |

- **In** (`moveIn`, `moveInDirectory`): the row's `fileId` must still match the file (else `CHANGED`: sync first) → `store.add` (free space plus 32 MB; encrypt while hashing; fsync; read back and compare; the source's size and time are unchanged; `.thumb`, `.data`, `.meta` renamed in that order) → delete the original → remove **only its `files` row** → delete the plain thumbnail. Tag links stay as orphans, are in every tag backup, and fit again when the file returns. Never use `deleteFile` here, it deletes the links.
  - The original can't be deleted: the new item is removed again and the file is reported.
  - Another identical plain copy (`FileCopyFinder`): the row moves there and the thumbnail stays, as in a delete, and the result names it in `readableCopies`.
  - An encrypted item with the same content already exists: the file becomes an item of its own, so no name or folder is lost. Only when that item came from the very same path is it an interrupted move, and it is finished instead of doubled.
  - A folder (`moveInDirectory`) is read from the disk, not from the rows: the row of identical copies can be in another folder, and a file added since the last scan has none. Going by rows left such a copy readable without a word. It keeps its subfolders; the emptied plain folders stay, so the files can go back.
  - Never moved in: tag backups and copies of the key file (`TagBackupFormat.isBackupFile`, reported as `KEEPSAKE_BACKUP`), because they are needed when the encrypted folders can't be opened, and `.nomedia` in a folder, which only marks it for other apps.
  - Only photos and videos get a thumbnail, dimensions and the viewer. Everything else is kept and can be moved back.
- **Out** (`moveOut`): `store.restore` writes `.keepsake-restoring-<id>.part` beside the destination, reads it back, sets the original modified time (the hash cache is keyed on it), takes the free name with an empty file in one atomic step and renames over that. Then the row (`buildFileEntity`, same `fileId`; an existing row of another identical copy stays), the thumbnail, and only then the item is removed. A taken name becomes `name (n).ext`; a file with the item's exact content under that name counts as already restored. If Room fails, the restored file is deleted and the item stays.
- **Delete** also removes the tag links, unless a row, another plain copy or another item has the same `fileId`.
- **When the folder opens**, `cleanUp` finishes what was interrupted: `.removed` items are deleted, a finished `.meta.part` beside its `.data` gets its name, other `.part` files go. **`.data` without `.meta` or `.removed` is never deleted**: our own steps don't leave it, so somebody deleted the description and it may be the only copy. It is counted in `unreadableCount`. Then items are compared with the library: an original that is still there is offered in `leftoverOriginals` (`finishLeftovers` checks the whole encrypted copy and the original again before deleting it), the row or plain thumbnail of one that is gone is taken out.
- **Batches** run one at a time in the repository's own scope, hold `isLibraryBusy`, go on when one file fails, and finish with the key they started with when the folders lock. The list is hidden at once on locking.
- A crash during a move out can leave a `.keepsake-restoring-*` file. The same move again reuses it; otherwise the next scan lists it, like `.keepsake-replacing-*`.
- **Afterwards** `FileRepository.encryptedMoves` goes up by one, and the screens whose lists have no Room flow (Folders, tag search, Tagger) reload.

### Encrypted files in the lists

While the encrypted folders are open and "Show in the library while unlocked" is on (DataStore `show_encrypted_in_library`, on by default), the Library, Folders, tag search, Tagger, slideshows and tag counts include their files. `LibraryFiles` is the one place that joins the two, in memory:

- **Never a row.** An encrypted file becomes a `FileEntity` that only lives in memory: `uri` is `keepsake-encrypted://item/<id>`, `fileId` the real one, the parent is the folder it came from, both times are its modified time. Rows would write names to disk in plain, outlive a crash, and look like deleted files to a rebuild or sync. Never pass such an entity to a DAO that writes files. Tag links are written, by fileId, as they always were.
- **Locked or switched off** every read goes straight to Room, unchanged. Open, the Library pages through the merged list (`FileListPagingSource`); `SortOrder.comparator()` must match the `ORDER BY` of the queries (`LibraryFilesTest` compares them).
- **fileId is not unique in a list.** A plain file and an encrypted copy share it. Key lists, selections and the viewer by `FileEntity.listId` or `uri`; use `fileId` only for tags.
- **There is no path.** Take the type from `actualMimeType`, never from the uri's extension, and give no encrypted file to anything that opens, moves, renames or shares a path. `LibraryFiles.deleteFiles` sends each kind its own way. Thumbnails come from `EncryptedFolderSession`, never through Coil, whose caches they must not enter.
- **Tags of an encrypted twin.** Deleting the last plain copy of a file deletes its tag links. `keepingEncryptedTags` puts them back when an unlocked encrypted copy has the same fileId. While locked nobody knows of that copy, so then its tags do go.
- **Folders**: moving, renaming or deleting a folder never touches encrypted files that came from it; tagging a folder includes them. When the folder is gone they are listed everywhere except in Folders.

### The key file

`vault.key` in the encrypted folder holds the random master key, wrapped once by the password and once by the recovery key (`EncryptedKeyFile`, byte layout in its header). **Without it, or without both secrets, every encrypted file is lost**, so it exists three times:

- in the encrypted folder. This one decides, and a password change is written here first;
- a private copy in the app (`EncryptedKeyFileCopies`). It stands in only when the folder's file is missing or provably damaged, never because a password doesn't open it, or an old password would come back to life;
- beside each tag backup, as `keepsake-encrypted-folders-<date>-<time>.key`, unless an identical copy is already there (`TagBackupRepository`). It is as safe to store as the encrypted files themselves. Put back as `vault.key` it opens them with the password or recovery key of its time.

`scripts/decrypt-folder.py` opens a copy of the encrypted folder on a computer without Keepsake. It reads the same formats, so any change to one of them needs a new version byte there and here.

## Thumbnails

- Stored in app-private `filesDir/thumbnails/<fileId>-thumbnail.webp`, WebP quality 80 (`ThumbnailsUtility.saveThumbnailToInternalStorage`). `clearAllThumbnails` also removes legacy PNGs.
- Format 2 (`ThumbnailRepository.CURRENT_THUMBNAIL_FORMAT`): aspect-preserving, shorter side `AppConstants.THUMBNAIL_SHORT_SIDE_PX` = 360 px, cropped to the box on display. Format 1 thumbnails were squashed 150×150. Bumping the format makes the next rebuild regenerate everything, which is slow.
- Video frame (`ThumbnailsUtility.generateVideoThumbnail`): a fixed point between 10% and 90% of the duration, derived from `fileId.hashCode()` (stable per file, avoids black first frames). It uses `OPTION_CLOSEST_SYNC` and falls back to frame 0.
- Generation happens during the scan, only when the file is missing (`thumbnailExists`), and for a file without one that moves into or out of the encrypted folder.

## Caches and CacheEvents

`CacheManager` (`@Singleton`) holds LRU file lists (50), directory lists (20), a directory→files map, and the in-memory hash map. Operations emit `CacheEvent`s on a `SharedFlow` (`FilesUpdated/Invalidated`, `DirectoriesUpdated/Invalidated`, `DirectoryFilesUpdated/Invalidated`, `AllCachesCleared`). `invalidateFileOperation(file, FileOperation.Deleted|Moved|Renamed|Tagged)` is called after single-file operations. Today nothing outside `data/cache` collects `cacheEvents`. Screens refresh through Room `Flow`/`PagingSource` invalidation and their own reloads (`refreshDirectoryViews`, `reloadAfterViewerChanges`). Anything that changes `files`/`directories` outside these paths (sync does) must call `clearAllCaches()` or the matching invalidation, or screens show stale lists.

## Tag backup / restore

`data/backup/TagBackupRepository` (SAF and orchestration), driven by `SettingsViewModel`. Manual only: there is no automatic backup (the maintainer shelved it, because it could overwrite the only good backup after a change on an empty library).

- **Location**: a user-picked SAF tree URI stored in DataStore `backup_directory` (`setBackupDirectory`). It's a shared-storage folder, not app-private data, so it isn't removed with the app's data.
- **Format 2 (current)**: one file per backup, never overwritten, named `keepsake-tags-YYYYMMDD-HHmmss.json` (plain) or `.enc` (PIN), local time; a second backup in the same second gets `-2`. Content (`TagBackupFormat`):

  ```json
  { "kind": "keepsake-tag-backup", "format": 2, "createdAt": <epoch ms>,
    "tags": [{tagId, tagName, isHidden, isCategory}],
    "fileTagCrossRefs": [{fileId, tagId}],
    "tagGroupCrossRefs": [{categoryTagId, memberTagId}] }
  ```

  Written from one `@Transaction` snapshot (`TagBackupDao.snapshot`), so tags, links and groups are from the same moment. Parsed by walking the Gson JSON tree (no reflection, so R8 can't break it) with every field checked: a wrong kind, a missing list, a null name, a duplicate tagId, or a link/group to a tag that isn't in the file is rejected. A higher `format` is "made by a newer version".
- **PIN envelope** (`TagBackupCrypto`, optional): the same JSON bytes inside `magic "KSTAGENC" (8) | version 1 (1) | iterations (4, big-endian) | salt (16) | nonce (12) | AES-256-GCM ciphertext + 16-byte tag`. Key = PBKDF2-HMAC-SHA256(PIN, salt, iterations), 256 bits, platform JCA. Default 600,000 iterations (475 ms on a desktop JVM, measured in `TagBackupCryptoTest`); the count is read from the header, so it can change without breaking old files, and is bounded (100k to 10M) so a crafted file can't hang restore. The whole header is GCM associated data. Restore tells protected from plain by the magic, not the extension. Nothing about the PIN is stored with the file or needed from the device, so a backup opens on a new phone.
- **PIN rules**: digits only, at least `PinManager.MIN_PIN_LENGTH`, no maximum. A short PIN can be guessed offline by anyone holding the file; the dialog says so, and that a forgotten PIN means the backup can't be opened.
- **Remembered PIN** (`BackupPinStore`, optional, off by default): "Remember this PIN on this device" in the backup dialog stores the PIN AES-GCM encrypted with a Keystore key of its own (alias `keepsake_backup_pin`, no user authentication, nothing from the auth flow) in app-private SharedPreferences `backup_pin` (`allowBackup=false` keeps it on the device). It only pre-fills the backup dialog. Unticking and backing up, or "Forget the saved PIN", deletes it and the key. A lost key or any decryption failure forgets it silently. Restore never uses it: it always asks.
- **Backup** (`backup`): create the dated file, write, flush, `fsync`, close (each checked; a null `createFile`/stream throws), read the file back, compare bytes, decode it (with the PIN) and compare to the snapshot. Only then is success reported. On any failure the new file is deleted; older backups are never touched.
- **Restore**: `listBackups` shows the dated files plus the old pair (if both files are there), newest first, and the user picks one. `readBackup` reads and decodes it completely (PIN check, validation) before anything is written; a protected file without a PIN throws `PinRequired` and the UI asks. Then `TagBackupDao.replaceAll` deletes `file_tag_cross_ref`, `tag_group_cross_ref` and `tags` and inserts all three in **one transaction** (tags with ABORT, foreign keys on), tagIds kept so links stay consistent. A wrong PIN, a tampered or truncated file, an unknown format or a failing insert changes nothing.
- **Format 1 (old)**: `tags_backup.json` (`List<TagEntity>`) and `cross_refs_backup.json` (`List<FileTagCrossRef>`). No longer written, still restorable (`decodeLegacy`): missing `isHidden`/`isCategory` default to false, links to tags not in the file are dropped, and there are no groups, so a restore leaves categories empty (the chooser labels it "Older backup, without tag groups").
- **Failures** are `TagBackupException` subtypes (`WrongPin`, `PinRequired`, `NotABackup`, `UnsupportedVersion`, `NoFolder`, `WriteFailed`) with fixed messages; `SettingsViewModel` maps each to a string and never shows or logs exception text.

## Rules for agents

- **Get the owner's explicit go-ahead** for any change to schema, hashing, the scan, rebuild, relocation, thumbnails' naming or format, or backup/restore. Don't fold it into another task.
- **Never change** `FileHashUtils.kt`, the `fileId` derivation, the thumbnail file name pattern, or the backup file names/JSON shape without a planned migration that remaps all of them. A new backup format gets a higher `format` (or envelope version) and the old ones stay readable; restore must keep reading format 1 and every envelope version ever written.
- **Backup/restore invariants**: never overwrite or delete an existing backup; report a backup as done only after reading it back and decoding it; decode and validate the whole file before touching the database; replace tag data only through `TagBackupDao.replaceAll` (one transaction). Never log a PIN, a key, decoded content, a backup file name or URI, or whether a PIN is remembered. Restore must not read the remembered PIN on its own.
- **Never add a foreign key from `file_tag_cross_ref` to `files`.** It would make every rebuild delete all tag links (`clearAllFiles` would cascade).
- **Schema changes**: bump `AppDatabase.version`, add a real `Migration` to `DatabaseMigrations.ALL` (there is no destructive fallback), commit the new `app/schemas/.../<version>.json` the build generates, extend `MigrationTest`, and make sure the owner has a fresh tag backup first. Run `./gradlew assembleDebug` after (KSP has broken on Room changes before).
- File rows are **updated in place** on moves/renames, never deleted and re-inserted.
- Disk change first, DB second, roll the disk back if the DB update fails. Wrap multi-row DB changes in `@Transaction`, with lists chunked under SQLite's variable limit.
- **Encrypted folder**: never delete an original before `EncryptedFolderStore.add` returned, nor an item before its plain file was checked. Never delete `.data` that has no `.meta`. Never log an item's name, folder or id.
- After changing `files`/`directories` rows, invalidate `CacheManager`.
- Don't log paths, URIs or file names (use `AppLog`; see CLAUDE.md).
- Don't inspect the database, logs or vault on the phone. Diagnose from code.
- **Test**: `./gradlew test` (JVM unit tests in `app/src/test/kotlin`, JUnit4 + MockK/Mockito) and `./gradlew assembleDebug`. DAO tests use `androidx.room:room-testing` + Robolectric (see `SyncDaoTest`). Keep new logic in pure functions where possible so it can be unit-tested without Room.
