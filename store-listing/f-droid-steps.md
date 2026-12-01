# Getting Keepframe onto F-Droid

Do these in order. Each step says exactly where to click.

## 1. Test this version on your phone

1. In Android Studio, switch to this pull request's branch (branch menu at the top of the window) and press the green **Run** ▶ button with your OnePlus selected.
2. After the "Before you start" notice, the app now asks **"Keep the download engine up to date?"**. Tap either answer.
3. On the home screen, check the new **Update the download engine daily** switch at the bottom. It should show the answer you gave.
4. Try a download to make sure everything still works. If it all looks right, merge the pull request on GitHub.

## 2. Take screenshots

1. On your phone, open Keepframe and press **Power + Volume down** together to take a screenshot. Take 3 or 4:
   the home screen, a "Found … videos" list, a download in progress, and "Saved to your gallery".
2. Only show videos you own or that are free to use (for example a page on Wikimedia Commons), and no other app's name or logo.
3. Send the screenshots to Claude in the project chat. Claude puts them in the right folder
   (`fastlane/metadata/android/en-US/images/phoneScreenshots/`), named 1.png, 2.png and so on.

## 3. Make the code public

F-Droid builds the app from your code, so everyone has to be able to see it.

1. Open https://github.com/lex90s/video-downloader-app-v2 and click **Settings** (the gear tab at the top).
2. Scroll all the way down to **Danger Zone**.
3. Click **Change visibility**, choose **Make public**, and confirm the questions GitHub asks.

## 4. Mark the version with a tag

F-Droid builds the exact code that a "tag" points to, and watches for new tags to find updates.

1. On the repository page, click **Releases** on the right (or go to `…/releases`), then **Draft a new release**.
2. Click **Choose a tag**, type `v1.1`, and click **Create new tag: v1.1 on publish**.
3. Next to it, make sure the **Target** is `claude/project-thread-8f8t1y`.
4. Title: `Keepframe 1.1`. Description: paste the text from `fastlane/metadata/android/en-US/changelogs/6.txt`.
5. Click **Publish release**.

For every later version: raise `versionCode` and `versionName` in `app/build.gradle.kts`, add a new
`changelogs/<versionCode>.txt`, merge, then make a new release with a new tag (`v1.2`, …).

## 5. Ask F-Droid to add the app

1. Make a free account at https://gitlab.com (F-Droid works there, not on GitHub).
2. Go to https://gitlab.com/fdroid/rfp/-/issues and click **New issue**.
3. Title: `Keepframe`. If there's a **Description template** menu, pick the app request template and fill it in. Otherwise paste:

   ```
   Name: Keepframe
   Source code: https://github.com/lex90s/video-downloader-app-v2
   License: GPL-3.0-or-later
   Category: Multimedia
   Summary: Save videos you own or have permission to keep, and watch them offline.
   Description: see fastlane/metadata/android/en-US/ in the repository.

   Notes for reviewers:
   - Built on youtubedl-android (yt-dlp + ffmpeg), like Seal.
   - Default branch is claude/project-thread-8f8t1y, releases are tagged vX.Y.
   - The app can download the newest yt-dlp once a day, but only after the user says yes
     on first launch (off by default, switch on the home screen).
   - The code was written with the help of an AI coding assistant (Claude).
   ```

4. Click **Create issue**. A volunteer will reply there, sometimes after weeks. Check back now and then, and send Claude anything they ask.

## 6. Tell F-Droid to build the ad-free version

The app now has two versions (see `ads-version-steps.md`). F-Droid must build **foss**, the one
without ads. Add this comment to your F-Droid request issue on GitLab (or include it in a new one):

```
Update: the app now has two Gradle product flavors. Please build the "foss" flavor
(gradle: [foss]). It has no ad SDK and no non-free dependencies. The "ads" flavor
(Start.io, declared only as adsImplementation) is for other stores and should not be built.
```

F-Droid signs the app with its own key. Someone who installed your own app file has to uninstall it before installing the F-Droid one.
