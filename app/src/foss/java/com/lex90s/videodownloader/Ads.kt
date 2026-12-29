package com.lex90s.videodownloader

import android.app.Activity
import androidx.compose.runtime.Composable

// The versions without ads: "foss" (APKPure and F-Droid) and "uptodown" both
// use this file. They have no ads and no ad library at all. The "ads" version has its own Ads.kt in src/ads/ with the
// real ad code. Both files must offer the same things (Ads.start and AdBanner),
// so the rest of the app works the same with either one.

/** Would start the ad network. The ad-free version has nothing to start. */
object Ads {
    fun start(activity: Activity) {}
}

/** Would show the ad strip at the bottom of the screen. Shows nothing here. */
@Composable
fun AdBanner() {}
