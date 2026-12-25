# OP Recorder — Standalone Android Screen Recorder

Built with **Kotlin**, **Jetpack Compose**, **MediaProjection**, hardware **MediaCodec**, **DataStore Preferences**, and **MediaStore** (Scoped Storage).

Runs **100% locally on your Android device** — no login screen, no accounts, no admin panel, no backend server, no database, and zero `INTERNET` permission. The original app logo and adaptive launcher icon (`ic_launcher_background.xml` / `ic_launcher_foreground.xml`) are kept unchanged.

## Features Included
- **Direct Launch**: opens straight into the screen recorder home screen (`Collection`, `Edit`, `Settings`).
- **Video Quality**: **1440p (2K)**, **1080p**, and **720p** at **30 FPS** or **60 FPS**.
- **Bitrates**: Video **Auto, 8, 12, 16, 24, 32 Mbps**; Audio **64, 128, 192, 256 kbps** (AAC 48 kHz).
- **Sound Source Page**: 4 distinct-icon modes (Mic only, Device audio only, Internal + Mic, Mute), **0%–200%** gain sliders, live RMS level meters, soft-knee clipping protection.
- **Orientation**: Adaptive, Landscape, or Portrait.
- **Duration & Countdown**: optional countdown (**0s, 3s, 5s, 10s**) and maximum recording duration up to **5 hours (300 minutes)**.
- **Floating Recording Button**: draggable, auto-dims after 2s idle, wakes on tap/drag, configurable size/opacity, remembers position.
- **Brush Overlay & Screenshot**: live screen drawing (color, size, undo, clear, close) and in-session PNG screenshots.
- **Gallery (Collection) & Editor**: Videos, Photos, and Audio tabs plus built-in lossless **Trim** and **Compress** saving to `Movies/OPRecorder`, `Pictures/OPRecorder`, and `Music/OPRecorder`.

## Option 1: Build the APK on a Computer (Android Studio)
1. Unzip `OP-Recorder-AndroidStudio.zip` and open the `OPRecorder` folder in **Android Studio Ladybug (2024.2.1)+**.
2. Let Gradle sync (uses JDK 17 and Android SDK 35 — managed automatically by Android Studio).
3. Choose **Build > Build App Bundle(s) / APK(s) > Build APK(s)** for a Debug APK, or **Build > Generate Signed App Bundle or APK > APK** (V2 Signature) for a Release APK.
   - Output: `app/build/outputs/apk/debug/app-debug.apk`

## Option 2: Build the APK from Your Phone (No PC Needed)
You can compile the APK in the cloud for free using **GitHub Actions** in your mobile browser:
1. Extract `OP-Recorder-AndroidStudio.zip` using your phone's file manager.
2. On **github.com**, create a new private repository and upload the files from inside `OPRecorder`.
3. Open the **Actions** tab → **set up a workflow yourself**, name it `.github/workflows/build-apk.yml`, and paste:
   ```yaml
   name: Build Debug APK
   on: workflow_dispatch
   jobs:
     build:
       runs-on: ubuntu-latest
       steps:
         - uses: actions/checkout@v4
         - uses: actions/setup-java@v4
           with:
             distribution: temurin
             java-version: "17"
         - uses: android-actions/setup-android@v3
         - uses: gradle/actions/setup-gradle@v4
           with:
             gradle-version: "8.9"
         - run: gradle assembleDebug --no-daemon
         - uses: actions/upload-artifact@v4
           with:
             name: OP-Recorder-debug-apk
             path: app/build/outputs/apk/debug/app-debug.apk
   ```
4. Tap **Commit changes**, go back to **Actions → Build Debug APK → Run workflow**.
5. After it finishes (~2–4 minutes), tap the completed run and download **OP-Recorder-debug-apk**, unzip it, and tap `app-debug.apk` to install.
