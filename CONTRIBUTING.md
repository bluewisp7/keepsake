# Contributing

Thanks for looking. Keepsake is a one-person hobby project, so I read everything but answer on my own time. Small, focused changes get merged fastest.

## Bugs and ideas

Open an issue on GitHub (the GitLab copy is only a mirror for downloads), or email [bluewisp7@proton.me](mailto:bluewisp7@proton.me) if you have no account. Questions and general notes are welcome there too. A good bug report has the app version (Settings), your Android version and phone, and the steps to reproduce.

- **Do not attach photos, screenshots of your library, tag names or log lines that show file names.** Describe what you saw instead, or use a screenshot of a test folder.
- Security problems go through [SECURITY.md](SECURITY.md), not a public issue.

## Before you write code

For anything bigger than a fix, open an issue first so we agree on the direction. These rules are not negotiable, a pull request that breaks one will not be merged:

- **No network, ever.** No `INTERNET` or other network permission, no analytics, no crash reporting, no network-backed dependency (including Google Fonts).
- **No new permissions.** The release APK holds exactly the ones [docs/INSTALL.md](docs/INSTALL.md#permissions) lists.
- **Jetpack Compose only.** No XML layouts or Views.
- **Tags must survive.** They exist only in Room. Any schema change ships a real `Migration` and a test in `MigrationTest`; there is no destructive fallback and there never will be. Read [docs/data-layer.md](docs/data-layer.md) before touching the scan folder, file handling, the database, thumbnails or backups.
- **Lock code is high risk.** Changes to the biometric and PIN flow (`BiometricAuthManager`, `AuthRepository`, `AuthViewModel`, `AuthGuardScreen`, `BiometricPromptScreen`) need an issue first and extra care. Never log an auth outcome or state.
- **No private data in logs.** Never log file paths, URIs or names. Use `utils/AppLog`, which is silent in release builds.
- **No personal identifiers** in code, tests, comments, docs, commit messages or screenshots (names, emails, local paths, device names, SD-card ids).

## Setup and checks

You need Android Studio (or the Android SDK command line tools) and a JDK 17 or newer.

```bash
./gradlew test
./gradlew assembleDebug
```

Both must pass. CI runs the unit tests and a release build on every pull request.

## Code style

See [CODESTYLE.md](CODESTYLE.md). The short version: lowercase comments only where the logic is not obvious, verb-plus-noun function names, `StateFlow` and sealed UI state, IO work off the main thread. Shared selection, tag, rename, delete and move logic lives in `BaseFileSelectionViewModel`; extend it instead of copying it into a screen. User-facing text goes in `res/values/strings.xml`, in sentence case.

New file-name text should use `FileNameText`, and every dropdown row `CompactDropdownMenuItem`.

## Commits and pull requests

- One logical change per commit, conventional style, lowercase: `feat: …`, `fix: …`, `docs: …`, `test: …`, `chore: …`, `refactor: …`.
- Do not bump the version in a feature or fix. Releases are cut by the maintainer.
- If you used an AI assistant, say so in the pull request.
- Say how you tested: which phone or emulator, which Android version, and what you tapped.
- UI changes: a screenshot or short screen recording of a test folder (no private photos).

## License

By contributing you agree that your work is released under the project's MIT license, see [LICENSE](LICENSE).
