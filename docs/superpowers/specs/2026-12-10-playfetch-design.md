# PlayFetch Design Specification

**Date:** 2026-12-10  
**Project:** PlayFetch (Android Open-Source YouTube & Playlist Downloader)  
**Repository:** `https://github.com/sumit0879-dev/PlayFetch`

---

## 1. Goal & Product Vision

PlayFetch is a modern, open-source Android application built in 100% Kotlin + Jetpack Compose that lets users:
1. Paste any YouTube playlist or single video URL (or share directly from the YouTube app via Android Share Sheet) to inspect all videos.
2. Search YouTube videos and playlists natively inside the app without requiring a YouTube Data API key or embedding a heavy WebView browser.
3. Download either an entire playlist, a custom subset of selected videos from a playlist, or a single video.
4. Choose exact output mode, resolution, and container/extension:
   - **Video + Audio:** `.mp4`, `.mkv`, `.webm` at `2160p`, `1440p`, `1080p`, `720p`, `480p`, `360p`, or `Best`
   - **Video Only (No Audio):** `.mp4`, `.webm` at `2160p`, `1440p`, `1080p`, `720p`, `480p`, `360p`, or `Best`
   - **Audio Only (No Video):** `.mp3`, `.m4a`, `.opus`, `.flac` with metadata & embedded thumbnail
5. Download playlists safely via a background Foreground Service queue (sequential by default, configurable 1–3 concurrent items) where **each video is saved immediately as an individual playable file** inside `<ChosenFolder>/<Playlist_Name>/` (never bundled into a ZIP).

---

## 2. Constraints & Technical Decisions

- **Platform:** Android (`minSdk = 24`, `compileSdk = 35`, `targetSdk = 35`), JVM 17.
- **UI:** Jetpack Compose + Material 3 (Material You dynamic colors on Android 12+).
- **Architecture:** Single-module `:app` with Clean Architecture layers (`domain`, `data`, `service`, `ui`, `di`), Hilt DI, Coroutines/StateFlow.
- **Extraction & Media Engine:** `io.github.junkfood02.youtubedl-android:library:0.18.1` and `:ffmpeg:0.18.1` (`yt-dlp` + `FFmpeg` + Python runtime). Requires `android:extractNativeLibs="true"` and `packaging.jniLibs.useLegacyPackaging = true`.
- **In-App Engine Update:** Built-in `yt-dlp` updater (`UpdateChannel.STABLE` / `NIGHTLY`) in Settings so extraction fixes do not require waiting for an APK release.
- **Storage Strategy (Scoped Storage Safe):**
  - `yt-dlp` downloads and muxes each item inside a per-task staging folder in `context.cacheDir`.
  - On completion, `MediaStorageExporter` immediately streams the finished file to either the user's selected SAF folder (`DocumentFile`) or Android `MediaStore` (`Download/PlayFetch` / `Movies/PlayFetch` / `Music/PlayFetch`), organized into a sanitized subfolder named after the playlist.
  - Staging files are cleaned up immediately after export or cancellation.
- **Persistence:** Room database tracks queued, active, completed, paused/cancelled, and failed items so failed items can be retried without re-downloading completed ones. DataStore Preferences stores user defaults (output folder URI, default mode/resolution/format, concurrency, Wi-Fi-only toggle).
- **Distribution:** GitHub Releases via GitHub Actions CI/CD (debug/installable APKs built on every push to `main` and tagged release). License: GPL-3.0 (compatible with FFmpeg/yt-dlp ecosystem).

---

## 3. User Flows & Screens

1. **Home / Fetch Tab:**
   - URL input bar with Paste button, Clipboard YouTube link quick-chip, and Share Intent auto-fill (`ACTION_SEND`).
   - Quick-start instructions & recent fetches.
   - Pressing **Fetch** inspects the URL (`--flat-playlist --dump-single-json`) and opens the **Playlist / Video Selection Sheet or Screen**:
     - Shows playlist title, creator, total count, Select All / Deselect All toggle, and per-video checkboxes with thumbnail & duration.
     - Bottom bar opens the **Download Options Sheet** (Mode: Video+Audio / Video-Only / Audio-Only, Resolution selector, Container/Extension selector, Playlist folder toggle) and enqueues selected items.
2. **Search Tab:**
   - Native search bar running `yt-dlp --flat-playlist --dump-single-json "ytsearch15:<query>"`.
   - Displays video/playlist cards with thumbnail, title, uploader, duration, and quick Download / Inspect action.
3. **Downloads / Queue Tab:**
   - Live progress cards for active downloads (progress %, ETA, speed/status line, Cancel button).
   - Filterable/grouped view of Queued, Completed (with "Open" / "Share" actions), and Failed items (with one-tap "Retry" and "Retry All Failed").
   - "Clear Completed" action.
4. **Settings Tab:**
   - Download Folder picker (SAF `OpenDocumentTree` + reset to default `Downloads/PlayFetch`).
   - Default Mode, Resolution, and Format preset.
   - Max Concurrent Downloads (`1` to `3`, default `1`).
   - Wi-Fi Only downloads toggle.
   - **Update yt-dlp Engine** button (`STABLE` / `NIGHTLY`) showing current version & status.
   - About / GitHub link / GPL-3.0 info.

---

## 4. Non-Goals (v1.0)

- No embedded WebView YouTube browser.
- No ZIP bundling of playlists.
- No Play Store compliance workarounds (explicitly distributed as an open-source GitHub project).
