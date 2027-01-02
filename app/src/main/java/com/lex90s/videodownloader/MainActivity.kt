package com.lex90s.videodownloader

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage

/**
 * The app's main screen.
 *
 * It opens in two ways:
 *  1. You tap the app icon: you can paste a link to any web page and press
 *     "Find videos".
 *  2. You choose the app in another app's Share menu: Android hands us the
 *     shared text and we find the link in it.
 *
 * Either way, the app then looks at the page (the "Find videos" step):
 *  - one video: you get a Download button,
 *  - several: you get a list with tick boxes and download only the ticked ones,
 *  - none: you're told so.
 * Nothing is downloaded until you press Download. While it downloads, you
 * can cancel it.
 *
 * The very first time, it shows a notice about only saving videos you have
 * the right to save (see [RightsNotice]) before anything else.
 *
 * There's no Close button: the phone's Home or Back button leaves the app.
 */
class MainActivity : ComponentActivity() {

    /** Asks Android to let the app show notifications (Android 13 and newer). */
    private val askForNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* either answer is fine */ }

    /** Keeps the link, what was found on it, and the downloads, even if the phone is turned. */
    private val links: DownloadViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefs = getSharedPreferences("downloader", Context.MODE_PRIVATE)
        // Ask about notifications once the notice has been accepted, so the
        // two questions don't pop up on top of each other.
        if (prefs.getBoolean(NOTICE_ACCEPTED, false)) askForNotificationsIfNeeded()

        // Get the download engine ready, once the first-launch questions are answered.
        if (savedInstanceState == null && prefs.contains(Downloader.AUTO_UPDATE)) links.warmUp()

        val fromShare = intent?.action == Intent.ACTION_SEND
        val sharedUrl = readSharedUrl(intent)
        // Nothing is looked up until the first-launch notice has been accepted.
        if (sharedUrl != null && prefs.getBoolean(NOTICE_ACCEPTED, false)) links.open(sharedUrl)

        setContent {
            // Follow the phone's light/dark setting, so the clock and battery
            // icons at the top always contrast with the background.
            val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) {
                var noticeAccepted by remember {
                    mutableStateOf(prefs.getBoolean(NOTICE_ACCEPTED, false))
                }
                // Asked once, right after the notice: may the app update
                // its download engine by itself? (See [UpdateQuestion].)
                var updateAnswered by remember {
                    mutableStateOf(prefs.contains(Downloader.AUTO_UPDATE))
                }
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    // One small ad strip at the bottom, only in the "ads" version
                    // and never on the first-launch questions (the ad network
                    // only starts once they're answered). In the ad-free
                    // versions both Ads.start and AdBanner do nothing. See Ads.kt.
                    bottomBar = {
                        if (noticeAccepted && updateAnswered) {
                            LaunchedEffect(Unit) { Ads.start(this@MainActivity) }
                            AdBanner()
                        }
                    },
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding)
                            // Keep the boxes you type in above the keyboard.
                            .imePadding()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (!noticeAccepted) {
                            RightsNotice(onAccept = {
                                prefs.edit().putBoolean(NOTICE_ACCEPTED, true).apply()
                                noticeAccepted = true
                                askForNotificationsIfNeeded()
                                if (sharedUrl != null) links.open(sharedUrl)
                            })
                        } else if (!updateAnswered) {
                            UpdateQuestion(onAnswer = { yes ->
                                prefs.edit().putBoolean(Downloader.AUTO_UPDATE, yes).apply()
                                updateAnswered = true
                                links.warmUp()
                            })
                        } else {
                            // Opened from the app icon: the phone's Back button
                            // returns from a link to the home screen.
                            BackHandler(enabled = !fromShare && links.url != null) { links.close() }

                            when {
                                fromShare && sharedUrl == null -> NoLinkScreen()
                                links.url == null -> HomeScreen(
                                    onFind = { links.open(it) },
                                    autoUpdate = prefs.getBoolean(Downloader.AUTO_UPDATE, false),
                                    onAutoUpdateChange = { on ->
                                        prefs.edit().putBoolean(Downloader.AUTO_UPDATE, on).apply()
                                    },
                                    updating = links.updating,
                                    updateMessage = links.updateMessage,
                                    onUpdateNow = { links.updateNow() },
                                )
                                else -> LinkScreen(
                                    links = links,
                                    onOpenVideo = { video -> openVideo(video) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /** Asks Android to let the app show notifications, if it can't yet (Android 13 and newer). */
    private fun askForNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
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

    private companion object {
        /** Remembers that the first-launch notice was accepted. */
        const val NOTICE_ACCEPTED = "accepted_rights_notice"
    }
}

/**
 * Shown once, the first time the app opens, before anything else: the app is
 * for saving videos you made yourself or have permission to save. Google Play
 * looks for this in download apps, and it's honest about what's allowed.
 */
@Composable
fun RightsNotice(onAccept: () -> Unit) {
    Text("Before you start", style = MaterialTheme.typography.headlineSmall)
    Text(
        "${stringResource(R.string.app_name)} saves videos from web pages to your phone, " +
            "so you can watch them offline."
    )
    Text(
        "Only save videos you made yourself, or that the owner lets you save, for " +
            "example videos shared under a Creative Commons or public domain licence.",
        fontWeight = FontWeight.Medium,
    )
    Text(
        "Saving someone else's video without permission can break copyright law and " +
            "the website's rules. You're responsible for what you download.",
    )
    Text(
        "Videos that need an account login can't be saved. The app never asks for " +
            "your passwords and doesn't collect any data about you.",
        style = MaterialTheme.typography.bodySmall,
    )
    Button(onClick = onAccept) { Text("I understand") }
}

/**
 * Asked once, after the first-launch notice: may the app fetch the newest
 * version of yt-dlp (the download engine) by itself, once a day?
 *
 * F-Droid and IzzyOnDroid only allow this if the person says yes first, if
 * saying no is just as easy, and if it's clear the new version doesn't go
 * through the app store's checks. Both answers are the same kind of button
 * for that reason. It can be changed later on the home screen.
 */
@Composable
fun UpdateQuestion(onAnswer: (Boolean) -> Unit) {
    Text("Keep the download engine up to date?", style = MaterialTheme.typography.headlineSmall)
    Text(
        "${stringResource(R.string.app_name)} uses yt-dlp, a free download engine, to find " +
            "videos on web pages. Websites change often, and an old version stops working on them."
    )
    Text(
        "If you say yes, the app downloads the newest yt-dlp straight from its makers once " +
            "a day. These updates don't come through your app store, so the store hasn't " +
            "checked them.",
        fontWeight = FontWeight.Medium,
    )
    Text(
        "If you say no, the app keeps the version it came with. You can change this any " +
            "time at the bottom of the home screen.",
        style = MaterialTheme.typography.bodySmall,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = { onAnswer(true) }) { Text("Yes, update daily") }
        Button(onClick = { onAnswer(false) }) { Text("No, thanks") }
    }
}

/** Shown when the app is opened from its icon: how to use it, and a box to paste a link. */
@Composable
fun HomeScreen(
    onFind: (String) -> Unit,
    autoUpdate: Boolean,
    onAutoUpdateChange: (Boolean) -> Unit,
    updating: Boolean,
    updateMessage: String?,
    onUpdateNow: () -> Unit,
) {
    var typed by rememberSaveable { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current

    fun find() {
        val link = SharedLink.fromTyped(typed)
        if (link == null) {
            problem = "That doesn't look like a web link. It should start with https://"
        } else {
            onFind(link)
        }
    }

    val appName = stringResource(R.string.app_name)
    Text(appName, style = MaterialTheme.typography.headlineMedium)
    Text("To save a video, tap the Share button and choose $appName.")
    Text("Or paste a link to any web page", style = MaterialTheme.typography.titleMedium)
    val shownProblem = problem
    OutlinedTextField(
        value = typed,
        onValueChange = { typed = it; problem = null },
        label = { Text("Web page link") },
        placeholder = { Text("https://…") },
        singleLine = true,
        isError = shownProblem != null,
        supportingText = if (shownProblem != null) {
            { Text(shownProblem) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { find() }),
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = {
            clipboard.getText()?.text?.let { typed = it.trim(); problem = null }
        }) { Text("Paste") }
        Button(onClick = { find() }, enabled = typed.isNotBlank()) { Text("Find videos") }
    }

    // Opens the video library. Only the Uptodown version has one; in the
    // others this shows nothing. See Library.kt.
    LibraryButton()

    // The daily engine update, which the person chose on first launch.
    var updateOn by remember { mutableStateOf(autoUpdate) }
    var explaining by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Update the download engine daily", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        TextButton(
            onClick = { explaining = true },
            modifier = Modifier.semantics { contentDescription = "What is this?" },
        ) { Text("?", style = MaterialTheme.typography.titleLarge) }
        Switch(checked = updateOn, onCheckedChange = { updateOn = it; onAutoUpdateChange(it) })
    }
    // With daily updates switched off, you can still update whenever you like.
    if (!updateOn) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = onUpdateNow, enabled = !updating) { Text("Update now") }
            if (updateMessage != null) Text(updateMessage, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (explaining) EngineExplanation(onClose = { explaining = false })
}

/** Opened with the question mark next to the daily update switch. */
@Composable
private fun EngineExplanation(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("What is the download engine?") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "It's the part of the app that finds and downloads videos: a free program " +
                        "called yt-dlp, made by a separate team."
                )
                Text(
                    "Websites change often, which can stop downloads from working. Its makers " +
                        "fix this by releasing new versions."
                )
                Text(
                    "Switched on: the app gets the newest version once a day, when you use it. " +
                        "Switched off: you choose when, with Update now."
                )
                Text(
                    "Updates come straight from the makers of yt-dlp, not through your app " +
                        "store, so the store hasn't checked them."
                )
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("OK") } },
    )
}

