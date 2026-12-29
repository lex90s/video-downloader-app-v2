# The version with ads (Uptodown, APKPure, Aptoide)

> **Not in use since version 1.2.** The stores now get versions without ads: follow
> `uptodown-and-apkpure-steps.md` instead. This guide is kept for when the banner comes back.

Keepframe now comes in two versions, built from the same code:

| Version | Ads | Where it goes | Its own files |
| --- | --- | --- | --- |
| **foss** | None | F-Droid | `app/src/foss/` |
| **ads** | One small banner at the bottom (Start.io) | Uptodown, APKPure, Aptoide | `app/src/ads/` |

Everything else (`app/src/main/`) is shared, so every fix and feature lands in both.
Android Studio builds **foss** unless you pick otherwise.

The ad is a single strip at the bottom of the screen. There are no pop-up or full-screen
ads, and no ad on the first-launch questions.

## 1. Test it on your phone

1. In Android Studio, switch to this pull request's branch (branch menu at the top of the window),
   then click **File > Sync Project with Gradle Files** and wait for the bar at the bottom to finish.
2. Click **Build > Select Build Variant…**. A small "Build Variants" panel opens (usually bottom left).
3. In the row for **:app**, click the value in the **Active Build Variant** column and choose
   **fossDebug**. Press the green **Run** ▶ button with your OnePlus selected.
   The app should look exactly as before, with no ad strip.
4. Back in the Build Variants panel, choose **adsDebug** and press **Run** ▶ again.
   On the home screen you should now see a grey box saying **Ad space** at the bottom.
   That's where the ad goes; it's grey until you add your Start.io App ID (step 2).
5. Try a download in the ads version to check everything still works. If it does, merge the pull request.
6. Set the variant back to **fossDebug** for everyday work.

## 2. Get your Start.io App ID

1. Go to https://portal.start.io and sign up as a **Publisher** (free).
2. Fill in your payment details later; you can skip them for now.
3. Click **Apps** (or **Add app**), choose **Android**, name it `Keepframe`, and as the package name
   type `com.lex90s.keepframe`. If it asks for a store link, pick "not published yet" or come back
   and add your Uptodown link once the app is up.
4. Copy the **App ID** it shows (a number, usually 9 digits).
5. In Android Studio, open `app/src/ads/java/com/lex90s/videodownloader/Ads.kt`. Near the top,
   change `const val START_IO_APP_ID = ""` to your number, for example
   `const val START_IO_APP_ID = "201234567"`.
6. Run **adsDebug** again. The grey box is replaced by a **test ad** (it may take a few seconds,
   and the first launch in Europe asks for ad consent). Apps run from Android Studio always get
   test ads, so you can't click your own real ads by accident. **Never click your own real ads**;
   ad networks close accounts for that.
7. Commit and push the change (the App ID isn't secret, it's inside every copy of the app anyway).

## 3. Build the file to upload (signed APK)

These stores take an `.apk` file signed with your own key. Use the **same key for every update**,
or phones refuse to install the update.

1. Click **Build > Generate Signed App Bundle or APK…**.
2. Choose **APK** and click **Next**.
3. **Key store path**:
   - If you already made `keepframe-upload.jks` earlier, click **Choose existing…** and pick it.
   - Otherwise click **Create new…**, save it **outside** the project folder (for example in Documents)
     as `keepframe-upload.jks`, pick a password, set **Alias** to `upload`, give it a key password,
     fill in **First and Last Name** (anything is fine), and click **OK**.
4. Type both passwords, tick **Remember passwords** if you like, and click **Next**.
5. Under **Build Variants**, select **adsRelease** only, and click **Create**.
6. When it's done, a pop-up says "APK(s) generated successfully". Click **locate**. The file is
   `app/ads/release/app-ads-release.apk`. Rename it to something like `keepframe-1.1-ads.apk`.

**Back up `keepframe-upload.jks` and both passwords** (USB stick plus a password manager).
Without them you can never update the app in these stores. Never upload the .jks to GitHub
(the project already ignores it).

Tip: before uploading, copy the APK to your phone and install it, to check it opens and shows an ad.
You'll need to uninstall the Android Studio version first, because it's signed with a different key.

## 4. Upload to the stores

All three are free. Each asks for the APK, a description, the icon and screenshots; reuse the
ones in `fastlane/metadata/android/en-US/` (texts, `images/icon.png`, `images/phoneScreenshots/`).
For the privacy policy, use **`store-listing/privacy-policy-ads.md`** (not the F-Droid one, which
says there are no ads), with your contact email filled in, posted somewhere public (for example
as a page on GitHub).

- **Uptodown**: https://developers.uptodown.com, sign up, then **Add app** and upload the APK.
- **APKPure**: https://developer.apkpure.com, sign up, then **Submit app**.
- **Aptoide**: https://connect.aptoide.com, sign up, then **Add app** and upload the APK.

Each store reviews the app, which can take from a day to a couple of weeks.

## Every later update

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts` (both versions share them).
2. Merge, then make the F-Droid release tag as usual (`f-droid-steps.md`, step 4).
3. Build a new **adsRelease** APK with the same key (step 3 above) and upload it to each store.

## Switching ad network later

All ad code is in `app/src/ads/.../Ads.kt`, and the ad library is the one line starting with
`"adsImplementation"` in `app/build.gradle.kts`. To switch networks, only those two places change.
