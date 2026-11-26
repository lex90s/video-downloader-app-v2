# Video Downloader

An Android app that saves videos from social media using the phone's **Share** button.

## What works so far

- The app shows up in the Share menu when you share a link from another app.
- It finds the link in what was shared and shows it, along with the site name (X, Instagram or TikTok).
- It shows the link with a **Download** button. When you press it, the app downloads the video with [yt-dlp](https://github.com/yt-dlp/yt-dlp) and saves it to the gallery, in **Movies > Video Downloader**.
- Downloads run in the background with a notification, so you can leave the app. Tap the "Video saved" notification to watch.
- yt-dlp updates itself once a day, because sites change often.

## Known limits

- Videos only visible to logged-in users can't be downloaded. The app never asks for any account login.
- YouTube links are refused on purpose (Google Play doesn't allow YouTube downloaders). Sharing one shows a "YouTube isn't supported" message instead.
- Android 10 or newer only.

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
| `app/src/main/java/.../Downloader.kt` | Downloads the video with yt-dlp and saves it to the gallery. |
| `app/src/main/java/.../DownloadService.kt` | Runs downloads in the background, one at a time. |
| `app/src/main/java/.../DownloadTracker.kt` | Shares each download's progress between the background service and the screen. |
| `app/src/main/java/.../DownloadViewModel.kt` | Starts a download and follows its progress for the screen. |
| `app/src/main/java/.../Notifications.kt` | The "Downloading", "Video saved" and "Couldn't download" notifications. |
| `app/build.gradle.kts` | App settings: ID, version, supported Android versions, libraries. |
| `gradle/libs.versions.toml` | The list of libraries and their versions. |