/** Shown when something without a web link was shared to the app. */
@Composable
fun NoLinkScreen() {
    Text("No link found", style = MaterialTheme.typography.headlineSmall)
    Text("The shared item didn't contain a web link. Try sharing the video's link instead.")
}

/**
 * Shown for a shared or pasted link: first "Looking for videos…", then what
 * was found, then the progress of the downloads you chose.
 */
@Composable
fun ColumnScope.LinkScreen(
    links: DownloadViewModel,
    onOpenVideo: (SavedVideo) -> Unit,
) {
    val url = links.url ?: return

    Text("Got a link", style = MaterialTheme.typography.headlineSmall)
    Text(url, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)

    val found = (links.find as? FindState.Done)?.result
    if (found is FindResult.Several) {
        // These two have a list that scrolls by itself.
        if (links.chosen.isEmpty()) {
            PickVideos(
                videos = found.videos,
                ticked = links.ticked,
                onToggle = { links.toggle(it) },
                onToggleAll = { links.toggleAll(found.videos) },
                quality = links.quality,
                onChooseQuality = { links.chooseQuality(it) },
                onDownload = { links.downloadTicked(found.videos) },
            )
        } else {
            SeveralDownloadsProgress(links = links, onOpenVideo = onOpenVideo)
        }
    } else {
        // Everything else scrolls as a whole, so long error details can be read to the end.
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SingleLinkScreen(links, onOpenVideo)
        }
    }
}

