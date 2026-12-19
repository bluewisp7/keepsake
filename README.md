# Keepsake

A private gallery for Android. Keepsake shows the photos and videos in one folder of your choice, lets you organise them with tags, and keeps them behind a biometric or PIN lock. It works entirely on the device: the app has no internet permission and sends nothing anywhere.

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="32%" alt="Library grid">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="32%" alt="Viewer">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="32%" alt="Folders">
</p>

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="32%" alt="Search by tags">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.jpg" width="32%" alt="Manage tags">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/8.jpg" width="32%" alt="Selecting files">
</p>

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width="32%" alt="Slideshow">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.jpg" width="32%" alt="Slideshow settings">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/10.jpg" width="32%" alt="Settings">
</p>

More in [the screenshots folder](fastlane/metadata/android/en-US/images/phoneScreenshots/). The demo photos are public-domain (CC0) cat pictures from Wikimedia Commons.

## What it does

- **Library, folders and a folder tree** over one scan folder, with fast scrolling and drag-to-select.
- **In-app viewer** for photos and videos: pinch and double-tap zoom, swipe to dismiss, swipe between files, a thumbnail strip, and video controls (double-tap the sides to skip 10 seconds, hold for 2x speed).
- **Tags**: add tags to one or many files, search by tags (including excluding tags), group tags into categories, and merge them. A tag named `hidden`, `hidden1` to `hidden9` or starting with `hidden_` is a hidden tag: files that carry it stay out of the library, the tagger, tag search (unless you search for that tag) and the slideshow of everything. The folder grid and folder tree still show them, so this keeps them out of the way, it does not lock them.
- **Slideshow** of a selection or of everything, for photos and videos.
- **Share** one or many files to another app through Android's share sheet.
- **Lock**: fingerprint or a PIN of your own length, with a lock timeout (immediately, 1, 5, 15 or 30 minutes after the app was left).
- **Privacy screen** (optional): hides Keepsake in the app switcher and blocks screenshots inside the app.
- **Tag backup and restore** to a folder you pick, and a library rescan that keeps your tags.

Supported files: jpg, jpeg, png, gif, bmp, webp, heif, heic, avif, mp4, avi, mkv, webm, m4v, mov, 3gp (audio files are listed and open in another app).

## Install

Keepsake is not on an app store yet. Download `keepsake-<version>.apk` from the project's releases page and open it on the phone (Android may ask you to allow installs from your browser or file manager). The application id is `io.github.bluewisp7.keepsake`.

To check the download, compare its checksum with the one in the release notes:

```bash
shasum -a 256 keepsake-<version>.apk
```

Every release is signed with the same key. Its certificate has this SHA-256 fingerprint, which `apksigner verify --print-certs keepsake-<version>.apk` prints, and an APK signed with another key is not a Keepsake release:

```
82:EF:8A:2C:95:CB:98:11:1D:E0:EF:9F:73:55:34:BA:5E:76:B9:F6:29:35:BA:A2:E6:77:50:28:50:44:03:91
```

For updates you can add the repository's URL to [Obtainium](https://obtainium.imranr.dev/); it installs new releases from the releases page, and Android only accepts an update signed with the same key.

Requirements: Android 14 or newer.

On first launch Keepsake asks for two things:

1. **A scan folder.** Any folder on the phone or on an external SD card or SSD. Keepsake reads it and builds its library from it; your files are not copied or moved. Tip: on Android a folder whose name starts with a dot (for example `.private`) is hidden: it works like any other folder, but the stock gallery and most photo apps skip it. Keepsake reads hidden folders too, so files kept there show up in Keepsake and stay out of your other galleries. A file manager that shows hidden files still lists them.
2. **The all-files permission** ("Allow access to all files"). Android only lets an app read arbitrary folders, an SD card in particular, with this permission. Keepsake uses it to read and organise the scan folder and for nothing else.

If the scan folder is on a card or drive that is not connected, Keepsake tells you so and offers to retry or pick another folder.

Those are the only things Keepsake asks for. The complete permission list of the APK is: all-files access (the scan folder), biometric (the app lock), wake lock (keeps the screen on while a video plays) and a permission private to the app that Android libraries use for internal broadcasts. There is no photos-and-videos (media) permission, no internet and no network-state permission.

## Build

You need Android Studio (or the Android SDK command line tools) and a JDK 17 or newer.

```bash
./gradlew assembleDebug
./gradlew test
```

`./gradlew assembleRelease` builds a release APK. It is unsigned unless you configure signing for it yourself, so sign it with your own key before installing.

The stack is Kotlin, Jetpack Compose, Hilt, Room, Coil, media3 (ExoPlayer), Paging 3 and DataStore. The code lives under `app/src/main/java/app/keepsake/gallery` (package `app.keepsake.gallery`).

## Privacy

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
- A tag backup without a PIN is plain text and shows your tag names and which files carry them.
- A backup PIN protects the backup file only, not the library or the folder. A short PIN can be guessed by someone who has the file, so a longer one is much harder to break. A forgotten PIN means that backup can't be opened; there is no recovery.
- The privacy screen covers Keepsake's own windows only. Opening or sharing a file in another app (the "open with" option for audio, the viewer's menu, or Share) hands that file to the other app, which has its own rules.
- Android 14 or newer only; English only.
- Files are identified by a hash of their first and last megabyte. Two files that differ only in the middle can be mistaken for one, and byte-identical copies show once.

## Contributing and bugs

Bug reports, ideas and pull requests are welcome, see [CONTRIBUTING.md](CONTRIBUTING.md). Please never attach private photos or logs with file names to an issue. Security problems go through [SECURITY.md](SECURITY.md).

## License

MIT, see `LICENSE`.
