package com.lex90s.videodownloader

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Downloads a video from a web page link and saves it to the phone's gallery.
 *
 * The hard part, finding the real video file behind a social media
 * link, is done by yt-dlp: a free, widely used download engine that knows how
 * over a thousand websites work. We use a version of it packaged for Android.
 */
object Downloader {

    /** Folder inside the phone's "Movies" folder where videos are saved: the app's name. */
    private fun galleryFolder(context: Context) = "Movies/" + context.getString(R.string.app_name)

    /** File types that count as videos when we look at what yt-dlp saved. */
    private val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mov", "webm", "mkv")

    /**
     * How often test builds fetch the newest yt-dlp. Sites change often and
     * break old versions. Only test builds do this, see [updateIfDue].
     */
    private const val UPDATE_EVERY_MS = 24L * 60 * 60 * 1000

    /** Internal note used when a video from a refused site is skipped, followed by the site. */
    private const val BLOCKED = "Blocked site: "

    /** Internal note used when a post turns out to have no video in it. */
    private const val NO_VIDEO = "yt-dlp finished but saved no video file."

    /** Most videos we list from one page, so a huge page doesn't take forever. */
    private const val MAX_FOUND = 200

    private var isReady = false

    /**
     * Unpacks the download engine the first time it's needed.
     * This takes a few seconds the first time the app is used.
     */
    @Synchronized // The screen and the background downloads can both ask at once.
    private fun prepare(context: Context) {
        if (isReady) return
        useBundledYtDlpAfterAppUpdate(context)
        YoutubeDL.getInstance().init(context)
        FFmpeg.getInstance().init(context)
        isReady = true
    }

    /**
     * The app carries its own copy of yt-dlp (app/src/main/res/raw/ytdlp).
     * The engine unpacks it only the first time, so after the app is updated
     * the phone would keep running the old copy. This throws the unpacked
     * copy away whenever the app's version number changes, so the copy in
     * the new version is unpacked and used instead.
     */
    private fun useBundledYtDlpAfterAppUpdate(context: Context) {
        val prefs = context.getSharedPreferences("downloader", Context.MODE_PRIVATE)
        if (prefs.getInt("ytdlp_unpacked_by_version", -1) == BuildConfig.VERSION_CODE) return
        // Where the engine keeps its unpacked copy of yt-dlp.
        File(context.noBackupFilesDir, "youtubedl-android/yt-dlp/yt-dlp").delete()
        prefs.edit()
            .putInt("ytdlp_unpacked_by_version", BuildConfig.VERSION_CODE)
            .remove("last_update")
            .apply()
    }

