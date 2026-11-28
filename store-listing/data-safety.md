# Play Console answers: Data safety and other App content forms

These are in **Play Console > Policy and programs > App content** (some accounts show it under **Monitor and improve > Policy > App content**). Each item there has a **Start** or **Manage** button.

The answers below match what the app really does today. If you add ads, analytics or crash reporting later, several of them change (see the end).

---

## Data safety

**Data collection and security**
- Does your app collect or share any of the required user data types? → **No**

That's the whole form for an app like this. Why "No" is honest:
- Nothing is sent to you or any server of yours. There are no accounts, ads, analytics or crash reports.
- Links are sent only to the website the user chose, at the user's request. Google's definitions don't count that as "collecting" or "sharing".
- Settings and videos stay on the phone. Data processed only on the device isn't "collected".

Then click **Next** and **Save**. The store will show "No data collected" and "No data shared".

## Privacy policy

- Paste the public web address of your privacy policy (see `play-console-steps.md`, step 4).

## Ads

- Does your app contain ads? → **No, my app does not contain ads**

## App access

- Choose **All functionality in my app is available without any access restrictions**.
- If there's a box for instructions, add:

```
No login is needed. To test: open the app and tap "I understand". Paste this link into the box and tap "Find videos", then "Download":
https://commons.wikimedia.org/wiki/File:Big_Buck_Bunny_4K.webm
(This is a Creative Commons licensed video.) You can also share a link to the app from the browser's Share menu.
```

Try that link on your own phone first and make sure it downloads. If it doesn't, pick another video from commons.wikimedia.org that works.

## Content rating

Start the questionnaire, enter your email, pick category **All other app types** (or "Utility, Productivity, Communication, or Other" if offered), and answer honestly. For this app that's **No** to violence, sexual content, language, controlled substances, gambling, and to "Do users interact or exchange content with each other?". If asked whether the app lets users access content from the internet, answer **Yes**, since it opens web pages the user picks.

## Target audience and content

- Target age groups: tick **18 and over** only.

This keeps the app out of Google's stricter rules for children's apps. When asked "Could your store listing unintentionally appeal to children?", answer **No**.

## News app

- **No**

## Government app, financial features, health

- **No** to each.

## Foreground service permissions

Because the app keeps downloading in the background, Play asks about it.
- Tick **Data sync** and choose the task that best matches, such as **Network transfer: upload or download**, or **Other** with this description:

```
The user picks one or more videos and taps Download. The app downloads them over the internet and saves them to the gallery. A notification shows progress and has Cancel buttons. The service stops as soon as the downloads finish or are cancelled. Downloads only start when the user taps Download.
```

- Video link: Play asks for a short video showing this. Record your phone's screen (swipe down from the top, tap **Screen record**): open the app, find the test video, tap Download, leave the app, show the notification, and show it saving. Upload the recording to YouTube as **Unlisted** or to Google Drive shared as "Anyone with the link", and paste that link.

## Advertising ID

- Does your app use advertising ID? → **No**

---

## If you add ads later

AdMob collects device and usage data. You'll then need to change: Ads → Yes; Data safety → Yes, and declare what the AdMob SDK collects (Google publishes a list for this); Advertising ID → Yes; and update the privacy policy. Let me know when you get there.
