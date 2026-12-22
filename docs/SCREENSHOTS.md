# Store screenshots

`scripts/screenshots.py` retakes the eleven images in
`fastlane/metadata/android/en-US/images/phoneScreenshots/`; the README shows six of them.

```bash
scripts/screenshots.py
```

A full run takes about five minutes and needs no input. It builds the release APK, starts the
emulator, installs the app with no data, copies the demo photos, goes through the first run, adds
the demo tags and takes every shot. Then look over `build/screenshots/sheet.jpg` and commit what
changed.

To retake only some shots, installing the current build over the library the last full run left behind:

```bash
scripts/screenshots.py --only 4 7
```

| Shot | Screen |
| --- | --- |
| 1 | Library grid |
| 2 | Viewer |
| 3 | Folders |
| 4 | Search by tags |
| 5 | Slideshow, paused |
| 6 | Slideshow settings |
| 7 | Manage tags |
| 8 | Selection |
| 9 | Menu |
| 10 | Settings |
| 11 | First run |

## What it needs

- The Android SDK (`ANDROID_HOME`, or the default macOS location) and ImageMagick (`magick`).
- A dedicated emulator called `Keepsake_Shots` (Pixel 7, API 35, an image that allows `adb root`).
  Another name: `SHOTS_AVD`. The script erases the app's data there, so it refuses every other
  device.
- The demo photos, in `.release-drafts/demo-media/Cats/` or under `SHOTS_MEDIA`. They are public
  domain cat pictures from Wikimedia Commons and are not in the repository. The folders are
  `Garden`, `Home`, `Street` and `Windows`, with files named as in the `TAGS` table of the script.

## When the UI changes

The script finds controls by their visible text or accessibility label, so moving or restyling
them needs no change. If a label is renamed or a screen gains a step, the script stops and lists
the labels that were on screen; update the matching shot function. `--dump` prints the labels of
whatever the emulator shows.
