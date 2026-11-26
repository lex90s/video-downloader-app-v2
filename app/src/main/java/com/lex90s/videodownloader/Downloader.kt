package com.lex90s.videodownloader

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Downloads a video from a web page link and saves it to the phone's gallery.
 *
 * The hard part, finding the real video file behind an X, Instagram or TikTok
 * link, is done by yt-dlp: a free, widely used download engine that knows how
 * over a thousand websites work. We use a version of it packaged for Android.
 */
object Downloader {

    /** Folder inside the phone's "Movies" folder where videos are saved. */
    private const val GALLERY_FOLDER = "Movies/Video Downloader v2"

    /** How often to fetch the newest yt-dlp. Sites change often and break old versions. */
    /** File types that count as videos when we look at what yt-dlp saved. */
    private val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mov", "webm", "mkv")

    private const val UPDATE_EVERY_MS = 24L * 60 * 60 * 1000

    /** Internal note used when a YouTube video is refused. */
    private const val YOUTUBE_BLOCKED = "Blocked: YouTube video"

    /** Internal note used when a post turns out to have no video in it. */
    private const val NO_VIDEO = "yt-dlp finished but saved no video file."

    private var isReady = false

    /**
     * Unpacks the download engine the first time it's needed.
     * This takes a few seconds the first time the app is used.
     */
    private fun prepare(context: Context) {
        if (isReady) return
        YoutubeDL.getInstance().init(context)
        FFmpeg.getInstance().init(context)
        isReady = true
    }

    /**
     * Fetches the newest yt-dlp once a day. If it fails (for example, no
     * internet), we carry on with the version we already have.
     */
    private fun updateIfDue(context: Context) {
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
     * Downloads the video at [url] and saves it to the gallery.
     *
     * [onStatus] is called with a short message about what's happening.
     * [onProgress] is called with a number from 0 to 100 while downloading.
     * Returns the saved videos (usually one, but a post can hold several).
     * Throws an exception with a readable message if something goes wrong.
     */
    suspend fun download(
        context: Context,
        url: String,
        onStatus: (String) -> Unit,
        onProgress: (Float) -> Unit,
    ): List<SavedVideo> = withContext(Dispatchers.IO) {
        onStatus("Getting ready…")
        prepare(context)
        onStatus("Checking for updates…")
        updateIfDue(context)

        // Download into a fresh, empty folder in the app's private storage first.
        val workFolder = File(context.cacheDir, "download-${System.currentTimeMillis()}")
        workFolder.mkdirs()

        try {
            // The screen already refuses YouTube links, but check here too in
            // case a download is started some other way.
            if (SharedLink.isYouTube(url)) throw Exception(YOUTUBE_BLOCKED)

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
            // example, an Instagram post mixing photos and videos downloads the
            // videos, then complains that the photos "have no video". So we note
            // the error, and only give up if no video file was saved at all.
            var engineError: Exception? = null
            var engineOutput = ""
            links.forEachIndexed { index, link ->
                // Videos found in a Tumblr post are plain files with meaningless
                // names, so we name them after the blog and post instead.
                val fileName = if (tumblrPost != null) {
                    val part = if (links.size > 1) " ${index + 1}" else ""
                    "Tumblr ${tumblrPost.blog} ${tumblrPost.id}$part.%(ext)s"
                } else {
                    "%(title).60B [%(id)s].%(ext)s"
                }
                try {
                    val request = newRequest(link, workFolder, fileName, isTumblr = tumblrPost != null)
                    val response = YoutubeDL.getInstance().execute(request, null) { progress, _, _ ->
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

            val videoFiles = workFolder.listFiles()
                ?.filter { it.isFile && it.extension.lowercase() in VIDEO_EXTENSIONS }
                ?.sortedBy { it.name }
                .orEmpty()

            if (videoFiles.isEmpty()) {
                // yt-dlp says "does not pass filter" when it skipped a YouTube video.
                if (engineOutput.contains("does not pass filter")) throw Exception(YOUTUBE_BLOCKED)
                throw engineError ?: Exception(NO_VIDEO)
            }

            onStatus("Saving to your gallery…")
            videoFiles.map { saveToGallery(context, it) }
        } catch (e: Exception) {
            throw DownloadException(friendlyError(e, url), technicalDetails = e.message.orEmpty())
        } finally {
            workFolder.deleteRecursively()
        }
    }

    /** The instructions we give yt-dlp for downloading [link] into [workFolder] as [fileName]. */
    private fun newRequest(link: String, workFolder: File, fileName: String, isTumblr: Boolean) =
        YoutubeDLRequest(link).apply {
            // Best quality that plays everywhere (MP4), joining video and
            // sound if the site keeps them separate.
            addOption("-f", "bv*[ext=mp4]+ba[ext=m4a]/b[ext=mp4]/bv*+ba/b")
            addOption("--merge-output-format", "mp4")
            // Tumblr stores videos as .mov files. Repackage them as .mp4 so every
            // gallery app plays them. This is quick: the picture and sound
            // themselves aren't changed.
            if (isTumblr) addOption("--remux-video", "mp4")
            // If a link points to a video inside a playlist, take just that video.
            addOption("--no-playlist")
            // If one item in a post fails, carry on with the others.
            addOption("--ignore-errors")
            // Skip anything that turns out to be a YouTube video. This catches
            // links that don't look like YouTube but lead there, such as a
            // shortened link, or a web page with a YouTube video in it.
            addOption("--match-filters", "extractor_key!*=Youtube")
            addOption("-o", File(workFolder, fileName).absolutePath)
        }

    /** Copies [file] into the phone's Movies folder so it shows up in the gallery. */
    private fun saveToGallery(context: Context, file: File): SavedVideo {
        val resolver = context.contentResolver
        val details = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, GALLERY_FOLDER)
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
    private fun friendlyError(e: Exception, url: String): String {
        val text = e.message.orEmpty()
        val needsLogin = text.contains("login", ignoreCase = true) ||
            text.contains("cookies", ignoreCase = true)
        return when {
            text.contains(YOUTUBE_BLOCKED) ->
                "Sorry, this app can't download YouTube videos."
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
