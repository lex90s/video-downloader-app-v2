package com.lex90s.videodownloader

import android.app.Activity
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.startapp.sdk.ads.banner.Banner
import com.startapp.sdk.adsbase.StartAppAd
import com.startapp.sdk.adsbase.StartAppSDK

// The "ads" version of the app. Not published at the moment: since version 1.2
// the stores get versions without ads, and this one is kept for later. It shows a single small banner at the bottom of the screen, using the
// Start.io ad network. No pop-up ads, no full-screen ads, no ads when the app
// opens or closes. The other versions use src/foss/.../Ads.kt instead,
// which shows nothing.

/**
 * Your app's ID from Start.io. To get it: sign up at https://portal.start.io,
 * click "Apps" > "Add app", and copy the App ID it shows (a number, usually
 * 9 digits). Paste it between the quotes, for example "201234567".
 *
 * While this is empty, the app shows a grey "Ad space" box instead of an ad,
 * so you can see where the ad will go.
 */
const val START_IO_APP_ID = "211849427"

object Ads {
    private var started = false

    fun start(activity: Activity) {
        if (started || START_IO_APP_ID.isBlank()) return
        started = true
        // Versions you run from Android Studio show Start.io's test ads, so you
        // never click your own real ads by accident (that can get the account
        // closed). The signed release file you upload shows real ads.
        val fromAndroidStudio =
            (activity.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        StartAppSDK.setTestAdsEnabled(fromAndroidStudio)
        // Keep it calm: no full-screen ad when the app opens, and none when
        // someone comes back to the app.
        StartAppAd.disableSplash()
        StartAppSDK.initParams(activity.applicationContext, START_IO_APP_ID)
            .setReturnAdsEnabled(false)
            .init()
    }
}

/** One small ad strip at the bottom of the screen. */
@Composable
fun AdBanner() {
    val modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(vertical = 4.dp)
    if (START_IO_APP_ID.isBlank()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .height(50.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline),
                contentAlignment = Alignment.Center,
            ) {
                Text("Ad space", style = MaterialTheme.typography.bodySmall)
            }
        }
    } else {
        Box(modifier, contentAlignment = Alignment.Center) {
            // Start.io's banner loads an ad by itself as soon as it's on screen.
            AndroidView(factory = { context -> Banner(context) })
        }
    }
}
