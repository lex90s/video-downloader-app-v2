# Keepframe

An Android app that saves videos from web pages using the phone's **Share** button, so you can watch them offline. It's meant for videos you made yourself or have permission to save.

## What works so far

- The app shows up in the Share menu when you share a link from another app.
- It finds the link in what was shared and shows it. The app never names other apps or sites on screen, except to say YouTube and Patreon aren't supported.
- It shows the link with a **Download** button. When you press it, the app downloads the video with [yt-dlp](https://github.com/yt-dlp/yt-dlp) and saves it to the gallery, in **Movies > Keepframe**.
- You can also open the app and paste a link to any web page, then press **Find videos**. Shared links that aren't from the big social media apps go through the same step.
- **Find videos** looks at the page first. One video: you get a **Download** button. Several: you get a list with a tick box, title and preview picture for each, plus **Select all**, and only the ticked ones download, one after another. None: the app says "No videos found on this page".
- Before pressing **Download** you can pick a **Quality**: Best, 1080p, 720p, 480p or 360p. Lower ones make smaller files. If the site doesn't have that size, the closest smaller one is used (or the smallest it has). The app remembers your choice for next time. Some posts only come in one size, so the choice makes no difference there.
- Downloads run in the background with a notification, so you can leave the app. Tap the "Video saved" notification to watch.
- You can **Cancel** a download once it has started, on the app's screen or with the **Cancel** button in the notification. When several videos are lined up, **Cancel all** stops them all. A cancelled download saves nothing, and **Download again** restarts it.
- There's no Close button: press your phone's Home or Back button to leave the app. Downloads carry on.
- The first time the app opens, it shows a notice: only save videos you made yourself or have permission to save. Nothing happens until you tap **I understand**.
- yt-dlp (the download engine) is built into the app. Test builds (Android Studio's green **Run** button) also fetch the newest yt-dlp once a day. Google Play builds don't, because Play doesn't allow apps to download program code from outside Play: they use the copy built into the app, so every Play update must include a fresh copy (see below).

## Known limits

- Videos only visible to logged-in users can't be downloaded. The app never asks for any account login.
- YouTube links are refused on purpose (Google Play doesn't allow YouTube downloaders). Sharing one shows a "YouTube isn't supported" message instead.
- Patreon links are refused on purpose too, with a "Patreon isn't supported" message. The list of refused sites is `BlockedSite` in `SharedLink.kt`.
- Some web pages load their videos with scripts that yt-dlp can't see. Those show "No videos found on this page".
- Android 10 or newer only.

## How to run it

1. Install [Android Studio](https://developer.android.com/studio).
2. In Android Studio, choose **File > New > Project from Version Control**, paste this repository's address, and click **Clone**.
3. Wait for the "Gradle sync" bar at the bottom to finish.
4. Plug in your Android phone (with USB debugging on) or start an emulator, then click the green **Run** ▶ button.

## Before every Google Play update

1. Get the newest yt-dlp: open <https://github.com/yt-dlp/yt-dlp/releases/latest>, scroll to **Assets**, and click the file called just **yt-dlp** (no ending like .exe) to download it.
2. Rename the downloaded file to **ytdlp** (no dash, no ending) and use it to replace `app/src/main/res/raw/ytdlp`.
3. In `app/build.gradle.kts`, raise `versionCode` by 1 (for example 5 to 6) and change `versionName` (for example "1.0" to "1.1").
4. Build the signed bundle as described in `store-listing/play-console-steps.md`.

## Google Play

Everything for the store listing is in `store-listing/`: the privacy policy, store description, data safety answers, icon and feature graphic, and the step-by-step guide for the Play Console.

## Project layout

| Path | What it is |
| --- | --- |
| `app/src/main/AndroidManifest.xml` | Tells Android the app's name and icon, and that it accepts shared links. |
| `app/src/main/java/.../MainActivity.kt` | The screen you see. |
| `app/src/main/java/.../SharedLink.kt` | Finds the link in shared text and works out which site it's from. |
| `app/src/main/java/.../Downloader.kt` | Lists the videos on a page, downloads them with yt-dlp and saves them to the gallery. |
| `app/src/main/java/.../Quality.kt` | The quality choices (Best, 1080p … 360p) and remembering the last one picked. |
| `app/src/main/java/.../DownloadService.kt` | Runs downloads in the background, one at a time. |
| `app/src/main/java/.../DownloadTracker.kt` | Shares each download's progress between the background service and the screen. |
| `app/src/main/java/.../DownloadViewModel.kt` | Finds the videos on a link, starts the chosen downloads and follows their progress for the screen. |
| `app/src/main/java/.../Notifications.kt` | The "Downloading", "Video saved" and "Couldn't download" notifications. |
| `app/src/main/res/raw/ytdlp` | The copy of yt-dlp built into the app. Replace it before each Play update. |
| `app/src/main/res/values/strings.xml` | The app's name. Change it here and it changes everywhere. |
| `app/build.gradle.kts` | App settings: ID, version, supported Android versions, libraries. |
| `gradle/libs.versions.toml` | The list of libraries and their versions. |
