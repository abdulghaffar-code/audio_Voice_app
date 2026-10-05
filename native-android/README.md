# Class Recorder Uploader — native Android

Standalone Kotlin application, minimum Android 8.0 (API 26), target/compile Android 17 (API 37). The Material 3 interface always uses a white theme and contains no emojis. It records no audio and uses no backend.

## Open and build

1. Open this directory (`native-android`) as a project in Android Studio with AGP 9.1 support.
2. Select JDK 17 as the Gradle JDK. Install Android SDK platform 37 and SDK build tools 36.0.0 in SDK Manager. AGP 9.1.1 uses Gradle 9.3.1 and built-in Kotlin; do not add the old Kotlin Android plugin.
3. Let Android Studio create `local.properties` for your SDK path, or set `ANDROID_HOME`.
4. Sync Gradle, then run on a device or emulator with Google Play services.

```sh
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
./gradlew :app:signingReport
```

Windows: use `gradlew.bat` instead of `./gradlew`. The APK is produced at `app/build/outputs/apk/debug/app-debug.apk`. No OAuth client secret belongs in this project.

## Google Cloud OAuth setup

1. Create/select a project in [Google Cloud Console](https://console.cloud.google.com/).
2. Enable **Google Drive API** in APIs & Services > Library.
3. Configure Google Auth Platform branding, audience, and consent. For an external app in testing, add your Google account as a test user.
4. Add the non-sensitive scope `https://www.googleapis.com/auth/drive.file` under Data Access. The app does not request full Drive access.
5. Create an OAuth client of type **Android**. Set the package to `com.classrecorder.uploader`.
6. Run `gradlew.bat :app:signingReport` and copy the **SHA-1** for the debug signing certificate into the OAuth client. To obtain it directly after the debug keystore exists:

   ```sh
   keytool -list -v -alias androiddebugkey -keystore ~/.android/debug.keystore -storepass android -keypass android
   ```

7. Register an additional Android OAuth client with the release signing SHA-1 before shipping. If Play App Signing is enabled, use the app-signing SHA-1 shown in Play Console, not just the upload certificate.
8. Allow time for Cloud configuration to propagate, install the matching signed app, and choose **Settings > Connect Google Drive**.

The Expo-side defaults are kept in the repository root `.env` file and documented in `.env.example`. These values are UI/configuration defaults only. The native Android app does not read a web environment file: its OAuth authorization is resolved from the Android package name and signing certificate, and no client secret or refresh token should be added to `.env`.

The Android OAuth client is discovered by package name and signing certificate. No web client ID, `google-services.json`, embedded refresh token, or server is required. Google Identity Services `AuthorizationClient` is the current authorization replacement for deprecated Google Sign-In scope APIs. Google Play services caches the grant; workers request fresh short-lived tokens as needed. The app stores the selected account identity and settings, not access tokens. Sign out disables background uploads and clears the default credential session; it does not revoke access or remove files from Drive. To revoke the grant, use your Google Account's third-party connections settings.

## First run

1. Connect Google Drive in Settings.
2. Choose your recorder output directory with the system **Open document tree** picker and grant read access. Choose a specific subfolder, such as `Recordings/Lectures`.
3. Leave `Classes/Inbox` as the destination or choose **Pick or create folder**. Paths are created one folder at a time. Existing app-accessible folders can also be selected from the list.
4. Enable notifications to see watcher status, queue count, and upload percentage. Denying notifications does not discard queued files.
5. Choose Wi-Fi only or any connected network and select the allowed extensions.
6. Continue using your existing recorder. Return to Overview to inspect progress and retry failed files.

With `drive.file`, arbitrary pre-existing Drive folders are not visible unless explicitly shared with this app through Google's picker. This app lists app-accessible folders and supports automatic creation; it does not embed the web Google Picker. If a separate, inaccessible `Classes` folder exists, a new app-accessible `Classes` folder may be created. Check the destination when first configuring the app.

## Architecture

| Package | Responsibility |
| --- | --- |
| `data/QueueDatabase.kt` | Room entities, durable queue DAO, observation records, fingerprint |
| `data/Preferences.kt` | Private persistent settings and reactive state |
| `drive/DriveService.kt` | Google authorization, account lookup, folder listing/creation, Drive v3 resumable HTTP protocol |
| `drive/UploadProtocol.kt` | Validated byte-range acknowledgements |
| `work/ScanWorker.kt` | SAF enumeration, stability detection, durable local copies, enqueue |
| `work/UploadWorker.kt` | Connected/Wi-Fi constrained, bounded-memory, resumable upload with retry |
| `work/WatcherService.kt` | Foreground notification, FileObserver where readable, SAF ContentObserver, active polling, reboot receiver |
| `work/Scheduler.kt` | Unique periodic scans and unique per-recording WorkManager requests |
| `ui/RecorderViewModel.kt` | MVVM state and user actions |
| `ui/MainActivity.kt` | White Material 3 Compose screens, Google resolution and system permission launchers |

## Reliability and storage

- The queue is a Room database in private app storage. No network is required to scan and enqueue.
- Identity is SHA-256 of document URI, size, and modification time. The primary key and `INSERT IGNORE` make repeated scans idempotent. A changed file is a new version. The same content at another URI is intentionally a different recording.
- A file must have unchanged metadata in two observations separated by at least 30 seconds, with an old enough modification time. During copy, metadata and byte count are checked again. This avoids most active recordings, but no generic folder API can prove that a third-party recorder has finished if it pauses writing for a long time. Prefer a recorder that moves completed recordings into the selected directory, or scan after finishing a lecture.
- Stable files are copied atomically to private app storage before insertion. Enough disk space for the queued copy plus a reserve is required. After queueing, renaming or deleting the source does not lose the private copy. Sources that disappear before being queued cannot be recovered.
- Private copies are deleted only after Drive confirms success and Room records completion. Original recordings and upload history are never deleted by this app. Uninstalling or clearing app data removes the queue and its private copies.
- Each file gets a pre-generated Drive ID, persisted **before** an upload can create it. Every retry checks that ID first. If Drive committed an upload and the connection was lost before confirmation, the retry recognizes the remote file instead of creating a second one.
- Resumable session URLs and acknowledged progress survive process death. One-MiB chunks keep memory bounded. The worker asks Drive for the acknowledged offset before resuming. Expired sessions restart with the same Drive ID. No bearer tokens or session URLs are logged.
- Account email and destination folder ID bind to a queue item when its first upload begins. Switching accounts cannot silently send a previously bound item to another account. Reconnect the original account and retry. Destination changes affect items that have not started uploading.
- One upload runs at a time. Requests have finite timeouts. A worker yields after about seven minutes and resumes through exponential backoff, staying within ordinary WorkManager execution limits without requiring an unlimited foreground upload.
- Connected-network constraints, validated network checks, and exponential retries cover offline periods and transient HTTP 429/5xx/rate-limit errors. Wi-Fi only uses both `UNMETERED` and an explicit Wi-Fi transport check; metered Wi-Fi waits. Permanent permission/quota/folder errors display an actionable failed state.
- A 15-minute periodic scan and a boot/package-replacement receiver restore discovery and scheduling. The active watcher also polls every 30 seconds, observes SAF changes where supported, and uses FileObserver for the queue directory and readable local storage paths.
- SAF document URIs are not filesystem paths. FileObserver cannot watch an arbitrary provider; provider notifications and scans supply the fallback. No `MANAGE_EXTERNAL_STORAGE` or broad media permission is requested. Persisted read grants are checked, and revoked access produces an error.

## Android background limits

WorkManager persists work across ordinary process death and reboot, but its timing is controlled by Android. Fifteen minutes is a minimum interval, not an exact deadline; Doze, quotas, battery saver, and device manufacturers can defer execution. The user must reopen the app after **Force stop** before Android allows background jobs again.

Modern Android imposes a six-hour-per-day budget on background `dataSync` foreground services. The fast watcher stops cleanly before six hours and implements `onTimeout`. It starts from the visible app and is not started by `BOOT_COMPLETED`. Open the app or use Restart fast watcher to start it again when allowed. Periodic scans and the durable upload queue remain independent of the watcher. The persistent notification exists only while the foreground watcher runs.

## Verification checklist on a configured device

1. Grant a local folder, record a supported audio file, and confirm it queues only after settling.
2. Turn off internet for several hours, create multiple recordings, terminate the process, reboot, then restore internet. Check each expected file appears once in Drive.
3. Interrupt a large upload, reopen the app, and confirm progress resumes from Drive's acknowledged range.
4. Kill the process immediately after Drive finishes accepting a file. Verify that retry recognizes the same Drive ID.
5. Disable Wi-Fi while Wi-Fi only is enabled. Verify cellular does not upload. Toggle Wi-Fi only off and confirm it resumes.
6. Switch accounts with a queued upload already bound. Verify it fails with an account mismatch rather than uploading to another account.
7. Revoke the SAF permission or Drive grant. Verify clear error text, preserved queue data, and recovery after reselecting/reconnecting.
8. Deny notification permission, fill device storage, and select an empty folder. Check each state is recoverable.
9. Verify on API 26 and a current API 37 device, including foreground-service timeout and battery restrictions.

Real Google authorization and end-to-end Drive transfer need your OAuth client and a signed device build. Browser sample data is not evidence of a successful Android upload.

## References

- [Android authorization](https://developer.android.com/identity/authorization)
- [Drive resumable uploads and generated IDs](https://developers.google.com/workspace/drive/api/guides/manage-uploads)
- [Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files)
- [Foreground service limits](https://developer.android.com/develop/background-work/services/fgs/timeout)
- [Android 17 SDK](https://developer.android.com/about/versions/17/setup-sdk)
