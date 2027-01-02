# Changelog

What changed in each Keepsake release, newest first. The same notes are in the app (Settings → Help and tips → Changelog) and on each release page, which also lists every commit.

## 0.5.0 · 2027-01-02

- Encrypted folders: move files of any kind out of the library into folders that only open with a password of their own. Select files or a folder and choose Encrypt in the ⋮ menu. The readable original is deleted once its encrypted copy has been checked.
- Without the password or the recovery key, the files can't be opened again by anyone, so keep the recovery key somewhere safe. Fingerprint unlock is optional; its prompt opens by itself.
- While they are unlocked, their files also appear in the Library, Folders, tag search, Tag files and slideshows, with a small lock mark. You can tag them, play them, delete them and move them back to the library. A switch in the Encrypted folders settings keeps them out of those screens.
- Photos and videos open in the viewer and are decrypted in memory only. Audio, documents and other files are kept safe, but have to be moved back to be opened.
- They lock when the screen turns off or you close the app, with the lock button at the top of those screens, 5 minutes after you switch to another app, and after 5 minutes without a touch. A playing video, a running slideshow and a move of files are not cut off by the 5 minutes.
- Every tag backup keeps a copy of the encrypted folders' key file beside it, and a damaged key file is mended from an intact copy. A script in the source code opens the encrypted folder on a computer, with the password or the recovery key.
- A slideshow video pauses when you leave the app.
- The slideshow's status line says only Paused or Playing.
- Tag counts leave out files that are not in the library, and deleting a tag says when such files lose it too.
- Made for Android 17; Android 14 is still the oldest version it runs on.

## 0.4.1 · 2026-12-22

- Folders and Folder tree are one screen now. A button at the top right switches the files between grid and list; open folders, the selection and your place stay as they are. Audio files show in both views.
- Folders draws only the rows on screen, so large folders open and scroll smoothly. The Library loads further ahead, tagging many files is faster, and switching screens is quicker.
- Deleting one of two identical files keeps the tags and thumbnail on the other copy and says where it is. Keepsake must have scanned that copy, and it must not have been moved or renamed since.
- Delete, move and add tag act on everything when files and folders are selected together.
- The delete question says how many files and folders will go.
- The system bars match the theme instead of showing brown, grey text is easier to read, and screen readers name the bottom bar's tabs.
- Screenshots are always allowed. The privacy setting is now "Hide in recent apps" and only blanks the preview there.
- Search has its field at the top. The bar below it has two halves, the available tags and the saved searches, which open one panel. AND/OR is a small button in the top bar.
- Merging a tag puts the other tag into its groups too. Merging a group away warns that its tags are no longer grouped.
- File lists have tidier rows with room for long names, the folder, date and size, and an "Add tags" button on files without tags.
- The add-tag dialog's button says what it does: Add tag, then Finish.
- Pausing a slideshow keeps it on the current slide while the video plays on, for watching more than the auto-skip allows. The button is now labelled; the pause on the video itself stops only the video.
- On a rotated video in the slideshow, taps near the top and bottom of the screen now work.
- The slideshow is black in the light theme too, and its first-time hint shows the tap and the long press.
- New icons everywhere, drawn for Keepsake.
- The bottom bar is slimmer. It was also taller in the dark theme than in the light one.
- Tag backup has its own section in Settings.
- A changelog page in Help and tips, one card per version.
- Fixed: saving a tag search crashed the app, and again whenever the Menu or Search opened. Searches saved that way show up after the update.
- Fixes: a rename can no longer move a file out of its folder, merging tags is all or nothing, an older tag search no longer replaces newer results, the selection toolbar no longer hides behind the bottom bar, and the Library, Search and Tag files no longer flash the wrong view when they open.

## 0.4.0 · 2026-12-19

- Share photos and videos to other apps through the Android share sheet.
- Saved tag searches: save a query (includes, excludes, AND/OR) and run it with one tap from the Menu.
- Tag backups keep tag groups, are written as a new dated file every time (older backups are never overwritten), are checked after writing, and restore all at once or not at all. An optional PIN encrypts a backup, and the app can remember it on this device.
- Moving a file or folder onto a name that is taken asks: keep both, replace (with a confirmation) or skip.
- Renaming a file or folder onto a taken name is refused instead of overwriting; changing only the case of a name works.
- A redesigned Manage tags screen, with a Members button on tag groups.
- The add-tag dialog shows the tags a file already has, or the ones all selected files share.
- The Menu shows when new files are waiting to be scanned.
- Help and tips in Settings, with illustrated pages and this changelog.
- A "What's new" note once after each update.
- Slideshow: loads the next photos ahead, large selections start reliably, and pausing also pauses the video.
- Fixes: fast scrolling in the list view no longer flashes, messages no longer hide behind the bottom bar, the Menu's scan row keeps its size, the app starts in its dark theme, and a failing tag add or settings save no longer crashes.

## 0.3.0 · 2026-12-17

First public release.

- Folder-based library with tags, folder grid and folder tree.
- In-app viewer and slideshow with video.
- App lock, privacy screen, no internet permission.
