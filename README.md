# AnyVideo Downloader - Android App

A modern, high-performance Android Video Downloader app built with **Kotlin**, **Jetpack Compose (Material 3)**, **AndroidX Media3 (ExoPlayer)**, and **Room Database**.

---

## Features

- 🌐 **In-App Browser & Video Sniffer**:
  - Browse any website or search directly inside the app.
  - Automatically intercepts HTTP network streams (`.mp4`, `.webm`, `.mkv`, `.m3u8`, etc.).
  - Injects HTML5 DOM inspector to detect dynamically loaded video sources.
  - Floating Download Action Button with a real-time badge count showing detected video streams.
  - Download quality bottom sheet showing resolutions and one-tap download.

- 🔗 **Direct Link Downloader**:
  - Paste any direct video URL (.mp4, .webm, .mkv, .mov) with one tap from clipboard.
  - Custom filename support.
  - Included sample test videos (Big Buck Bunny, Blender open movies) for quick verification.

- 🚀 **Background Download Manager**:
  - Powered by Android's native `DownloadManager` for resilient background downloads.
  - Real-time progress updates (downloaded bytes, total size, percentage).
  - Handles network reconnects and battery optimizations automatically.
  - Integrated with Android notifications.

- 🎬 **Built-in Media3 (ExoPlayer) Video Player**:
  - Fullscreen video playback for downloaded files or stream preview.
  - Play/pause, seek bar, time display, and back navigation.

- 📂 **Downloads Library & Management**:
  - Filter by All, Active, and Completed downloads.
  - One-tap playback.
  - File sharing via `FileProvider` to WhatsApp, Telegram, Drive, etc.
  - Clean deletion of files and database records.

- 📲 **System Share Sheet Receiver**:
  - Share links directly from Chrome, Twitter/X, Reddit, or any browser into AnyVideo Downloader to start downloading immediately.

---

## Project Structure

```
VideoDownloaderApp/
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/videodownloader/app/
│       │   ├── VideoDownloaderApp.kt        # Application class & DB init
│       │   ├── MainActivity.kt              # Main entry & Intent handler
│       │   ├── model/
│       │   │   └── VideoModels.kt           # Room Entity & DetectedVideo
│       │   ├── data/
│       │   │   ├── local/
│       │   │   │   ├── DownloadDao.kt       # Room Dao
│       │   │   │   └── DownloadDatabase.kt  # Room DB
│       │   │   ├── downloader/
│       │   │   │   └── AppDownloadManager.kt# Native DownloadManager service
│       │   │   └── sniffer/
│       │   │       └── VideoSnifferHelper.kt# WebView & JS Sniffer engine
│       │   └── ui/
│       │       ├── theme/                   # Material 3 dark/light theme
│       │       ├── navigation/              # Compose Navigation & routes
│       │       └── screens/
│       │           ├── browser/             # WebView + Sniffer + FAB modal
│       │           ├── direct/              # Direct link paste & samples
│       │           ├── downloads/           # History, progress & actions
│       │           └── player/              # Media3 ExoPlayer screen
│       └── res/
│           ├── values/ (strings, colors, themes)
│           ├── xml/ (network_security_config, file_paths)
│           └── drawable/ & mipmap/ (adaptive icons)
├── gradle/
│   ├── libs.versions.toml                   # Gradle Version Catalog
│   └── wrapper/gradle-wrapper.properties
├── build.gradle.kts                         # Root build config
├── settings.gradle.kts                      # Module registry
└── README.md
```

---

## How to Open and Run in Android Studio

1. Open **Android Studio** (Hedgehog, Iguana, Jellyfish, Koala, Ladybug or newer).
2. Click **File -> Open...** and select the folder:
   ```
   c:\Users\user\OneDrive\Desktop\Ai Training\VideoDownloaderApp
   ```
3. Android Studio will automatically sync the Gradle project using `gradle/libs.versions.toml`.
4. Connect an Android device (via USB or WiFi debugging) or start an Android Emulator (API 24 to API 35).
5. Click the green **Run** button (or press `Shift + F10`) to build and launch the app.

---

## Storage & Permissions

- **Scoped Storage**: Downloaded videos are stored safely in `Movies/VideoDownloader/` accessible by the device Gallery and file manager without requiring invasive storage permissions on Android 10+.
- **Notifications**: On Android 13+ (API 33+), the app prompts for `POST_NOTIFICATIONS` to show live download status in the status bar.
