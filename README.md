# Keepsake

A private gallery for Android. Keepsake shows the photos and videos in one folder of your choice, lets you organise them with tags, and keeps them behind a biometric or PIN lock. It works entirely on the device: the app has no internet permission and sends nothing anywhere.

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="32%" alt="Library grid">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="32%" alt="Viewer">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="32%" alt="Folders">
</p>

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="32%" alt="Search by tags">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width="32%" alt="Slideshow">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.jpg" width="32%" alt="Manage tags">
</p>

More in [the screenshots folder](fastlane/metadata/android/en-US/images/phoneScreenshots/) (demo photos: public-domain cat pictures from Wikimedia Commons).

## Features

- **Library and folders, as a grid or a list,** over one scan folder, with fast scrolling and drag-to-select.
- **Viewer and slideshow** for photos and videos, with zoom, swipe gestures and video controls.
- **Tags**: tag many files at once, search with includes and excludes, saved searches on the Menu, tag groups, and hidden tags.
- **Moves and renames keep tags**, and a name clash asks before anything is replaced.
- **Lock** with fingerprint or PIN, a lock timeout and an option to hide the preview in recent apps.
- **Encrypted folders** with a password of their own, for any kind of file. While unlocked, their files show up in the library, search and slideshows too.
- **Tag backups**, optionally protected with a PIN.
- **Share** to other apps, and **Help** in Settings that explains it all.

Supported files: jpg, jpeg, png, gif, bmp, webp, heif, heic, avif, mp4, avi, mkv, webm, m4v, mov, 3gp (audio files open in another app).

## Install

Download `keepsake-<version>.apk` from the releases page (Android 14 or newer), or follow the repository in [Obtainium](https://obtainium.imranr.dev/). Every release is signed with the same key, whose certificate SHA-256 fingerprint is:

```
82:EF:8A:2C:95:CB:98:11:1D:E0:EF:9F:73:55:34:BA:5E:76:B9:F6:29:35:BA:A2:E6:77:50:28:50:44:03:91
```

How to check a download, what the first launch asks for and the full permission list: [docs/INSTALL.md](docs/INSTALL.md).

## Privacy

**Files in the library are not encrypted**: the lock protects the app, not the folder. Files you move to the encrypted folders are, with a password of their own. What stays on the device and what Keepsake does not protect: [docs/PRIVACY.md](docs/PRIVACY.md).

## Feedback

Questions, bug reports, feature requests or just a note about how you use Keepsake: all welcome. Open an [issue](https://github.com/bluewisp7/keepsake/issues), or write to [bluewisp7@proton.me](mailto:bluewisp7@proton.me) if you would rather not use GitHub. Please leave private photos and file names out of both.

## More

- [Changelog](CHANGELOG.md)
- [Building from source](docs/BUILDING.md)
- [Contributing](CONTRIBUTING.md); please never attach private photos or logs with file names to an issue
- [Security problems](SECURITY.md)
- License: MIT, see [LICENSE](LICENSE)
