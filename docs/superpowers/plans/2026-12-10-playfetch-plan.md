# PlayFetch Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build PlayFetch, an open-source Android app (Kotlin + Jetpack Compose) for downloading YouTube playlists, selected playlist items, single videos, and native search results in user-chosen formats/resolutions, hosted on `https://github.com/sumit0879-dev/PlayFetch` with CI APK builds.

**Architecture:** Single `:app` module organized into Clean Architecture layers (`domain`, `data`, `service`, `ui`, `di`). Pure Kotlin domain logic (`YtDlpArgumentBuilder`, `YtDlpJsonParser`, `FilenameSanitizer`) drives `youtubedl-android` inside a Foreground Service + Room-backed queue, staging files in cache and immediately exporting each finished file to SAF/MediaStore.

**Tech Stack:** Kotlin 2.0.21, AGP 8.7.3, Jetpack Compose BOM 2024.12.01, Material 3, Hilt 2.52 (KSP), Room 2.6.1, DataStore 1.1.1, Coil 2.7.0, Kotlinx Serialization 1.7.3, `io.github.junkfood02.youtubedl-android:library:0.18.1` + `:ffmpeg:0.18.1`.

**Spec:** `docs/superpowers/specs/2026-12-10-playfetch-design.md`

## Global Constraints

- `minSdk = 24`, `compileSdk = 35`, `targetSdk = 35`, JVM target `17`.
- `android:extractNativeLibs="true"` and `packaging.jniLibs.useLegacyPackaging = true` required for `youtubedl-android`.
- Every completed playlist item must be exported immediately as an individual playable file into the playlist folder (no ZIP).
- `YoutubeDL.getInstance().execute(request, processId, callback)` must be called with `processId` as 2nd arg and `callback` as 3rd arg.

## Review Focus

- Malformed or non-YouTube URLs / empty search queries must surface clear validation errors without invoking `yt-dlp`.
- Playlist titles or video titles containing `/` `\` `:` `*` `?` `"` `<` `>` `|` or leading/trailing dots must sanitize safely to valid Android/FAT32 filenames.
- Partial/failed playlist items must leave completed items saved & playable and mark only failed items as `FAILED` for retry.
- Android 13+ (`POST_NOTIFICATIONS`) and Android 7–9 (`WRITE_EXTERNAL_STORAGE`) permissions must be handled gracefully without crashing if denied.
- Cancelling an active download must call `destroyProcessById(processId)` and clean up its staging directory.

---

### Task 1: Environment, GitHub Repo & Project Scaffolding
- Initialize Git repo in `e:\Projects\PlayFetch`, create public GitHub repo `sumit0879-dev/PlayFetch`, add `LICENSE` (GPL-3.0), `.gitignore`, `README.md`, `CONTRIBUTING.md`, `.github/ISSUE_TEMPLATE/*`, `.github/PULL_REQUEST_TEMPLATE.md`, `.github/workflows/android-ci.yml`.
- Install/configure JDK 17 + Android SDK build-tools/platform-35 locally (or verify Gradle wrapper + CI) so we can run unit tests & APK builds directly.
- Scaffold Gradle files (`settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `gradle.properties`, Gradle Wrapper `8.11.1`).

### Task 2: Domain Models & Pure Engine Logic (TDD)
- Create `domain/model/*`: `DownloadModels.kt`, `InspectionModels.kt`, `DownloadTask.kt`.
- Create `domain/engine/FilenameSanitizer.kt`, `YtDlpArgumentBuilder.kt`, `YtDlpJsonParser.kt`.
- Write JUnit4 unit tests in `app/src/test/java/com/sumit/playfetch/domain/engine/`:
  - `FilenameSanitizerTest.kt`
  - `YtDlpArgumentBuilderTest.kt`
  - `YtDlpJsonParserTest.kt`
- Verify tests fail first, implement, verify tests pass.

### Task 3: Data Layer (Room DB, DataStore Settings, YoutubeDlEngine, MediaStorageExporter)
- `data/local/DownloadTaskEntity.kt`, `DownloadTaskDao.kt`, `PlayFetchDatabase.kt`
- `data/preferences/SettingsPreferences.kt` (DataStore)
- `data/downloader/YoutubeDlEngine.kt` (init, inspectUrl, search, download with progress/cancel, updateYoutubeDl)
- `data/downloader/MediaStorageExporter.kt` (SAF `DocumentFile` + `MediaStore` + legacy File export + media scan)
- `di/AppModule.kt` + `PlayFetchApplication.kt`

### Task 4: Background Download Queue Service & Controller
- `service/DownloadNotificationHelper.kt`
- `service/DownloadForegroundService.kt` (foreground service running Room-backed queue with configurable concurrency 1–3, Wi-Fi check, cancel by `processId`, immediate per-item export)
- `data/repository/DownloadRepository.kt` (enqueue single/playlist items, retry, pause/cancel, clear completed)
- `AndroidManifest.xml` (permissions: `INTERNET`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`, `WRITE_EXTERNAL_STORAGE` maxSdkVersion 28, `ACCESS_NETWORK_STATE`, `ACTION_SEND` intent filter, `extractNativeLibs="true"`).

### Task 5: Jetpack Compose UI & Navigation
- `ui/theme/*` (Material 3 + Dynamic Color)
- `ui/components/FormatSelectionSheet.kt` (Mode tabs: Video+Audio / Video-Only / Audio-Only, Resolution chips, Extension chips, Folder override)
- `ui/home/HomeScreen.kt` & `HomeViewModel.kt` (URL input, clipboard chip, Share intent intake, playlist/single inspection, video multi-select checklist)
- `ui/search/SearchScreen.kt` & `SearchViewModel.kt` (Native search via `ytsearch15:`, results list, click to configure & download)
- `ui/queue/QueueScreen.kt` & `QueueViewModel.kt` (Active progress cards, Queued/Completed/Failed tabs or sections, Open/Share/Retry/Cancel/Clear)
- `ui/settings/SettingsScreen.kt` & `SettingsViewModel.kt` (SAF folder picker, default presets, concurrency slider, Wi-Fi only, `yt-dlp` updater, About)
- `MainActivity.kt` & `PlayFetchNavHost.kt` (Bottom navigation bar + Share intent handling + notification permission request)

### Task 6: Verification, Review, CI Push & APK Build Loop
- Run `./gradlew testDebugUnitTest` and `./gradlew assembleDebug` (plus `lintDebug`).
- Dispatch specialized subagent reviews (Code Reviewer + Security Auditor) on the codebase and address any real issues.
- Commit cleanly, push to `main` on `https://github.com/sumit0879-dev/PlayFetch`, monitor GitHub Actions CI run until green, verify APK artifact/release is downloadable and ready for mobile installation.
