# Security

Keepsake has no network access and no accounts, so the realistic problems are on the device: the app lock, the privacy screen, and what other apps can read.

## Reporting a problem

Please use GitHub's private vulnerability reporting (the "Report a vulnerability" button under the repository's Security tab) instead of a public issue. Include the Android version, the app version and the steps to reproduce.

This is a one-person hobby project. I will read reports and fix real problems, but I cannot promise a timeline.

## What the app protects, and what it does not

- It locks the app with biometrics or a PIN and, by default, hides the app from screenshots and the app switcher.
- It does **not** encrypt your files. Anything that can read the storage can read them.
- It does not hide the fact that the app is installed.
