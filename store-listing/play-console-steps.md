# Getting Keepframe onto Google Play: your steps

These are the steps only you can do. Do them in this order. Plan on about 3 weeks in total, mostly waiting for the 14-day test.

---

## 1. Check the new version on your phone

1. In Android Studio, pull the latest code: **Git > Pull**, then click **OK**.
2. Wait for the "Gradle sync" bar at the bottom to finish.
3. Plug in your phone and click the green **Run** ▶ button.
4. Check:
   - The app is now called **Keepframe**, with a coral icon. (It installs as a new app next to "Video Downloader v2". You can uninstall the old v2 afterwards.)
   - On first open you see **Before you start** with an **I understand** button.
   - Paste `https://commons.wikimedia.org/wiki/File:Big_Buck_Bunny_4K.webm`, tap **Find videos**, then **Download**, and it saves to **Movies > Keepframe**.
   - Sharing a link from another app still works.

## 2. Create your Google Play developer account

1. Go to <https://play.google.com/console/signup> and sign in with the Google account you want to own the app. (Consider a separate Gmail just for this.)
2. Choose **Yourself** (a personal account).
3. Pay the one-time **US$25** fee.
4. Follow the identity check: Google asks for your legal name, address, phone and a photo ID. Approval can take a few days.
5. Your **developer name** is shown publicly on the store. Use something you're happy for people to see.

## 3. Make the signed app file (the "bundle")

Google Play needs an `.aab` file signed with your private key.

1. In Android Studio: **Build > Generate Signed App Bundle or APK…**
2. Choose **Android App Bundle**, click **Next**.
3. Under **Key store path**, click **Create new…**
   - **Key store path:** click the folder icon and save it **outside** the project folder, for example in your Documents, named `keepframe-upload.jks`.
   - Make up a **Password** and type it twice.
   - **Alias:** `upload`. Give it a password too (can be the same).
   - **First and Last Name:** your name. The rest can stay empty.
   - Click **OK**.
4. Back in the wizard, tick **Remember passwords** if you like, click **Next**.
5. Choose **release**, click **Create**.
6. When it's done, click **locate** in the pop-up. The file is `app/release/app-release.aab`.

**Very important:** back up `keepframe-upload.jks` and both passwords somewhere safe (a USB stick plus a password manager). You need them for every future update. Never upload the .jks file to GitHub (the project already ignores it).

## 4. Put the privacy policy online

Play needs a public web address for it. The easiest free way is Google Sites:

1. Go to <https://sites.google.com> and click **+** (Blank site).
2. Name the site "Keepframe Privacy Policy".
3. Open `store-listing/privacy-policy.md`, replace `[YOUR CONTACT EMAIL]` with your email, and copy the text into the page.
4. Click **Publish** (top right), choose an address like `keepframe-privacy`, click **Publish**.
5. Copy the address it shows. That's your privacy policy URL.

## 5. Create the app in Play Console

1. In Play Console, click **Create app**.
2. **App name:** `Keepframe: Video Saver`. **Default language:** English. **App or game:** App. **Free or paid:** Free. (Free can't be changed to paid later.)
3. Tick the declarations and click **Create app**.

## 6. Fill in App content and the store listing

1. **Policy and programs > App content**: work through every item using `store-listing/data-safety.md`.
2. **Store presence > Main store listing**: copy the texts from `store-listing/store-listing.md`, upload `keepframe-icon-512.png`, `keepframe-feature-1024x500.png` and your screenshots, then **Save**.

## 7. Closed test with 12 testers for 14 days

New personal accounts must run a closed test before they can publish to everyone: **at least 12 testers must stay opted in for 14 days in a row.**

1. **Test and release > Testing > Closed testing**, click **Create track** (or use the ready-made "Alpha" track) and **Manage track**.
2. **Testers** tab: create an email list with at least 12 Gmail addresses of friends or family (aim for 15 to 20 in case some drop out). Save.
3. **Countries/regions** tab: add the countries you want.
4. **Releases** tab: **Create new release**, upload `app-release.aab`. Leave **Play App Signing** on (Google keeps the final signing key safe). Release notes: "First test version." Click **Next**, then **Save and publish** / **Send for review**.
5. Once approved (often 1 to 3 days, sometimes longer for download apps), copy the **opt-in link** from the Testers tab and send it to your testers. Each must open it, tap **Become a tester**, then install from Play.
6. Ask them to open the app a few times during the 14 days. Google looks at whether testers actually use it.

## 8. Apply for production

1. After 14 days, go to **Dashboard** and click **Apply for production**.
2. Answer the questions about your test honestly (how you found testers, what feedback you got, what you changed).
3. Once approved: **Test and release > Production > Create new release**, upload the latest `.aab`, and **Send for review**.

## 9. Every update after that

See "Before every Google Play update" in the README: replace the yt-dlp file, raise `versionCode`, then repeat step 3 and upload in Play Console.

---

## If Google rejects or suspends the app

Download apps are a sensitive category, and even well-prepared ones are sometimes rejected or removed after publishing, usually under the "Intellectual property" or "Unauthorized use of copyrighted content" policies. If that happens:
- Don't resubmit straight away. Send me the exact email text and I'll help you work out the cause and an appeal.
- Repeated rejections can count against your developer account, so it's better to fix the cause first.
