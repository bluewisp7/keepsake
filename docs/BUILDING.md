# Building Keepsake

You need Android Studio (or the Android SDK command line tools) and a JDK 17 or newer.

```bash
./gradlew assembleDebug
./gradlew test
```

`./gradlew assembleRelease` builds a release APK. It is unsigned unless you configure signing for it yourself, so sign it with your own key before installing. The unsigned release build is reproducible, so it can be compared with a published release (see [INSTALL.md](INSTALL.md)).

The stack is Kotlin, Jetpack Compose, Hilt, Room, Coil, media3 (ExoPlayer), Paging 3 and DataStore. The code lives under `app/src/main/java/app/keepsake/gallery` (package `app.keepsake.gallery`). Contributions: see [CONTRIBUTING.md](../CONTRIBUTING.md).
