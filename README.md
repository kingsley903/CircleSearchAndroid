# Circle Search for Android

Kotlin overlay utility for Android 8.0+ (API 26+), including Samsung Galaxy S8 on Android 9 / API 28.

## Features

- Draggable floating trigger bubble using `TYPE_APPLICATION_OVERLAY`.
- Android MediaProjection consent flow initiated when the bubble is tapped.
- Full-screen frozen screenshot with finger-drawn lasso selection.
- Cropped JPEG shared to Google app / Android chooser for visual search.
- Optional OpenAI-compatible vision endpoint with an on-screen result card.
- SharedPreferences settings and GitHub Actions APK build.

## Build without Android Studio

1. Push the entire project to a GitHub repository.
2. Open **Actions → Build Circle Search APK**.
3. Wait for the workflow to complete.
4. Download `circle-search-debug-apk` and extract `app-debug.apk`.

CI installs JDK 17, Gradle 8.7 and Android SDK, generates the wrapper JAR if absent, runs `./gradlew assembleDebug`, and uploads the APK.

## Device setup

1. Install and open Circle Search.
2. Grant **Display over other apps**.
3. Choose Google Visual Search or configure an HTTPS vision API endpoint, key and model.
4. Save settings and start the floating circle button.
5. Tap the bubble and approve Android's screen-capture consent prompt.
6. Draw around the screen region. The crop is shared to Google/chooser or analyzed by the configured AI endpoint.

## Compatibility and Android restrictions

- Min SDK 26; target SDK 34.
- API 26–28 use the two-argument `startForeground()` call.
- API 29+ upgrades the service to the `mediaProjection` foreground-service type only after the user has approved capture. The idle bubble service uses `dataSync` foreground-service type.
- The `FOREGROUND_SERVICE_MEDIA_PROJECTION` and `FOREGROUND_SERVICE_DATA_SYNC` permissions are declared for Android 14+.
- MediaProjection requires user consent. This app cannot silently capture other apps.
- Secure/DRM surfaces may be blank in screenshots.
- Google Lens routing is not a public stable API. The app shares the JPEG to the Google app package and falls back to the Android chooser if no matching activity handles it.
- Vision endpoint must accept OpenAI-compatible chat completions with image URL content blocks.
- API keys are stored in app-private SharedPreferences and are not encrypted by this implementation. Use a restricted key and protect device backups.
- Android/OEM builds may impose additional overlay or background execution restrictions.

## Project layout

```text
.
├── .github/workflows/build-apk.yml
├── app/build.gradle.kts
├── app/src/main/AndroidManifest.xml
├── app/src/main/java/com/example/circlesearch/
│   ├── AppConfig.kt
│   ├── MainActivity.kt
│   ├── TransparentCaptureActivity.kt
│   ├── CircleOverlayService.kt
│   ├── CircleSelectionView.kt
│   └── VisualSearchDispatcher.kt
├── app/src/main/res/layout/activity_main.xml
├── app/src/main/res/values/styles.xml
├── app/src/main/res/xml/file_paths.xml
├── build.gradle.kts
├── gradle.properties
├── gradle/wrapper/gradle-wrapper.properties
├── gradlew
├── gradlew.bat
└── settings.gradle.kts
```
