# Video Downloader

An Android app that saves videos from social media using the phone's **Share** button.

## What works so far

- The app shows up in the Share menu when you share a link from another app.
- It finds the link in what was shared and shows it, along with the site name (X, Instagram or TikTok).
- Downloading isn't built yet.

## How to run it

1. Install [Android Studio](https://developer.android.com/studio).
2. In Android Studio, choose **File > New > Project from Version Control**, paste this repository's address, and click **Clone**.
3. Wait for the "Gradle sync" bar at the bottom to finish.
4. Plug in your Android phone (with USB debugging on) or start an emulator, then click the green **Run** ▶ button.

## Project layout

| Path | What it is |
| --- | --- |
| `app/src/main/AndroidManifest.xml` | Tells Android the app's name and icon, and that it accepts shared links. |
| `app/src/main/java/.../MainActivity.kt` | The screen you see. |
| `app/src/main/java/.../SharedLink.kt` | Finds the link in shared text and works out which site it's from. |
| `app/build.gradle.kts` | App settings: ID, version, supported Android versions, libraries. |
| `gradle/libs.versions.toml` | The list of libraries and their versions. |
