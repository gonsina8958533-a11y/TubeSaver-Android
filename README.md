# TubeSaver for Android (Standalone Native APK)

A real, standalone, open-source (**MIT License**) Android app written in **Kotlin + Jetpack Compose** with embedded **`yt-dlp` + `FFmpeg`** (`youtubedl-android`). No PC required after installing the APK!

## Features

- **Real Standalone `.apk`** — runs 100% on your phone (no PC, no Wi-Fi link, no browser needed).
- **Custom TubeSaver App Icon** (adaptive launcher icon for all Android phones).
- **Share Directly from YouTube** — tap **Share → TubeSaver** inside YouTube and a **transparent bottom-sheet popup slides up right over YouTube** without leaving the app!
- **Clear Quality Tiers** — switch between **Video (MP4)** (`4K`, `2K`, `1080p High`, `720p Standard`, `480p / 360p Basic`) and **Audio (MP3 / M4A)** (`320 kbps High`, `192 kbps Standard`, `128 kbps Basic`, `Original M4A`) with estimated file sizes.
- **Auto-Save to `Downloads/TubeSaver/`** — automatically triggers `MediaScannerConnection` so finished videos and MP3s show up right inside Gallery, Music, and Files.
- **Background Foreground Service** — live progress notification with **Cancel** button.
- **In-App `Update` Button** — updates `yt-dlp` directly on your phone without reinstalling the APK.

## How to Get Your Real `TubeSaver.apk` (No Android Studio Needed!)

1. Create a new repository on [GitHub](https://github.com/new) (e.g. `TubeSaver-Android`).
2. Upload/push this folder to that repository (on the `main` branch).
3. Open the **Actions** tab on GitHub — the **Build TubeSaver APK** workflow starts automatically!
4. Wait ~4–6 minutes for the green checkmark.
5. Click the workflow run → scroll to **Artifacts** → download **`TubeSaver-APKs`**.
6. Unzip and install **`app-arm64-v8a-debug.apk`** on your Android phone (use `app-universal-debug.apk` if your phone is older 32-bit).

*(Tip: Pushing a tag like `v1.0.0` automatically attaches the APKs to a GitHub Release!)*

## Build Locally (Optional)

If you have Android Studio (JDK 17 + Android SDK 35 + Gradle 8.9):

```bash
gradle assembleDebug
```

APKs are created in `app/build/outputs/apk/debug/`.

## Important Notice

Only download videos you own or have permission to save (such as Creative Commons content), and respect copyright laws and YouTube's Terms of Service. DRM-protected, private, age-restricted, and members-only videos are not supported.

## License

MIT — see [LICENSE](LICENSE).