    /**
     * In test builds (the green Run button in Android Studio), fetches the
     * newest yt-dlp once a day. If it fails (for example, no internet), we
     * carry on with the version we already have.
     *
     * The Google Play version never does this: Play doesn't allow apps to
     * download new program code from outside Play. It uses the yt-dlp copy
     * built into the app, so each app update ships a fresh copy instead.
     */
    @Synchronized
    private fun updateIfDue(context: Context) {
        if (!BuildConfig.DEBUG) return
        val prefs = context.getSharedPreferences("downloader", Context.MODE_PRIVATE)
        val lastUpdate = prefs.getLong("last_update", 0L)
        if (System.currentTimeMillis() - lastUpdate < UPDATE_EVERY_MS) return
        try {
            YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel._STABLE)
            prefs.edit().putLong("last_update", System.currentTimeMillis()).apply()
        } catch (e: Exception) {
            // Not a problem: the version built into the app still works for most links.
        }
    }

    /**
     * Looks at the page at [url] and lists the videos on it, without downloading
     * anything. This is the "Find videos" step.
     *
     * yt-dlp does the looking. For sites it knows (Vimeo, Reddit…) it finds
     * the video directly. For any other web page it reads the page and picks
     * out every video player in it, which is how pages with several videos
     * become a list. "--flat-playlist" makes it list them quickly, without
     * opening each one.
     */
    suspend fun findVideos(context: Context, url: String): FindResult = withContext(Dispatchers.IO) {
        prepare(context)
        updateIfDue(context)
        SharedLink.blockedSite(url)?.let { return@withContext FindResult.OnlyBlocked(it) }

        val request = YoutubeDLRequest(url).apply {
            // Print what was found as data (JSON) instead of downloading it.
            addOption("--dump-single-json")
            addOption("--flat-playlist")
            addOption("--playlist-end", MAX_FOUND.toString())
        }
        val output = try {
            YoutubeDL.getInstance().execute(request).out.orEmpty()
        } catch (e: Exception) {
            // yt-dlp says "Unsupported URL" when it read the page but found no video in it.
            if (e.message.orEmpty().contains("Unsupported URL", ignoreCase = true)) {
                return@withContext FindResult.NoneFound
            }
            throw DownloadException(friendlyError(e, url), technicalDetails = e.message.orEmpty())
        }
        try {
            readFoundVideos(output)
        } catch (e: Exception) {
            throw DownloadException(
                "Couldn't understand what was found on this page.",
                technicalDetails = e.toString(),
            )
        }
    }

    /** Turns yt-dlp's list of what's on a page (JSON) into a [FindResult]. */
    internal fun readFoundVideos(json: String): FindResult {
        val page = JSONObject(json)
        val type = page.textOrNull("_type") ?: "video"

        // The link is a single video.
        if (type != "playlist" && type != "multi_video") {
            blockedSiteOf(page)?.let { return FindResult.OnlyBlocked(it) }
            return FindResult.One(item = null, title = page.textOrNull("title"))
        }

        // The page holds a list of videos. Each one's position in the list
        // (starting at 1) is how we later tell yt-dlp which ones to download.
        val entries = page.optJSONArray("entries") ?: return FindResult.NoneFound
        val found = mutableListOf<FoundVideo>()
        var firstSkipped: BlockedSite? = null
        for (i in 0 until entries.length()) {
            val entry = entries.optJSONObject(i) ?: continue
            val blocked = blockedSiteOf(entry)
            if (blocked != null) {
                if (firstSkipped == null) firstSkipped = blocked
                continue
            }
            val number = found.size + 1
            // Videos embedded from other sites often have no title until opened,
            // so they're named by number instead, e.g. "Video 3".
            val realTitle = entry.textOrNull("title")
            val thumbnail = thumbnailOf(entry)
            // A video embedded from another site is only listed by its address
            // at first, so its title and picture are fetched afterwards.
            val needsDetails = entry.textOrNull("_type") == "url" &&
                (realTitle == null || thumbnail == null)
            found += FoundVideo(
                item = i + 1,
                title = realTitle ?: "Video $number",
                thumbnail = thumbnail,
                detailsFrom = if (needsDetails) entry.textOrNull("url") else null,
                hasRealTitle = realTitle != null,
            )
        }

        return when {
            found.isEmpty() && firstSkipped != null -> FindResult.OnlyBlocked(firstSkipped)
            found.isEmpty() -> FindResult.NoneFound
            found.size == 1 -> FindResult.One(item = found[0].item, title = found[0].title)
            else -> FindResult.Several(found)
        }
    }

    /**
     * Fetches the real title and preview picture of a video embedded in a page,
     * from its own address [videoUrl]. Returns [video] with them filled in, or
     * unchanged if they can't be fetched (the list still works without them).
     */
    suspend fun fillInDetails(video: FoundVideo): FoundVideo = withContext(Dispatchers.IO) {
        val videoUrl = video.detailsFrom ?: return@withContext video
        try {
            val request = YoutubeDLRequest(videoUrl).apply {
                addOption("--dump-single-json")
                addOption("--no-playlist")
            }
            val info = JSONObject(YoutubeDL.getInstance().execute(request).out.orEmpty())
            video.copy(
                title = if (video.hasRealTitle) video.title else info.textOrNull("title") ?: video.title,
                thumbnail = video.thumbnail ?: thumbnailOf(info),
                detailsFrom = null,
            )
        } catch (e: Exception) {
            video.copy(detailsFrom = null)
        }
    }

    /** The refused site a found video is from (YouTube, Patreon…), or null if it's allowed. */
    private fun blockedSiteOf(entry: JSONObject): BlockedSite? {
        val engine = (entry.textOrNull("ie_key") ?: "") + " " + (entry.textOrNull("extractor_key") ?: "")
        BlockedSite.entries.firstOrNull { engine.contains(it.engineName, ignoreCase = true) }
            ?.let { return it }
        return listOf("url", "webpage_url").firstNotNullOfOrNull { key ->
            entry.textOrNull(key)?.let { SharedLink.blockedSite(it) }
        }
    }

    /** The address of a found video's preview picture, if the page gave one. */
    private fun thumbnailOf(entry: JSONObject): String? {
        entry.textOrNull("thumbnail")?.let { return it }
        val all = entry.optJSONArray("thumbnails") ?: return null
        // yt-dlp lists them smallest to largest, so the last one is the sharpest.
        for (i in all.length() - 1 downTo 0) {
            all.optJSONObject(i)?.textOrNull("url")?.let { return it }
        }
        return null
    }

    /**
     * Reads a piece of text from JSON, or null if it's missing or empty.
     * (Android's own optString() turns a JSON "null" into the word "null".)
     */
    private fun JSONObject.textOrNull(key: String): String? =
        if (isNull(key)) null else optString(key).ifBlank { null }

    /**
     * Downloads the video at [url] and saves it to the gallery.
     *
     * If [item] is given, [url] is a page with several videos, and only the
     * video at that position (from [findVideos]) is downloaded.
     *
     * [quality] limits how sharp the video is. If the site doesn't have that
     * exact size, the closest smaller one is used, or if there's no smaller
     * one, the smallest it has.
     *
     * [processId] is a name for the running yt-dlp, so [stop] can stop it
     * when you press Cancel. A cancelled download throws CancellationException.
     *
     * [onStatus] is called with a short message about what's happening.
     * [onProgress] is called with a number from 0 to 100 while downloading.
     * Returns the saved videos (usually one, but a post can hold several).
     * Throws an exception with a readable message if something goes wrong.
     */
    suspend fun download(
        context: Context,
        url: String,
        item: Int? = null,
        quality: Quality = Quality.BEST,
        processId: String? = null,
        onStatus: (String) -> Unit,
        onProgress: (Float) -> Unit,
    ): List<SavedVideo> = withContext(Dispatchers.IO) {
        onStatus("Getting ready…")
        prepare(context)
        if (BuildConfig.DEBUG) onStatus("Checking for updates…")
        updateIfDue(context)

        // Download into a fresh, empty folder in the app's private storage first.
        val workFolder = File(context.cacheDir, "download-${System.currentTimeMillis()}")
        workFolder.mkdirs()

        try {
            // The screen already refuses YouTube and Patreon links, but check
            // here too in case a download is started some other way.
            SharedLink.blockedSite(url)?.let { throw Exception(BLOCKED + it.name) }

            onStatus("Finding the video…")

            // Most sites: give yt-dlp the shared link and let it find the video.
            // Tumblr: yt-dlp's Tumblr support is currently broken (Tumblr hangs
            // up on it), so we find the video files ourselves and give yt-dlp
            // their direct addresses instead. See Tumblr.kt.
            val tumblrPost = Tumblr.postOf(url)
            val links = if (tumblrPost != null) {
                Tumblr.findVideos(tumblrPost).ifEmpty { throw Exception(NO_VIDEO) }
            } else {
                listOf(url)
            }

            // yt-dlp can report an error even though it saved a video. For
            // example, a post mixing photos and videos downloads the
            // videos, then complains that the photos "have no video". So we note
            // the error, and only give up if no video file was saved at all.
            var engineError: Exception? = null
            var engineOutput = ""
            links.forEachIndexed { index, link ->
                // Stop here if Cancel was pressed (a Tumblr post can hold several videos).
                ensureActive()
                // Videos found in a Tumblr post are plain files with meaningless
                // names, so we name them after the blog and post instead.
                val fileName = if (tumblrPost != null) {
                    val part = if (links.size > 1) " ${index + 1}" else ""
                    "${tumblrPost.blog} ${tumblrPost.id}$part.%(ext)s"
                } else {
                    "%(title).60B [%(id)s].%(ext)s"
                }
                try {
                    val request = newRequest(
                        link, workFolder, fileName,
                        isTumblr = tumblrPost != null, item = item, quality = quality,
                    )
                    val response = YoutubeDL.getInstance().execute(request, processId) { progress, _, _ ->
                        if (progress > 0f) {
                            onStatus("Downloading…")
                            onProgress(progress)
                        }
                    }
                    engineOutput += response.out.orEmpty()
                } catch (e: Exception) {
                    engineError = e
                }
            }

            // Cancel was pressed. yt-dlp was stopped part way, so don't treat
            // that as an error, and don't put a half-finished video in the gallery.
            ensureActive()

            val videoFiles = workFolder.listFiles()
                ?.filter { it.isFile && it.extension.lowercase() in VIDEO_EXTENSIONS }
                ?.sortedBy { it.name }
                .orEmpty()

            if (videoFiles.isEmpty()) {
                // yt-dlp says "does not pass filter" when it skipped a video from a
                // refused site. Its progress lines start with the site's internal
                // name in brackets, e.g. "[patreon] …", which tells us which site.
                if (engineOutput.contains("does not pass filter")) {
                    val site = BlockedSite.entries.firstOrNull {
                        engineOutput.contains("[${it.engineName.lowercase()}", ignoreCase = true)
                    } ?: BlockedSite.YouTube
                    throw Exception(BLOCKED + site.name)
                }
                throw engineError ?: Exception(NO_VIDEO)
            }

            onStatus("Saving to your gallery…")
            videoFiles.map { saveToGallery(context, it) }
        } catch (e: CancellationException) {
            // Cancelled on purpose, so it's not an error to explain.
            throw e
        } catch (e: Exception) {
            throw DownloadException(friendlyError(e, url), technicalDetails = e.message.orEmpty())
        } finally {
            // Also throws away the unfinished file of a cancelled download.
            workFolder.deleteRecursively()
        }
    }

    /**
     * Stops the yt-dlp started with [processId], for the Cancel button.
     * Does nothing if it isn't running (for example, it's still waiting its turn).
     */
    fun stop(processId: String) {
        try {
            YoutubeDL.getInstance().destroyProcessById(processId)
        } catch (e: Exception) {
            // Already stopped. Nothing to do.
        }
    }

    /** The instructions we give yt-dlp for downloading [link] into [workFolder] as [fileName]. */
    private fun newRequest(
        link: String,
        workFolder: File,
        fileName: String,
        isTumblr: Boolean,
        item: Int?,
        quality: Quality,
    ) =
        YoutubeDLRequest(link).apply {
            // Best quality that plays everywhere (MP4), joining video and
            // sound if the site keeps them separate.
            addOption("-f", "bv*[ext=mp4]+ba[ext=m4a]/b[ext=mp4]/bv*+ba/b")
            addOption("--merge-output-format", "mp4")
            // A lower quality was chosen: among the versions above, prefer the
            // sharpest one no bigger than that. If the site has none that small,
            // yt-dlp takes the smallest it has instead, so the download still works.
            // ("res" counts the shorter side, so 720p means the same for
            // upright phone videos as for wide ones.)
            quality.height?.let { addOption("-S", "res:$it") }
            // Tumblr stores videos as .mov files. Repackage them as .mp4 so every
            // gallery app plays them. This is quick: the picture and sound
            // themselves aren't changed.
            if (isTumblr) addOption("--remux-video", "mp4")
            if (item != null) {
                // A page with several videos: take only the one that was ticked.
                addOption("--playlist-items", item.toString())
            } else {
                // If a link points to a video inside a playlist, take just that video.
                addOption("--no-playlist")
            }
            // If one item in a post fails, carry on with the others.
            addOption("--ignore-errors")
            // Skip anything that turns out to be from a refused site (YouTube,
            // Patreon). This catches links that don't look like those sites but
            // lead there, such as a shortened link, or a web page with such a
            // video in it. "&" means every condition must hold.
            addOption(
                "--match-filters",
                BlockedSite.entries.joinToString(" & ") { "extractor_key!*=${it.engineName}" },
            )
            addOption("-o", File(workFolder, fileName).absolutePath)
        }

    /** Copies [file] into the phone's Movies folder so it shows up in the gallery. */
    private fun saveToGallery(context: Context, file: File): SavedVideo {
        val resolver = context.contentResolver
        val details = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, galleryFolder(context))
            // Hide it from other apps until the copy has finished.
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, details)
            ?: throw Exception("Couldn't create the video in your gallery.")

        try {
            resolver.openOutputStream(uri)?.use { output ->
                file.inputStream().use { input -> input.copyTo(output) }
            } ?: throw Exception("Couldn't write the video to your gallery.")
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }

        details.clear()
        details.put(MediaStore.Video.Media.IS_PENDING, 0)
        resolver.update(uri, details, null, null)
        return SavedVideo(name = file.nameWithoutExtension, uri = uri)
    }

    /** Turns yt-dlp's technical error output into one readable sentence. */
    internal fun friendlyError(e: Exception, url: String): String {
        val text = e.message.orEmpty()
        val needsLogin = text.contains("login", ignoreCase = true) ||
            text.contains("cookies", ignoreCase = true)
        return when {
            text.contains(BLOCKED) -> {
                val site = BlockedSite.entries.firstOrNull { text.contains(BLOCKED + it.name) }
                    ?: BlockedSite.YouTube
                "Sorry, this app can't download ${site.siteName} videos."
            }
            needsLogin ->
                "This video is only visible to logged-in users, so it can't be " +
                    "downloaded. Public videos from the same site should still work."
            text.contains("No video formats found", ignoreCase = true) ||
                text.contains("saved no video file", ignoreCase = true) ->
                "This post doesn't seem to contain a video."
            text.contains("Unsupported URL", ignoreCase = true) ->
                "This website isn't supported."
            text.contains("Unable to resolve host", ignoreCase = true) ||
                text.contains("Failed to resolve", ignoreCase = true) ->
                "Couldn't connect. Check your internet connection and try again."
            text.contains("HTTP 404", ignoreCase = true) ||
                text.contains("HTTP Error 404", ignoreCase = true) ->
                "This post couldn't be found. It may have been deleted."
            // The website hung up, or took too long to answer.
            text.contains("Remote end closed connection", ignoreCase = true) ||
                text.contains("Connection reset", ignoreCase = true) ||
                text.contains("timed out", ignoreCase = true) ||
                text.contains("timeout", ignoreCase = true) ->
                "The website stopped answering. Try again in a minute. If it keeps " +
                    "happening, the site may be blocking downloads for now."
            text.contains("HTTP Error 403", ignoreCase = true) ->
                "The website refused the download. It may be blocking downloads for now."
            else -> {
                // Show yt-dlp's own error line, which usually says what went wrong.
                text.lines().lastOrNull { it.startsWith("ERROR:") }
                    ?.removePrefix("ERROR:")?.trim()
                    ?: text.ifBlank { "Something went wrong." }
            }
        }
    }
}

/** A failed download: a short [message] for you, plus yt-dlp's own words for fixing it. */
class DownloadException(message: String, val technicalDetails: String) : Exception(message)

/** A video saved in the gallery: its name and its address, used to open it. */
data class SavedVideo(val name: String, val uri: Uri)

/** What the "Find videos" step found on a page. */
sealed interface FindResult {
    /** One video. [item] is its position on the page, or null if the link is the video itself. */
    data class One(val item: Int?, val title: String?) : FindResult
    /** Several videos, to choose from. */
    data class Several(val videos: List<FoundVideo>) : FindResult
    /** No videos on the page. */
    data object NoneFound : FindResult
    /** Only videos from [site] (YouTube, Patreon…), which the app doesn't download. */
    data class OnlyBlocked(val site: BlockedSite) : FindResult
}

/**
 * A video found on a page: its position on the page, its title and its preview
 * picture. [detailsFrom] is the address to fetch the real title and picture
 * from, while they're still missing. [hasRealTitle] is false while [title] is
 * a stand-in like "Video 2 (Vimeo)".
 */
data class FoundVideo(
    val item: Int,
    val title: String,
    val thumbnail: String?,
    val detailsFrom: String? = null,
    val hasRealTitle: Boolean = true,
)
