# Keepframe

An Android app that saves videos from web pages using the phone's **Share** button, so you can watch them offline. It's meant for videos you made yourself or have permission to save.

## What works so far

- The app shows up in the Share menu when you share a link from another app.
- It finds the link in what was shared and shows it. The app never names other apps or sites on screen.
- It shows the link with a **Download** button. When you press it, the app downloads the video with [yt-dlp](https://github.com/yt-dlp/yt-dlp) and saves it to the gallery, in **Movies > Keepframe**.
- You can also open the app and paste a link to any web page, then press **Find videos**. Shared links that aren't from the big social media apps go through the same step.
- **Find videos** looks at the page first. One video: you get a **Download** button. Several: you get a list with a tick box, title and preview picture for each, plus **Select all**, and only the ticked ones download, one after another. None: the app says "No videos found on this page".
- Before pressing **Download** you can pick a **Quality**: Best, 1080p, 720p, 480p or 360p. Lower ones make smaller files. If the site doesn't have that size, the closest smaller one is used (or the smallest it has). The app remembers your choice for next time. Some posts only come in one size, so the choice makes no difference there.
- Only want part of a video? Press **Trim**, next to **Download**, and type where the part starts and ends. Only that part is downloaded, which saves time and data on long videos. It's optional, and only offered when there's one video, not for a list of several. The saved video can start a few seconds early, because videos can only be cut cleanly at certain points.
- Downloads run in the background with a notification, so you can leave the app. Tap the "Video saved" notification to watch.
- You can **Cancel** a download once it has started, on the app's screen or with the **Cancel** button in the notification. When several videos are lined up, **Cancel all** stops them all. A cancelled download saves nothing, and **Download again** restarts it.
- There's no Close button: press your phone's Home or Back button to leave the app. Downloads carry on.
- The first time the app opens, it shows a notice: only save videos you made yourself or have permission to save. Nothing happens until you tap **I understand**.
- On first launch the app asks whether yt-dlp (the download engine) may update itself once a day, because sites change often. It stays off unless you say yes, and there's a switch for it at the bottom of the home screen. The **?** next to it explains what it does, and **Update now** updates right away when the switch is off. (F-Droid and IzzyOnDroid require this question.)

## Known limits

- Videos only visible to logged-in users can't be downloaded. The app never asks for any account login.
- Some web pages load their videos with scripts that yt-dlp can't see. Those show "No videos found on this page".
- Android 10 or newer only.

## How to run it

1. Install [Android Studio](https://developer.android.com/studio).
2. In Android Studio, choose **File > New > Project from Version Control**, paste this repository's address, and click **Clone**.
3. Wait for the "Gradle sync" bar at the bottom to finish.
4. Plug in your Android phone (with USB debugging on) or start an emulator, then click the green **Run** ▶ button.

## Before every new release

In `app/build.gradle.kts`, raise `versionCode` by 1 (for example 5 to 6) and change `versionName` (for example "1.0" to "1.1"). App stores refuse an update whose `versionCode` isn't higher than the last one.

## Three versions

The same code builds three versions. Pick one in Android Studio under **Build > Select Build Variant**.

- **foss** (the default): no ads, no ad library. For APKPure and F-Droid.
- **uptodown**: no ads, and refuses YouTube and Patreon links, because Uptodown doesn't accept apps
  that download from services with paid content. The rules are in `BlockedSites.kt`. It also has a
  **video library** (the **Your videos** button on the home screen): play, search, rename and delete saved videos, sort them
  into folders, and open the page each one came from. Downloading works the same with or without it.
- **ads**: like foss plus one small Start.io banner. Not published at the moment, kept for later.

`store-listing/uptodown-and-apkpure-steps.md` explains testing, building and uploading, click by click.

## F-Droid

The store texts and pictures F-Droid shows are in `fastlane/metadata/android/en-US/`. `store-listing/f-droid-steps.md` explains how to get the app listed, click by click.

## License

Keepframe is free software under the GNU General Public License, version 3 or later (GPL-3.0-or-later). See `LICENSE`.

## Store listing texts

`store-listing/` has the privacy policy, store description, icon and feature graphic. They were written for Google Play, so check them before reusing them for another store (for example, the data safety answers are Play-only).

## Project layout

| Path | What it is |
| --- | --- |
| `app/src/main/AndroidManifest.xml` | Tells Android the app's name and icon, and that it accepts shared links. |
| `app/src/main/java/.../MainActivity.kt` | The screen you see. |
| `app/src/main/java/.../SharedLink.kt` | Finds the link in shared text and works out which site it's from. |
| `app/src/main/java/.../BlockedSites.kt` | The sites the Uptodown version refuses. Does nothing in the other versions. |
| `app/src/main/java/.../Downloader.kt` | Lists the videos on a page, downloads them with yt-dlp and saves them to the gallery. |
| `app/src/main/java/.../Trim.kt` | Downloading only part of a video: the Start and End boxes and reading the times typed in them. |
| `app/src/main/java/.../Quality.kt` | The quality choices (Best, 1080p … 360p) and remembering the last one picked. |
| `app/src/main/java/.../DownloadService.kt` | Runs downloads in the background, one at a time. |
| `app/src/main/java/.../DownloadTracker.kt` | Shares each download's progress between the background service and the screen. |
| `app/src/main/java/.../DownloadViewModel.kt` | Finds the videos on a link, starts the chosen downloads and follows their progress for the screen. |
| `app/src/ads/java/.../Ads.kt` | The ad banner and Start.io setup (ads version only). Your Start.io App ID goes here. |
| `app/src/foss/java/.../Ads.kt` | The ad-free stand-in: shows nothing (foss and uptodown versions). |
| `app/src/uptodown/java/.../Library.kt` | The library's list of videos, folders and page links (uptodown version only). |
| `app/src/uptodown/java/.../LibraryActivity.kt` | The library screen (uptodown version only). |
| `app/src/uptodown/java/.../PlayerActivity.kt` | Plays a video from the library, full screen (uptodown version only). |
| `app/src/nolibrary/java/.../Library.kt` | The empty stand-in for the library (foss and ads versions). |
| `app/src/main/java/.../Notifications.kt` | The "Downloading", "Video saved" and "Couldn't download" notifications. |
| `app/src/main/res/values/strings.xml` | The app's name. Change it here and it changes everywhere. |
| `app/build.gradle.kts` | App settings: ID, version, supported Android versions, libraries. |
| `gradle/libs.versions.toml` | The list of libraries and their versions. |