/** What [LinkScreen] shows unless the page has several videos. */
@Composable
private fun SingleLinkScreen(
    links: DownloadViewModel,
    onOpenVideo: (SavedVideo) -> Unit,
) {
    when (val find = links.find) {
        null, FindState.Looking -> {
            Text("Looking for videos on this page…", fontWeight = FontWeight.Medium)
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        is FindState.Failed -> {
            Text("Couldn't look at this page", fontWeight = FontWeight.Medium)
            Text(find.message, color = MaterialTheme.colorScheme.error)
            Button(onClick = { links.findVideos() }) { Text("Try again") }
            TechnicalDetails(find.details)
        }

        is FindState.Done -> when (val result = find.result) {
            FindResult.OnlyBlocked -> {
                Text("This website isn't supported", fontWeight = FontWeight.Medium)
                Text(
                    "The app doesn't download videos from this website, or the only " +
                        "videos on this page come from one it doesn't support.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            FindResult.NoneFound -> {
                Text("No videos found on this page", fontWeight = FontWeight.Medium)
                Text(
                    "Some pages load their videos in ways the app can't see. If you " +
                        "can open the video on its own page, try that page's link instead.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            is FindResult.One -> {
                val chosen = links.chosen.firstOrNull()
                if (chosen == null) {
                    if (result.title != null) Text(result.title, fontWeight = FontWeight.Medium)
                    QualityPicker(links.quality, onChoose = { links.chooseQuality(it) })
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { links.downloadOne(result.item, result.title) },
                            enabled = links.trim?.makesSense != false,
                        ) { Text("Download") }
                        // Optional: download only part of the video.
                        OutlinedButton(onClick = { links.toggleTrimming() }) {
                            Text(if (links.trimming) "Don't trim" else "Trim")
                        }
                    }
                    if (links.trimming) {
                        TrimTimes(
                            start = links.trimStart,
                            end = links.trimEnd,
                            trim = links.trim,
                            onChange = { start, end -> links.setTrimTimes(start, end) },
                        )
                    }
                } else {
                    val state = links.stateOf(chosen.downloadId)
                    OneDownloadProgress(
                        state = state,
                        onCancel = { links.cancel(chosen) },
                        onRetry = { links.retryFailed() },
                        onOpenVideo = onOpenVideo,
                    )
                    val stopped = state is DownloadState.Failed || state is DownloadState.Cancelled
                    if (stopped && links.trim != null) {
                        OutlinedButton(onClick = { links.changeTimes() }) { Text("Change times") }
                    }
                }
            }

            is FindResult.Several -> {} // Shown by LinkScreen.
        }
    }
}

/** The list of videos found on a page, each with a tick box, title and preview picture. */
@Composable
fun ColumnScope.PickVideos(
    videos: List<FoundVideo>,
    ticked: Set<Int>,
    onToggle: (Int) -> Unit,
    onToggleAll: () -> Unit,
    quality: Quality,
    onChooseQuality: (Quality) -> Unit,
    onDownload: () -> Unit,
) {
    Text("Found ${videos.size} videos. Tick the ones you want.", fontWeight = FontWeight.Medium)

    val allTicked = videos.all { it.item in ticked }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onToggleAll),
    ) {
        Checkbox(checked = allTicked, onCheckedChange = { onToggleAll() })
        Text("Select all")
    }

    // The list scrolls if it doesn't fit on the screen.
    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(videos, key = { it.item }) { video ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().clickable { onToggle(video.item) },
            ) {
                Checkbox(checked = video.item in ticked, onCheckedChange = { onToggle(video.item) })
                Thumbnail(video.thumbnail)
                Text(video.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }

    QualityPicker(quality, onChoose = onChooseQuality)

    val count = ticked.size
    Button(onClick = onDownload, enabled = count > 0) {
        Text(
            when (count) {
                0 -> "Download"
                1 -> "Download 1 video"
                else -> "Download $count videos"
            }
        )
    }
}

