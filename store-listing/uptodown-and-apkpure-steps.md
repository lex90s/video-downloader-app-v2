# Uptodown and APKPure, from version 1.2

Keepframe is one app with three versions, built from the same code:

| Version | Ads | YouTube and Patreon | Where it goes |
| --- | --- | --- | --- |
| **foss** | None | Downloads them | APKPure, F-Droid |
| **uptodown** (has the video library) | None | Refuses them | Uptodown only |
| **ads** | Start.io banner | Downloads them | Nowhere for now, kept for later |

Every fix lands in all three. Never upload the **foss** file to Uptodown.

## 1. Test it on your phone

1. In Android Studio, switch to this pull request's branch (branch menu at the top of the window),
   click **File > Sync Project with Gradle Files** and wait for the bar at the bottom to finish.
2. Click **Build > Select Build Variant…**. In the row for **:app**, choose **uptodownDebug**.
3. Pick your OnePlus and press the green **Run** ▶ button. If Android Studio says the app is already
   installed with a different signature, uninstall Keepframe from the phone first.
4. Check that there's no ad at the bottom, then try these links with **Find videos**:
   - a YouTube link and a Patreon link: both should say **This website isn't supported**
   - a shortened link that leads to a YouTube video (make one at https://tinyurl.com): same message
   - a link from another site that normally works: should download as usual
   - a long video: tap **Trim**, type `100` and `130`, and tap **Download**. It should save only the part
     from 1:00 to 1:30
5. Still in **uptodownDebug**, try the video library:
   - share a link and download it: the steps should be exactly the same as before
   - open Keepframe from its icon and tap **Your videos**: the video should be there
   - tap it to play it, and try **Search** and **New folder**
   - tap **⋮** next to it: **Open original page**, **Rename**, **Move to folder** and **Delete**
     should all work, and **Search** should find a renamed video by its new name
   - tap **Select**, tick a few videos and move them to a folder together
   - find and download a video from https://sproutvideo.com: this only works with an up-to-date engine,
     so it also shows that the daily engine update works
6. Choose **fossDebug** and press **Run** ▶ again. There should be no ad and no **Your videos** button,
   and the YouTube link should be looked up as before.
7. If it all works, merge the pull request. Then check out the default branch and click
   **Git > Update Project**.

## 2. Build the file to upload

1. Click **Build > Generate Signed App Bundle or APK…**, choose **APK**, click **Next**.
2. Click **Choose existing…** and pick your key file, `keepframe-upload` (it may have no `.jks` at the end). It must be the **same key** as last
   time, or phones refuse the APKPure update. Type both passwords and click **Next**.
3. Under **Build Variants**, select **fossRelease** for APKPure, or **uptodownRelease** for Uptodown.
   Click **Create**.
4. When it's done, you'll find the file here. Rename it so you can't mix them up:
   - `app/foss/release/app-foss-release.apk` → `keepframe-1.3-apkpure.apk`
   - `app/uptodown/release/app-uptodown-release.apk` → `keepframe-uptodown.apk`

## 3. Update APKPure

1. Sign in at https://developer.apkpure.com, open Keepframe and add a new version (button names may
   differ a little).
2. Upload `keepframe-1.3-apkpure.apk`. People who have an older version get it as a normal update.
   It's fine if you never uploaded 1.2.
3. For "what's new", paste the text from `fastlane/metadata/android/en-US/changelogs/8.txt`.
4. If the listing has a "contains ads" setting, change it to **No**.
5. Once the version without ads (1.2 or newer) is live, change the privacy policy link to
   https://github.com/lex90s/video-downloader-app-v2/blob/claude/project-thread-8f8t1y/store-listing/privacy-policy.md

## 4. Resubmit to Uptodown, with the video library

**Only do this once the video library is merged.** Uptodown rejected 1.1 for not meeting its minimum
quality standards, which means it wants the app to offer more than similar apps do. Its rules say that a
new review of the same app won't change the decision, and neither will a new description or new
screenshots. Blocking YouTube and Patreon removes another possible reason for rejection, but isn't
enough by itself. APKPure (step 3) doesn't need to wait.

Once the library is merged, build a fresh **uptodownRelease** file (step 2), then:

1. Sign in at https://developers.uptodown.com and open Keepframe. A rejected app can be edited again.
2. Add a new version and upload `keepframe-uptodown.apk`. The app goes back to **Draft**.
3. Replace the description with the text in `store-listing/uptodown-description.md`, and add a
   screenshot of the **Your videos** screen with a few videos and folders in it.
4. Change **ads** to **No**, and use the same privacy policy link as in step 3.5 above.
5. Click **Submit for review**.

Uptodown bans developers who try to get around its rules, so keep the description true: if a later
version changes what's blocked, change the text too.

## Bringing the ad banner back later

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. For APKPure, build **adsRelease** instead of **fossRelease**. Your Start.io App ID is still in it.
3. Switch the privacy policy link back to `privacy-policy-ads.md`, and "contains ads" back to **Yes**.
4. For an Uptodown version with the banner, ask Claude to add it: the **ads** version doesn't
   block YouTube and Patreon, so it can't go there.
