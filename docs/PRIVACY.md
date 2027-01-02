# Privacy and limits

## What stays on the device

- No `INTERNET` permission, no analytics, no crash reporting, no ads. Nothing leaves the device.
- Android auto-backup is off, so the app's database is not copied to cloud backups.
- Tags, file records and thumbnails live in the app's private storage.
- Tag backups are files in the folder you choose; restore only reads from there. Each backup is a new file, older ones are kept.
- A tag backup can have a PIN (digits, at least 4). It encrypts that backup file (PBKDF2 and AES-256-GCM), nothing else. "Remember this PIN on this device" is off unless you tick it; then the PIN is kept encrypted in the app's private storage and is gone after an uninstall.
- Encrypted folders, if you set them up, live inside your scan folder in `.keepsake-encrypted`. Decrypted content is only ever held in memory, never written to storage, except when you move a file back to the library.
- Release builds drop debug and info logging.

## Limits

Please read these before trusting Keepsake with anything sensitive.

- **Files in the library are not encrypted.** Everything outside the encrypted folders stays as ordinary files in the scan folder, readable by anyone or any app with file access to that folder. The lock protects the app, not the folder.
- The app's database and the library's thumbnails are not encrypted either. They sit in the app's private storage, which other apps cannot read on an unmodified phone, but a rooted phone or a full device backup can.
- **Encrypted folders** have limits of their own:
  - Files of any kind. Their content, names, folders and thumbnails are encrypted (AES-256-GCM, a key per file). When you encrypt a whole folder, the emptied folder stays in the library with its name. How many files there are, roughly how big each one is and when it was encrypted can be seen by anyone with file access.
  - They open with your password, or with the recovery key shown once at setup. Without either the files are lost for good; nobody can recover them, the maintainer included. A short or common password can be guessed by someone who copies the folder.
  - Fingerprint unlock is off unless you turn it on. With it on, whoever can use your fingerprint can open the folders.
  - The readable original is deleted after its encrypted copy was checked, but storage keeps deleted data for a while, above all SD cards and USB drives, and special tools may bring it back. Copies made earlier by other apps, a cloud backup or a gallery's trash are not touched.
  - Tag names, and the links between tags and encrypted files, stay unencrypted in the app's private database. They don't show the file, but a telling tag name is still a tag name.
  - Anyone with file access can delete the encrypted files, and any backup of them is yours to make. Copy the whole `.keepsake-encrypted` folder, `vault.key` included.
  - Each tag backup puts a copy of `vault.key` beside it. It opens nothing without the password or the recovery key that was valid when it was made, so a copy from before a password change still goes with the old password. Delete such copies if the old password became known.
  - While the folders are unlocked, their files also appear among the others in the library, Folders, tag search, Tag files and slideshows, with a lock mark. A switch in the Encrypted folders settings turns that off, and a lock button on those screens locks them. This happens in memory only: their names and pictures are never written to the app's database or its thumbnails. They lock when the screen turns off or you close the app, 5 minutes after you switch to another app, and after 5 minutes without a touch, except while a video or slideshow plays or files are being moved. If Keepsake's own lock asks again sooner, they lock with it.
  - While the folders are open the files can be seen on the screen, in screenshots and by malware on a compromised phone.
- Hidden tags keep files out of the library, the tagger, tag search and the slideshow of everything, not out of the folder grid and folder tree. They tidy, they do not lock.
- A tag backup without a PIN is plain text and shows your tag names and which files carry them.
- A backup PIN protects the backup file only, not the library or the folder. A short PIN can be guessed by someone who has the file, so a longer one is much harder to break. A forgotten PIN means that backup can't be opened; there is no recovery.
- "Hide in recent apps" covers Keepsake's own windows only. Opening or sharing a file in another app (the "open with" option for audio, the viewer's menu, or Share) hands that file to the other app, which has its own rules.
- Android 14 or newer only; English only.
- Files are identified by a hash of their first and last megabyte. Two files that differ only in the middle can be mistaken for one, and byte-identical copies show once.