/**
 * A row of buttons for how sharp the video should be: Best, 1080p, 720p, 480p, 360p.
 * Lower ones make smaller files. The row slides sideways if it doesn't fit.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QualityPicker(chosen: Quality, onChoose: (Quality) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Quality", style = MaterialTheme.typography.titleSmall)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            Quality.entries.forEach { quality ->
                FilterChip(
                    selected = quality == chosen,
                    onClick = { onChoose(quality) },
                    label = { Text(quality.label) },
                )
            }
        }
        Text(
            if (chosen == Quality.BEST) {
                "The sharpest version the site has."
            } else {
                "If the site doesn't have ${chosen.label}, the closest smaller size is used."
            },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** A found video's preview picture, or a plain box with ▶ if the page didn't give one. */
@Composable
fun Thumbnail(address: String?) {
    val shape = Modifier
        .size(width = 96.dp, height = 54.dp)
        .clip(RoundedCornerShape(6.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant)
    if (address == null) {
        Box(shape, contentAlignment = Alignment.Center) {
            Text("▶", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        AsyncImage(
            model = address,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = shape,
        )
    }
}

/** Progress of a single download with a Cancel button, then "Saved" or what went wrong. */
@Composable
fun OneDownloadProgress(
    state: DownloadState,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onOpenVideo: (SavedVideo) -> Unit,
) {
    when (state) {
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
            CanLeaveNote()
            OutlinedButton(onClick = onCancel) { Text("Cancel download") }
        }

        is DownloadState.Finished -> {
            val count = state.videos.size
            Text(
                if (count == 1) "Saved to your gallery ✓" else "Saved $count videos to your gallery ✓",
                fontWeight = FontWeight.Medium
            )
            Text(
                "You'll find it in Movies > ${stringResource(R.string.app_name)}.",
                style = MaterialTheme.typography.bodySmall
            )
            Button(onClick = { onOpenVideo(state.videos.first()) }) { Text("Watch it") }
        }

        is DownloadState.Failed -> {
            Text("Couldn't download this video", fontWeight = FontWeight.Medium)
            Text(state.message, color = MaterialTheme.colorScheme.error)
            Button(onClick = onRetry) { Text("Try again") }
            TechnicalDetails(state.details)
        }

        DownloadState.Cancelled -> {
            Text("Download cancelled", fontWeight = FontWeight.Medium)
            Text(
                "Nothing was saved. You can start it again if you change your mind.",
                style = MaterialTheme.typography.bodySmall
            )
            Button(onClick = onRetry) { Text("Download again") }
        }
    }
}

/** Progress of several downloads from one page, one line per video. */
@Composable
fun ColumnScope.SeveralDownloadsProgress(
    links: DownloadViewModel,
    onOpenVideo: (SavedVideo) -> Unit,
) {
    val states = links.chosen.map { links.stateOf(it.downloadId) }
    val saved = states.count { it is DownloadState.Finished }
    val failed = states.count { it is DownloadState.Failed }
    val cancelled = states.count { it is DownloadState.Cancelled }
    val total = states.size
    val allDone = saved + failed + cancelled == total

    Text(
        when {
            !allDone -> "Downloading $total videos, one after another ($saved of $total saved)"
            saved == total -> "Saved all $total videos to your gallery ✓"
            else -> buildString {
                append("Saved $saved of $total videos.")
                if (failed > 0) append(" $failed couldn't be downloaded.")
                if (cancelled > 0) append(" $cancelled cancelled.")
            }
        },
        fontWeight = FontWeight.Medium
    )
    if (allDone && saved > 0) {
        Text(
            "You'll find them in Movies > ${stringResource(R.string.app_name)}.",
            style = MaterialTheme.typography.bodySmall
        )
    } else if (!allDone) {
        CanLeaveNote()
    }

    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(links.chosen, key = { it.downloadId }) { video ->
            val state = links.stateOf(video.downloadId)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(video.title ?: "Video", maxLines = 2, overflow = TextOverflow.Ellipsis)
                when (state) {
                    is DownloadState.Working -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (state.percent != null) "${state.status} ${state.percent.toInt()}%"
                                else state.status,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { links.cancel(video) }) { Text("Cancel") }
                        }
                        if (state.percent != null) {
                            LinearProgressIndicator(
                                progress = { state.percent / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    is DownloadState.Finished -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Saved ✓", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { onOpenVideo(state.videos.first()) }) { Text("Watch") }
                    }
                    is DownloadState.Failed -> {
                        Text(
                            state.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                        TechnicalDetails(state.details)
                    }
                    DownloadState.Cancelled -> Text("Cancelled", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    when {
        // Stops the one downloading now and takes the rest out of the line.
        !allDone -> OutlinedButton(onClick = { links.cancelAll() }) { Text("Cancel all") }
        failed > 0 && cancelled > 0 ->
            Button(onClick = { links.retryFailed() }) { Text("Try failed and cancelled ones again") }
        failed > 0 -> Button(onClick = { links.retryFailed() }) { Text("Try failed ones again") }
        cancelled > 0 -> Button(onClick = { links.retryFailed() }) { Text("Download cancelled ones again") }
    }
}

/** Reminds you the download carries on if you leave. */
@Composable
fun CanLeaveNote() {
    Text(
        "You can leave this screen. Downloads carry on in the background, " +
            "and a notification tells you when each one is saved. You can " +
            "cancel from the notification too.",
        style = MaterialTheme.typography.bodySmall
    )
}

/**
 * The exact error from yt-dlp, hidden until you tap. Useful for working out
 * what went wrong.
 */
@Composable
fun TechnicalDetails(details: String) {
    if (details.isBlank()) return
    var showDetails by remember { mutableStateOf(false) }
    TextButton(onClick = { showDetails = !showDetails }) {
        Text(if (showDetails) "Hide details" else "Show details")
    }
    if (showDetails) {
        SelectionContainer {
            Text(details, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Preview(showBackground = true)
@Composable
fun PickVideosPreview() {
    MaterialTheme {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            PickVideos(
                videos = listOf(
                    FoundVideo(1, "Cat jumps into a box", null),
                    FoundVideo(2, "Video 2 (Vimeo)", null),
                ),
                ticked = setOf(1),
                onToggle = {},
                onToggleAll = {},
                quality = Quality.P720,
                onChooseQuality = {},
                onDownload = {},
            )
        }
    }
}
