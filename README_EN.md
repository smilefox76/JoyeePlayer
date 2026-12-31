# JoyeePlayer

JoyeePlayer is a lightweight, fully offline Android music player focused on local folder browsing. It supports lossless and common audio formats including APE, FLAC, WAV, AIFF, ALAC, WV, TTA, DSF, DFF, DTS, MPC, WMA, MP3, M4A, OGG, and OPUS.

The app uses Kotlin and Jetpack Compose for the interface, AndroidX Media3 for playback and media sessions, and a native FFmpeg 7.1 audio decoder built into the app. It does not request the `INTERNET` permission.

## Features

- Folder-first local music browsing
- Recursive folder expansion with CUE track expansion and small-file filtering
- Custom playlists and an independent playback queue
- Artist, album, and folder browsing
- Search, favorite folders, sorting, and track multi-selection
- CUE sheet parsing with exact track boundaries
- Embedded and external `.lrc` lyrics
- Embedded artwork and cover thumbnails
- Headphone controls and lock-screen or notification media controls
- Resume playback, repeat and shuffle modes, and a sleep timer
- English and Simplified Chinese UI, with an in-app language selector and system-default option
- Track properties and audio format information
- Persistent SQLite metadata cache and crash/session diagnostics
- Material 3 interface with light and dark themes

## Architecture

The app is organized into one Gradle module, `:app`.

- `MainActivity` initializes application state, storage access, playback control, and Compose UI.
- `JoyeePlayerApp` is the top-level UI coordinator. It displays three main pages:
  - Folder browser
  - Playlists and playback queue
  - Now playing
- `JoyeePlaybackService` owns the Media3 `MediaSessionService`, foreground playback service, notifications, audio focus, and media controls.
- `PlayerControllerManager` connects the UI to `MediaController` and manages queue operations and resume state.
- `AudioFileScanner` discovers audio files and CUE sheets, retrieves metadata, and manages cover caching.
- `PlaylistRepository` persists playlists, favorite folders, and metadata in SQLite.
- `PreferencesStore` stores the last folder, playback position, sorting, playback mode, font scale, and preferred language.
- `CueParser` and `LrcLyricProvider` provide CUE track splitting and synchronized lyrics.
- `AudioDecoderBridge` is the Kotlin interface for the native FFmpeg decoder.

Native C++ code is located in `app/src/main/cpp/`. The FFmpeg cross-compilation script is in `native/ffmpeg-build/build_android.sh`.

For the full design and data-flow description, see [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Playback Pipeline

```text
Folder browser or playlist
        |
        v
PlayerControllerManager
        |
        v
AndroidX Media3 MediaController
        |
        v
JoyeePlaybackService / ExoPlayer
        |
        v
FfmpegProgressiveMediaExtractor
        |
        v
JNI / libjoyee_audio
        |
        v
FFmpeg 7.1 native audio decoder
```

The native engine opens local audio files directly, decodes PCM data, resamples it for ExoPlayer, and supports embedded metadata, artwork, and lyrics extraction.

## Requirements

- Android 8.0 or newer
- Android NDK 27.2.12479018
- CMake 3.22.1
- JDK 17
- Gradle 8.11.1 or a compatible wrapper invocation
- An `arm64-v8a` Android device or emulator

The app targets Android SDK 35 and uses commit count as its build number.

## Building

### 1. Build the native FFmpeg libraries

The CI workflow and build script require a complete Git history because the app derives `versionCode` from the commit count.

```bash
chmod +x native/ffmpeg-build/build_android.sh
bash native/ffmpeg-build/build_android.sh
```

This creates the native FFmpeg static libraries under `app/src/main/cpp/ffmpeg`.

### 2. Build the APK

On Linux or macOS:

```bash
./gradlew assembleDebug
```

The debug APK is generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

To build both debug and release variants:

```bash
./gradlew assembleDebug assembleRelease
```

If no release keystore is configured, the release variant falls back to debug signing for local builds.

## Permissions

The app requests access to local audio and external storage where required by the Android version. Android 11 and newer may require **All files access** for local folder browsing.

The app also requests notification, foreground service, and wake-lock permissions needed for playback and media controls.

It does not request `android.permission.INTERNET`, and the GitHub Actions workflow verifies that both APK variants contain no internet permission.

## Main Entry Points

- `app/src/main/AndroidManifest.xml`: declares the launcher activity and playback service.
- `app/src/main/java/com/joyee/player/MainActivity.kt`: application and permission setup.
- `app/src/main/java/com/joyee/player/ui/JoyeePlayerApp.kt`: top-level Compose UI coordinator.
- `app/src/main/java/com/joyee/player/player/JoyeePlaybackService.kt`: Media3 playback service.
- `app/src/main/java/com/joyee/player/player/PlayerControllerManager.kt`: controller and queue logic.
- `app/src/main/java/com/joyee/player/nativebridge/AudioDecoderBridge.kt`: native audio bridge.
- `app/src/main/cpp/joyee_audio_jni.cpp`: JNI and FFmpeg decoder implementation.
- `app/src/main/java/com/joyee/player/storage/AudioFileScanner.kt`: scanning and metadata discovery.
- `app/src/main/java/com/joyee/player/data/JoyeeDatabaseHelper.kt`: SQLite persistence.

## Suggested Reading Path

1. Start with this README for the product summary.
2. Read `docs/ARCHITECTURE.md` for module boundaries and data flow.
3. Open `MainActivity.kt`, then `JoyeePlayerApp.kt`, to follow UI initialization.
4. Read `JoyeePlaybackService.kt` and `PlayerControllerManager.kt` to understand playback.
5. Read `AudioDecoderBridge.kt` and `joyee_audio_jni.cpp` to follow native decoding.
6. Finish with `AudioFileScanner.kt` and `JoyeeDatabaseHelper.kt` for storage and metadata behavior.
