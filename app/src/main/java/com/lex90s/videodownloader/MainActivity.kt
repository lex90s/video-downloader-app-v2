package com.lex90s.videodownloader

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * The app's main screen.
 *
 * It opens in two ways:
 *  1. You tap the app icon: we show short instructions and the Instagram login.
 *  2. You choose "Video Downloader" in another app's Share menu: Android hands
 *     us the shared text, we find the link in it, and download the video.
 */
class MainActivity : ComponentActivity() {

    /** Whether you're logged in to Instagram. Checked each time the screen comes back. */
    private var instagramLoggedIn by mutableStateOf(false)

    /** Asks Android to let the app show notifications (Android 13 and newer). */
    private val askForNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* either answer is fine */ }

    override fun onResume() {
        super.onResume()
        instagramLoggedIn = InstagramLogin.isLoggedIn(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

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
                            val download: DownloadViewModel = viewModel()
                            // Start downloading as soon as the screen opens.
                            LaunchedEffect(sharedUrl) {
                                if (sharedUrl != null) download.start(sharedUrl)
                            }
                            SharedLinkScreen(
                                url = sharedUrl,
                                state = download.state,
                                onRetry = { if (sharedUrl != null) download.retry(sharedUrl) },
                                onOpenVideo = { video -> openVideo(video) },
                                onClose = { finish() },
                            )
                        } else {
                            HowToUseScreen(
                                instagramLoggedIn = instagramLoggedIn,
                                onLogIn = {
                                    startActivity(
                                        Intent(this@MainActivity, InstagramLoginActivity::class.java)
                                    )
                                },
                                onLogOut = {
                                    InstagramLogin.logOut(this@MainActivity)
                                    instagramLoggedIn = false
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    /** Opens a saved video in the phone's video player. */
    private fun openVideo(video: SavedVideo) {
        val viewIntent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(video.uri, "video/mp4")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(viewIntent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No app found to play videos.", Toast.LENGTH_SHORT).show()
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
fun HowToUseScreen(
    instagramLoggedIn: Boolean,
    onLogIn: () -> Unit,
    onLogOut: () -> Unit,
) {
    Text("Video Downloader", style = MaterialTheme.typography.headlineMedium)
    Text(
        "To save a video, open it in X, Instagram or TikTok, tap Share, " +
            "then choose Video Downloader."
    )

    HorizontalDivider()

    Text("Instagram", style = MaterialTheme.typography.titleMedium)
    if (instagramLoggedIn) {
        Text("You're logged in. Videos that need a login will download using your account.")
        OutlinedButton(onClick = onLogOut) { Text("Log out of Instagram") }
    } else {
        Text(
            "Some Instagram videos only download if you're logged in. " +
                "Your password isn't stored by this app."
        )
        Text(
            "Instagram may restrict accounts it thinks are using outside tools, " +
                "so consider using a spare account.",
            style = MaterialTheme.typography.bodySmall
        )
        Button(onClick = onLogIn) { Text("Log in to Instagram") }
    }
}

/** Shown when a link was shared to the app: the link, then the download's progress. */
@Composable
fun SharedLinkScreen(
    url: String?,
    state: DownloadState?,
    onRetry: () -> Unit,
    onOpenVideo: (SavedVideo) -> Unit,
    onClose: () -> Unit,
) {
    if (url == null) {
        Text("No link found", style = MaterialTheme.typography.headlineSmall)
        Text("The shared item didn't contain a web link. Try sharing the video's link instead.")
        Button(onClick = onClose) { Text("Close") }
        return
    }

    val site = SharedLink.siteName(url)
    Text(
        if (site != null) "Got ${SharedLink.withArticle(site)} link" else "Got a link",
        style = MaterialTheme.typography.headlineSmall
    )
    Text(url, style = MaterialTheme.typography.bodySmall)

    when (state) {
        null -> {}

        is DownloadState.Working -> {
            Text(state.status, fontWeight = FontWeight.Medium)
            if (state.percent != null) {
                LinearProgressIndicator(
                    progress = { state.percent / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
                Text("${state.percent.toInt()}%")
            } else {
                // A moving bar for when we don't know how long it will take yet.
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(
                "You can close this screen. The download carries on in the " +
                    "background, and a notification tells you when it's saved.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(onClick = onClose) { Text("Close") }
        }

        is DownloadState.Finished -> {
            val count = state.videos.size
            Text(
                if (count == 1) "Saved to your gallery ✓" else "Saved $count videos to your gallery ✓",
                fontWeight = FontWeight.Medium
            )
            Text(
                "You'll find it in Movies > Video Downloader.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { onOpenVideo(state.videos.first()) }) { Text("Watch it") }
                OutlinedButton(onClick = onClose) { Text("Close") }
            }
        }

        is DownloadState.Failed -> {
            Text("Couldn't download this video", fontWeight = FontWeight.Medium)
            Text(state.message, color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onRetry) { Text("Try again") }
                OutlinedButton(onClick = onClose) { Text("Close") }
            }
            // The exact error from yt-dlp, hidden until you tap. Useful for
            // working out what went wrong.
            if (state.details.isNotBlank()) {
                var showDetails by remember { mutableStateOf(false) }
                TextButton(onClick = { showDetails = !showDetails }) {
                    Text(if (showDetails) "Hide details" else "Show details")
                }
                if (showDetails) {
                    SelectionContainer {
                        Text(state.details, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun SharedLinkPreview() {
    MaterialTheme {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SharedLinkScreen(
                url = "https://vm.tiktok.com/abc123/",
                state = DownloadState.Working("Downloading…", 42f),
                onRetry = {},
                onOpenVideo = {},
                onClose = {},
            )
        }
    }
}
