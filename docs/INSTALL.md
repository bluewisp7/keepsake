# Installing Keepsake

Keepsake is not on an app store yet. It needs Android 14 or newer.

## Download and check

Download `keepsake-<version>.apk` from the releases page and open it on the phone (Android may ask you to allow installs from your browser or file manager). The application id is `io.github.bluewisp7.keepsake`.

To check the download, compare its checksum with the one in the release notes:

```bash
shasum -a 256 keepsake-<version>.apk
```

Every release is signed with the same key. `apksigner verify --print-certs keepsake-<version>.apk` prints the certificate's SHA-256 fingerprint, which must be:

```
82:EF:8A:2C:95:CB:98:11:1D:E0:EF:9F:73:55:34:BA:5E:76:B9:F6:29:35:BA:A2:E6:77:50:28:50:44:03:91
```

An APK signed with another key is not a Keepsake release. Each GitHub release is also rebuilt from its tag by GitHub Actions and compared with the published APK; a matching build adds a "Reproducible build" line to the release notes.

## Updates

Add the repository's URL to [Obtainium](https://obtainium.imranr.dev/); it installs new releases from the releases page. Android only accepts an update signed with the same key. After an update Keepsake shows what is new once.

## First launch

Keepsake asks for two things:

1. **A scan folder.** Any folder on the phone or on an external SD card or SSD. Keepsake reads it and builds its library from it; your files are not copied or moved. If the folder is on a card or drive that is not connected, Keepsake says so and offers to retry or pick another folder.
2. **The all-files permission** ("Allow access to all files"). Android only lets an app read arbitrary folders, an SD card in particular, with this permission. Keepsake uses it to read and organise the scan folder and for nothing else.

Tip: on Android a folder whose name starts with a dot (for example `.private`) is hidden. It works like any other folder, but the stock gallery and most photo apps skip it. Keepsake reads hidden folders too, so files kept there show up in Keepsake and stay out of your other galleries. A file manager that shows hidden files still lists them.

## Permissions

The complete permission list of the APK:

- all-files access (the scan folder)
- biometric (the app lock)
- wake lock (keeps the screen on while a video plays)
- a permission private to the app that Android libraries use for internal broadcasts

There is no photos-and-videos (media) permission, no internet and no network-state permission.
