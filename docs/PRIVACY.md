# Privacy and limits

## What stays on the device

- No `INTERNET` permission, no analytics, no crash reporting, no ads. Nothing leaves the device.
- Android auto-backup is off, so the app's database is not copied to cloud backups.
- Tags, file records and thumbnails live in the app's private storage.
- Tag backups are files in the folder you choose; restore only reads from there. Each backup is a new file, older ones are kept.
- A tag backup can have a PIN (digits, at least 4). It encrypts that backup file (PBKDF2 and AES-256-GCM), nothing else. "Remember this PIN on this device" is off unless you tick it; then the PIN is kept encrypted in the app's private storage and is gone after an uninstall.
- Release builds drop debug and info logging.

## Limits

Please read these before trusting Keepsake with anything sensitive.

- **Your files are not encrypted.** They stay as ordinary files in the scan folder, readable by anyone or any app with file access to that folder. The lock protects the app, not the folder.
- The app's database and thumbnails are not encrypted either. They sit in the app's private storage, which other apps cannot read on an unmodified phone, but a rooted phone or a full device backup can.
- Hidden tags keep files out of the library, the tagger, tag search and the slideshow of everything, not out of the folder grid and folder tree. They tidy, they do not lock.
- A tag backup without a PIN is plain text and shows your tag names and which files carry them.
- A backup PIN protects the backup file only, not the library or the folder. A short PIN can be guessed by someone who has the file, so a longer one is much harder to break. A forgotten PIN means that backup can't be opened; there is no recovery.
- "Hide in recent apps" covers Keepsake's own windows only. Opening or sharing a file in another app (the "open with" option for audio, the viewer's menu, or Share) hands that file to the other app, which has its own rules.
- Android 14 or newer only; English only.
- Files are identified by a hash of their first and last megabyte. Two files that differ only in the middle can be mistaken for one, and byte-identical copies show once.
