# PlayFetch

<p align="center">
  <strong>Modern open-source Android YouTube & Playlist downloader powered by Jetpack Compose and yt-dlp.</strong>
</p>

<p align="center">
  <a href="https://github.com/sumit0879-dev/PlayFetch/actions/workflows/android-ci.yml">
    <img src="https://github.com/sumit0879-dev/PlayFetch/actions/workflows/android-ci.yml/badge.svg" alt="Android CI" />
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-GPLv3-blue.svg" alt="License: GPL v3" />
  </a>
  <img src="https://img.shields.io/badge/Platform-Android%207.0%2B-3DDC84.svg" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.0-7F52FF.svg" alt="Kotlin 2.0" />
</p>

---

## Features

- **Playlist & Single Video Downloads:** Paste any YouTube playlist or video URL (or share directly from the YouTube app via Android Share Sheet) to inspect items and download either the entire playlist or specific selected videos.
- **Lightweight Native Search:** Search YouTube videos and playlists directly inside PlayFetch without API keys or heavy WebViews.
- **Granular Format & Resolution Control:**
  - **Video + Audio:** `.mp4`, `.mkv`, `.webm` (`2160p`, `1440p`, `1080p`, `720p`, `480p`, `360p`, or `Best`)
  - **Video Only (No Audio):** `.mp4`, `.webm`
  - **Audio Only (No Video):** `.mp3`, `.m4a`, `.opus`, `.flac` with metadata & embedded thumbnails
- **Queue & Individual File Saving:** Downloads run via a persistent Foreground Service queue (sequential or 1–3 concurrent items). Each completed item is immediately exported as an individual playable file into your chosen folder (`<Folder>/<Playlist_Name>/`) — never packed into a ZIP.
- **In-App Engine Updates:** Update `yt-dlp` (`STABLE` or `NIGHTLY`) right from Settings whenever YouTube changes extraction rules.
- **In-App App Updates:** Check GitHub Releases from Settings, download the latest universal APK, and hand it to Android's package installer.

---

## Tech Stack

- **Language:** Kotlin 2.0
- **UI:** Jetpack Compose + Material 3 (Dynamic Color)
- **Architecture:** Clean Architecture + MVVM (`domain`, `data`, `service`, `ui`)
- **DI:** Hilt (KSP)
- **Extraction & Muxing:** [`youtubedl-android`](https://github.com/junkfood02/youtubedl-android) (`yt-dlp` + `FFmpeg`)
- **Persistence & Storage:** Room, DataStore Preferences, SAF (`DocumentFile`) + `MediaStore`
- **Background Work:** Foreground Service (`dataSync`) + Coroutines

---

## Project Structure

```text
PlayFetch/
├── app/src/main/java/com/sumit/playfetch/
│   ├── di/               # Hilt dependency injection modules
│   ├── domain/
│   │   ├── engine/       # Pure Kotlin yt-dlp args builder, JSON parser, sanitizer
│   │   └── model/        # Domain models & presets
│   ├── data/
│   │   ├── downloader/   # YoutubeDL engine wrapper & SAF/MediaStore exporter
│   │   ├── local/        # Room database & DAOs
│   │   ├── preferences/  # DataStore user preferences
│   │   └── repository/   # Download queue repository
│   ├── service/          # Foreground download queue service & notifications
│   └── ui/               # Compose screens (Home, Search, Queue, Settings)
├── app/src/test/         # Unit tests for argument builder, parser, sanitizer
├── docs/superpowers/     # Design spec & implementation plan
└── .github/workflows/    # GitHub Actions CI & APK build workflow
```

---

## Building From Source

### Prerequisites
- JDK 17
- Android SDK (API 35)

### Build Commands
```bash
# Run unit tests
./gradlew testDebugUnitTest

# Run Android Lint
./gradlew lintDebug

# Build installable APK
./gradlew assembleDebug
```

Built APKs will be in `app/build/outputs/apk/debug/`.

## Automated Releases and App Updates

Every successful `Android CI & APK Build` run on `main` triggers the `Release Android APK` workflow. It rebuilds the exact tested commit, signs a universal APK, and publishes a versioned GitHub release. The app checks the latest stable release from Settings and uses Android's package installer to apply an update; Android requires the user to confirm installation.

To enable signed releases, create a persistent Android signing keystore and add these repository Actions secrets under **Settings → Secrets and variables → Actions**:

- `ANDROID_KEYSTORE_BASE64`: Base64-encoded keystore file
- `ANDROID_KEYSTORE_PASSWORD`: Keystore password
- `ANDROID_KEY_ALIAS`: Signing key alias
- `ANDROID_KEY_PASSWORD`: Signing key password

Keep a secure backup of the keystore. Every release must use the same signing key or Android will reject it as an update. Do not commit the keystore or passwords to the repository.
The existing published APKs were debug-signed; users upgrading from those builds may need to uninstall the old app once before installing the first release-signed APK. This removes local app data.

---

## Disclaimer

PlayFetch is built for personal and educational use (such as downloading copyright-free, Creative Commons, or personally owned content). Respect content creators' rights and applicable terms of service.

## License

Licensed under the [GNU General Public License v3.0](LICENSE).
