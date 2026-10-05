# Class Recorder Uploader

A white, emoji-free interface for getting class recordings into one Google Drive inbox.

## Projects

- **`native-android/`**: standalone Kotlin Android Studio application. Room, WorkManager, Material 3 Compose, SAF folder access, Google Drive authorization and resumable uploads. This is the functional Android deliverable.
- **`src/`**: responsive Expo Router interface preview with sample recordings. Search, filters, retry queue state, details, pagination, history, and settings work locally. The preview does not authenticate with Google or upload files; those features run in the Kotlin project.

Open `native-android` in Android Studio. See [Android setup and OAuth configuration](native-android/README.md).

## Preview

```sh
npm ci
npx expo start --web
```

The preview uses a demo account and eight sample recordings. Preferences and demo queue changes persist in browser local storage. No credentials are needed to explore it.

## Checks

```sh
px expo lint
npnx tsc --noEmit
# With the preview on port 8081 and Chrome installed:
node scripts/check-preview.cjs
```

For Android build, Kotlin compilation, lint, and reliability tests:

```sh
cd native-android
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

Use `gradlew.bat` on Windows. Java 17 and Android SDK platform 37 are required.
