# Checkpoint Watch NZ

Know where police checkpoints, RBT (random breath tests), radar, hazards and NZTA activity are — reported in real time by the community.

**Checkpoint Watch NZ** is an Android app that lets drivers see and report police checkpoints and traffic hazards near them, so you can drive informed and drive safe.

## Features

- 📍 **Live checkpoint map** — see checkpoints, RBT, radar, hazards and NZTA activity near you
- 📝 **Report in seconds** — submit a checkpoint or hazard with type, location and notes
- 🛡️ **Driver safety focus** — safety reminders and support resources (Alcohol Drug Helpline 0800 787 797)
- 🔔 **Real-time notifications** — get alerted when new checkpoints are reported nearby
- 🔐 **Optional account** — build a community integrity rating as a trusted reporter

## Tech Stack

- **Kotlin** + **Jetpack Compose** (Material 3)
- **Mapbox Maps SDK v11** (Standard style)
- **Firebase** Cloud Messaging + Analytics + Crashlytics
- **Room** local database, **OkHttp** for the API
- Min SDK 26 · Target SDK 34

## Building

Prerequisites: JDK 17, Android SDK (platform 34, build-tools 34.0.0).

1. Create `local.properties` in the project root with your Mapbox public token:
   ```
   MAPBOX_ACCESS_TOKEN=pk.xxxx
   ```
2. Build the release APK:
   ```bash
   ./gradlew :app:assembleRelease \
     -Pandroid.signing.store.file=/path/to/keystore \
     -Pandroid.signing.store.password=STORE_PW \
     -Pandroid.signing.key.alias=ALIAS \
     -Pandroid.signing.key.password=KEY_PW
   ```
3. Output: `app/build/outputs/apk/release/app-release.apk`

To build an Android App Bundle (recommended for Play Store):
```bash
./gradlew :app:bundleRelease <same signing flags>
```
Output: `app/build/outputs/bundle/release/app-release.aab`

> **Note:** Release signing is driven by `-Pandroid.signing.*` Gradle properties. If omitted, the build falls back to debug signing so local dev builds still work.

## License

© Sevenko Apps. All rights reserved.