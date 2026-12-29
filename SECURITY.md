# Security

Keepsake has no network access and no accounts, so the realistic problems are on the device: the app lock, the recent apps preview, and what other apps can read.

## Reporting a problem

Please use GitHub's private vulnerability reporting (the "Report a vulnerability" button under the repository's Security tab) instead of a public issue. If you cannot use it, email [bluewisp7@proton.me](mailto:bluewisp7@proton.me). Include the Android version, the app version and the steps to reproduce.

This is a one-person hobby project. I will read reports and fix real problems, but I cannot promise a timeline.

## Supported versions

Only the latest release gets fixes. Update through the releases page (or Obtainium) before reporting.

## Verifying your download

Compare the APK's checksum with the one in the release notes and check that its signing certificate matches the fingerprint in the [README](README.md#install). An APK signed with another key is not a Keepsake release, whatever it is called.

## What the app protects, and what it does not

- It locks the app with biometrics or a PIN and, optionally, hides its preview in the app switcher. It does not block screenshots, on purpose.
- It does **not** encrypt your library. Anything that can read the storage can read those files.
- Photos and videos you move to the encrypted folders are encrypted with a password of their own. The formats are described in the code (`data/encrypted`), and `scripts/decrypt-folder.py` opens them on a computer without the app. What this does not cover is in [docs/PRIVACY.md](docs/PRIVACY.md).
- It does not hide the fact that the app is installed.
