package com.lex90s.videodownloader

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/**
 * The app's only screen (for now).
 *
 * It opens in two ways:
 *  1. You tap the app icon: we show short instructions.
 *  2. You choose "Video Downloader" in another app's Share menu: Android hands
 *     us the shared text, and we show the link we found in it.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val sharedUrl = readSharedUrl(intent)

        setContent {
            // Follow the phone's light/dark setting, so the clock and battery
            // icons at the top always contrast with the background.
            val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (intent?.action == Intent.ACTION_SEND) {
                            SharedLinkScreen(url = sharedUrl, onClose = { finish() })
                        } else {
                            HowToUseScreen()
                        }
                    }
                }
            }
        }
    }

    /** Pulls the shared text out of what Android handed us, then finds the link in it. */
    private fun readSharedUrl(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        return SharedLink.findUrl(intent.getStringExtra(Intent.EXTRA_TEXT))
    }
}

/** Shown when the app is opened from its icon. */
@Composable
fun HowToUseScreen() {
    Text("Video Downloader", style = MaterialTheme.typography.headlineMedium)
    Text(
        "To save a video, open it in X, Instagram or TikTok, tap Share, " +
            "then choose Video Downloader."
    )
}

/** Shown when a link was shared to the app. */
@Composable
fun SharedLinkScreen(url: String?, onClose: () -> Unit) {
    if (url == null) {
        Text("No link found", style = MaterialTheme.typography.headlineSmall)
        Text("The shared item didn't contain a web link. Try sharing the video's link instead.")
    } else {
        val site = SharedLink.siteName(url)
        Text(
            if (site != null) "Got ${SharedLink.withArticle(site)} link" else "Got a link",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(url, fontWeight = FontWeight.Medium)
        Text("Downloading isn't built yet. This screen confirms the Share button works.")
    }
    Button(onClick = onClose) { Text("Close") }
}

@Preview(showBackground = true)
@Composable
fun SharedLinkPreview() {
    MaterialTheme {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SharedLinkScreen(url = "https://vm.tiktok.com/abc123/", onClose = {})
        }
    }
}
