package com.lex90s.videodownloader

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantReadWriteLock
import java.util.zip.ZipInputStream
import kotlin.concurrent.read

/**
 * Downloads a video from a web page link and saves it to the phone's gallery.
 *
 * The hard part, finding the real video file behind a social media
 * link, is done by yt-dlp: a free, widely used download engine that knows how
 * over a thousand websites work. We use a version of it packaged for Android.
 */
object Downloader {

    /** Folder inside the phone's "Movies" folder where videos are saved: the app's name. */
    internal fun galleryFolder(context: Context) = "Movies/" + context.getString(R.string.app_name)

    /** File types that count as videos when we look at what yt-dlp saved. */
    private val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mov", "webm", "mkv")

    /**
     * Remembers whether the person said yes to daily yt-dlp updates. Off until
     * they say yes: F-Droid and IzzyOnDroid only allow an app to download new
     * program code if the person agreed to it first.
     */
    const val AUTO_UPDATE = "auto_update_engine"

    /** How often to fetch the newest yt-dlp. Sites change often and break old versions. */
    private const val UPDATE_EVERY_MS = 24L * 60 * 60 * 1000

    /** Internal note used when a post turns out to have no video in it. */
    private const val NO_VIDEO = "yt-dlp finished but saved no video file."

    /** Internal note used when a video is from a site this version doesn't download from. */
    private const val BLOCKED = "This video is from a blocked site."

    /** Internal note used when trimming, if the part asked for is after the video's end. */
    private const val ENDS_EARLIER = "The video ends before the chosen start time."

    /**
     * Where the makers of yt-dlp publish it. This always forwards to the newest
     * version, whose own address has the version number in it.
     */
    private const val NEWEST_ENGINE = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp"

    /** Most videos we list from one page, so a huge page doesn't take forever. */
    private const val MAX_FOUND = 200

    private var isReady = false

    /** True if yt-dlp has just been unpacked and hasn't run yet. */
    @Volatile
    private var engineIsNew = false

    /**
     * Lets any number of yt-dlps run side by side, but never while yt-dlp
     * itself is being replaced by a newer one.
     */
    private val engineLock = ReentrantReadWriteLock()

    /** Where yt-dlp is on the phone. */
    private fun engine(context: Context) = File(
        context.noBackupFilesDir,
        "${YoutubeDL.baseName}/${YoutubeDL.ytdlpDirName}/${YoutubeDL.ytdlpBin}",
    )

    /**
     * A small file holding the address the current yt-dlp was downloaded from.
     * Its date says when we last checked for a newer one. It's kept inside
     * yt-dlp's own folder, so that if yt-dlp is ever replaced by the old one
     * built into the app, this disappears with it.
     */
    private fun lastCheck(context: Context) = File(engine(context), "last-update-check")

    /**
     * Gets the engine ready as soon as the app opens, so there's less to wait
     * for when you look for videos. Does nothing if it's ready already.
     */
    suspend fun warmUp(context: Context) = withContext(Dispatchers.IO) {
        try {
            prepare(context)
            updateIfDue(context)
            if (engineIsNew) {
                // The first run of a new yt-dlp is slow. Get it over with now.
                engineIsNew = false
                run(YoutubeDLRequest(emptyList()).addOption("--version"))
            }
        } catch (e: Exception) {
            // Not a problem here: looking for videos tries again, and explains what's wrong.
        }
    }

    /**
     * Unpacks the download engine the first time it's needed.
     * This takes a few seconds the first time the app is used.
     */
    @Synchronized // The screen and the background downloads can both ask at once.
    private fun prepare(context: Context) {
        if (isReady) return
        YoutubeDL.getInstance().init(context)
        FFmpeg.getInstance().init(context)
        unpackEngine(context)
        isReady = true
    }

    /**
     * yt-dlp comes as one zip file, which has to be read and translated from
     * scratch every time it starts. Unpacked into a folder, the phone keeps the
     * translated version, so yt-dlp starts about three times faster. If
     * unpacking fails, the zip file stays and works as before.
     */
    private fun unpackEngine(context: Context) {
        val engine = engine(context)
        if (!engine.isFile) return // Already unpacked.
        try {
            installEngine(context, engine)
        } catch (e: Exception) {
            // See above.
        }
    }

    /** Unpacks [zipFile] and puts it in place of the yt-dlp we have. If that fails, nothing changes. */
    private fun installEngine(context: Context, zipFile: File) {
        val engine = engine(context)
        val unpacked = File(engine.parentFile, "unpacking")
        try {
            unpacked.deleteRecursively()
            zipFile.inputStream().buffered().use { file ->
                // yt-dlp puts a line of text, "#!/usr/bin/env python3", in front of
                // the zip. Newer Android versions refuse to open a zip like that,
                // so skip the line and read what comes after it.
                file.mark(2)
                if (file.read() == '#'.code) {
                    do { val next = file.read() } while (next != '\n'.code && next != -1)
                } else {
                    file.reset()
                }
                val zip = ZipInputStream(file)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val target = File(unpacked, entry.name)
                    // Never write outside the folder, whatever the zip file says.
                    if (!target.canonicalPath.startsWith(unpacked.canonicalPath + "/")) continue
                    target.parentFile?.mkdirs()
                    target.outputStream().use { zip.copyTo(it) }
                }
            }
            if (!File(unpacked, "__main__.py").exists()) throw IOException("This isn't yt-dlp.")
            if (!engine.deleteRecursively() || !unpacked.renameTo(engine)) {
                throw IOException("Couldn't replace the old version.")
            }
            engineIsNew = true
        } finally {
            unpacked.deleteRecursively()
        }
    }

    /**
     * Fetches the newest yt-dlp once a day, but only if the person turned
     * this on (see [AUTO_UPDATE]). If it fails (for example, no internet),
     * we carry on with the version we already have.
     */
    @Synchronized
    private fun updateIfDue(context: Context) {
        val prefs = context.getSharedPreferences("downloader", Context.MODE_PRIVATE)
        if (!prefs.getBoolean(AUTO_UPDATE, false)) return
        val checked = lastCheck(context)
        if (System.currentTimeMillis() - checked.lastModified() < UPDATE_EVERY_MS) return
        // If a video is being looked up or downloaded right now, don't wait: try again next time.
        // If updating fails, that's not a problem: the version we have still works for most links.
        update(context, waitSeconds = 0)
    }

    /**
     * Fetches the newest yt-dlp when you press "Update now", whether or not
     * daily updates are on. Returns a short message about how it went.
     */
    suspend fun updateNow(context: Context): String = withContext(Dispatchers.IO) {
        try {
            prepare(context)
            val result = update(context, waitSeconds = 20)
            warmUp(context) // The first run of a new yt-dlp is slow. Get it over with now.
            result
        } catch (e: Exception) {
            updateProblem(e)
        }
    }

    /**
     * Fetches the newest yt-dlp. It can't be replaced while it's finding or
     * downloading a video, so this first waits up to [waitSeconds] for that.
     * Returns a short message about how it went.
     */
    @Synchronized
    private fun update(context: Context, waitSeconds: Long): String {
        val checked = lastCheck(context)
        val lock = engineLock.writeLock()
        if (!lock.tryLock(waitSeconds, TimeUnit.SECONDS)) {
            return "The engine is busy with a video. Try again when it's finished."
        }
        val download = File(context.cacheDir, "newest-engine")
        return try {
            val address = connect(NEWEST_ENGINE) { it.getHeaderField("Location") }
                ?: throw IOException("No newest version found.")
            if (checked.exists() && checked.readText() == address) {
                checked.setLastModified(System.currentTimeMillis())
                "You already have the newest version ✓"
            } else {
                connect(address, follow = true) { page ->
                    page.inputStream.use { from -> download.outputStream().use { from.copyTo(it) } }
                }
                installEngine(context, download)
                checked.writeText(address)
                "Updated ✓"
            }
        } catch (e: Exception) {
            updateProblem(e)
        } finally {
            download.delete()
            lock.unlock()
        }
    }

    /** Opens [address], and lets [read] take what it needs from the answer. */
    private fun <T> connect(address: String, follow: Boolean = false, read: (HttpURLConnection) -> T): T {
        val page = URL(address).openConnection() as HttpURLConnection
        try {
            page.instanceFollowRedirects = follow
            page.connectTimeout = 15_000
            page.readTimeout = 30_000
            if (page.responseCode >= 400) throw IOException("The website answered: error ${page.responseCode}.")
            return read(page)
        } finally {
            page.disconnect()
        }
    }

    /** Says why updating yt-dlp didn't work. */
    private fun updateProblem(e: Exception): String =
        if (e is UnknownHostException) {
            "Couldn't reach github.com, where updates come from. Check your internet connection."
        } else {
            "Couldn't update. Try again later. (${e.message ?: e.javaClass.simpleName})"
        }

    /** Runs yt-dlp and waits for it to finish. See [download] for [processId]. */
    private fun run(
        request: YoutubeDLRequest,
        processId: String? = null,
        errorsInOutput: Boolean = false,
        onProgress: ((Float, Long, String) -> Unit)? = null,
    ): YoutubeDLResponse = engineLock.read {
        YoutubeDL.getInstance().execute(request, processId, errorsInOutput, onProgress)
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
        if (BlockedSites.leadsToBlockedSite(url)) return@withContext FindResult.OnlyBlocked
        prepare(context)
        updateIfDue(context)

        val request = YoutubeDLRequest(url).apply {
            // Print what was found as data (JSON) instead of downloading it.
            addOption("--dump-single-json")
            addOption("--flat-playlist")
            addOption("--playlist-end", MAX_FOUND.toString())
        }
        val output = try {
            run(request).out.orEmpty()
        } catch (e: Exception) {
            // yt-dlp says "Unsupported URL" when it read the page but found no video in it.
            if (e.message.orEmpty().contains("Unsupported URL", ignoreCase = true)) {
                return@withContext FindResult.NoneFound
            }
            throw DownloadException(friendlyError(e, url), technicalDetails = e.message.orEmpty())
        }
        try {
            readFoundVideos(output).also { result ->
                // The link is the video itself: keep what was found for the download.
                if (result is FindResult.One && result.item == null) {
                    lastLookup = Lookup(url, output, System.currentTimeMillis())
                }
            }
        } catch (e: Exception) {
            throw DownloadException(
                "Couldn't understand what was found on this page.",
                technicalDetails = e.toString(),
            )
        }
    }

    /**
     * Everything yt-dlp found out about the video at [url], as data (JSON).
     * Working that out can be the slowest part of a download, so the download
     * uses this instead of doing it all a second time.
     */
    private class Lookup(val url: String, val json: String, val time: Long)

    /** The last single video that was looked up. */
    @Volatile
    private var lastLookup: Lookup? = null

    /** Websites' video addresses stop working after a while, so don't use an old lookup. */
    private const val LOOKUP_LASTS_MS = 30L * 60 * 1000

    /** Look-ups started by [lookAhead] that are still running, by link. */
    private val lookingAhead = ConcurrentHashMap<String, Deferred<Unit>>()
    private val lookAheadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Starts looking up the video at [url] in the background, while the Download
     * button is already on the screen. Nothing is downloaded. If it goes wrong,
     * the download looks the video up itself, and explains any problem.
     */
    fun lookAhead(context: Context, url: String) {
        if (lookingAhead.containsKey(url) || freshLookup(url) != null) return
        val job = lookAheadScope.async(start = CoroutineStart.LAZY) {
            try {
                findVideos(context, url)
            } catch (e: Exception) {
                // See above.
            } finally {
                lookingAhead.remove(url)
            }
            Unit
        }
        lookingAhead[url] = job
        job.start()
    }

    /** What was found out about [url], unless it's another link or too long ago. */
    private fun freshLookup(url: String): Lookup? =
        lastLookup?.takeIf { it.url == url && System.currentTimeMillis() - it.time < LOOKUP_LASTS_MS }

    /** Turns yt-dlp's list of what's on a page (JSON) into a [FindResult]. */
    internal fun readFoundVideos(json: String): FindResult {
        val page = JSONObject(json)
        val type = page.textOrNull("_type") ?: "video"

        // The link is a single video.
        if (type != "playlist" && type != "multi_video") {
            if (BlockedSites.isBlocked(page)) return FindResult.OnlyBlocked
            return FindResult.One(item = null, title = page.textOrNull("title"))
        }

        // The page holds a list of videos. Each one's position in the list
        // (starting at 1) is how we later tell yt-dlp which ones to download.
        val entries = page.optJSONArray("entries") ?: return FindResult.NoneFound
        val found = mutableListOf<FoundVideo>()
        var skippedBlocked = false
        for (i in 0 until entries.length()) {
            val entry = entries.optJSONObject(i) ?: continue
            if (BlockedSites.isBlocked(entry)) {
                skippedBlocked = true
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
            found.isEmpty() && skippedBlocked -> FindResult.OnlyBlocked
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
            val info = JSONObject(run(request).out.orEmpty())
            video.copy(
                title = if (video.hasRealTitle) video.title else info.textOrNull("title") ?: video.title,
                thumbnail = video.thumbnail ?: thumbnailOf(info),
                detailsFrom = null,
            )
        } catch (e: Exception) {
            video.copy(detailsFrom = null)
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
     * [trim] is the part of the video to download, or null for all of it.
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
        trim: Trim? = null,
        processId: String? = null,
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
            onStatus("Finding the video…")
            // The screen already refuses blocked sites, but check here too, for
            // links that skip the "Find videos" step.
            if (BlockedSites.leadsToBlockedSite(url)) throw Exception(BLOCKED)

            // Most sites: give yt-dlp the shared link and let it find the video.
            // Tumblr: yt-dlp's Tumblr support is currently broken (Tumblr hangs
            // up on it), so we find the video files ourselves and give yt-dlp
            // their direct addresses instead. See Tumblr.kt.
            val tumblrPost = Tumblr.postOf(url)

            // If this video is being looked up already, wait for that to finish.
            lookingAhead[url]?.await()
            // Save what was found in a file for yt-dlp.
            val lookupFile = freshLookup(url)?.takeIf { item == null && tumblrPost == null }?.let {
                File(workFolder, "lookup.json").apply { writeText(it.json) }
            }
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
                fun fetch(lookupFile: File?) {
                    val ffmpeg = if (trim != null) TrimProgress(trim) else null
                    try {
                        val request = newRequest(
                            link, workFolder, fileName,
                            isTumblr = tumblrPost != null, item = item, quality = quality, trim = trim,
                            lookupFile = lookupFile,
                        )
                        val response = run(
                            request, processId, errorsInOutput = ffmpeg != null,
                        ) { progress, _, line ->
                            if (ffmpeg != null) {
                                if (ffmpeg.read(line)) onStatus("Downloading…")
                                ffmpeg.percent?.let { onProgress(it) }
                            } else if (progress > 0f) {
                                onStatus("Downloading…")
                                onProgress(progress)
                            }
                        }
                        engineOutput += response.out.orEmpty()
                    } catch (e: Exception) {
                        engineError = if (ffmpeg != null) Exception(ffmpeg.messages.toString(), e) else e
                    }
                    ensureActive()
                    if (engineError == null && ffmpeg?.isPastTheEnd == true) throw Exception(ENDS_EARLIER)
                }
                fetch(lookupFile)
                if (lookupFile != null && savedVideos(workFolder).isEmpty()) {
                    // The video's address from the lookup may have stopped working.
                    // Start again from the link, unless Cancel was pressed.
                    ensureActive()
                    lastLookup = null
                    workFolder.listFiles()?.forEach { it.delete() }
                    engineError = null
                    onStatus("Finding the video…")
                    fetch(null)
                }
            }

            // Cancel was pressed. yt-dlp was stopped part way, so don't treat
            // that as an error, and don't put a half-finished video in the gallery.
            ensureActive()

            val videoFiles = savedVideos(workFolder)

            if (videoFiles.isEmpty()) {
                // yt-dlp's words for skipping a video because of the engine filter.
                if (engineOutput.contains("does not pass filter")) throw Exception(BLOCKED)
                throw engineError ?: Exception(NO_VIDEO)
            }

            onStatus("Saving to your gallery…")
            val saved = videoFiles.map { saveToGallery(context, it) }
            // Uptodown version only: the library notes which page they came from.
            Library.remember(context, url, saved)
            saved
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

    /** The finished videos yt-dlp saved in [folder]. */
    private fun savedVideos(folder: File): List<File> = folder.listFiles()
        ?.filter { it.isFile && it.extension.lowercase() in VIDEO_EXTENSIONS }
        ?.sortedBy { it.name }
        .orEmpty()

    /**
     * Stops the yt-dlp started with [processId], for the Cancel button.
     * Does nothing if it isn't running (for example, it's still waiting its turn).
     */
    fun stop(processId: String) {
        try {
            if (YoutubeDL.getInstance().destroyProcessById(processId)) stopFFmpeg()
        } catch (e: Exception) {
            // Already stopped. Nothing to do.
        }
    }

    /**
     * When trimming, yt-dlp hands the download to another program, FFmpeg, which
     * would carry on by itself after yt-dlp is stopped. Android only shows us
     * this app's own programs, and only one download runs at a time, so any
     * FFmpeg we find belongs to the download that was cancelled.
     */
    private fun stopFFmpeg() {
        File("/proc").listFiles().orEmpty().forEach { folder ->
            val id = folder.name.toIntOrNull() ?: return@forEach
            val command = try { File(folder, "cmdline").readText() } catch (e: IOException) { "" }
            if (command.substringBefore('\u0000').endsWith("/libffmpeg.so")) {
                android.os.Process.killProcess(id)
            }
        }
    }

    /**
     * Follows a trimmed download. FFmpeg does those, and instead of a percentage
     * it reports how much of the video it has saved, like "time=00:00:12.50".
     */
    private class TrimProgress(private val trim: Trim) {
        /** From 0 to 100, or null if we don't know how long the part is. */
        var percent: Float? = null
            private set

        /** FFmpeg counts below zero if the video ended before the start of the part. */
        var isPastTheEnd = false
            private set

        /** Everything else that was said, to explain what went wrong. */
        val messages = StringBuilder()

        /** Reads one line. Returns true if it was about progress. */
        fun read(line: String): Boolean {
            val time = TIME.find(line)
            if (time == null) {
                messages.appendLine(line)
                return false
            }
            val (minus, hours, minutes, seconds) = time.destructured
            isPastTheEnd = minus.isNotEmpty()
            if (!isPastTheEnd && trim.end != null) {
                val saved = hours.toInt() * 3600 + minutes.toInt() * 60 + seconds.toInt()
                percent = (100f * saved / (trim.end - trim.start)).coerceAtMost(100f)
            }
            return true
        }

        private companion object {
            val TIME = Regex("size=.*time=(-?)(\\d+):(\\d+):(\\d+)")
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
        trim: Trim?,
        lookupFile: File?,
    ) =
        // With a lookup file, the file says which video to download, so the link isn't given.
        (if (lookupFile == null) YoutubeDLRequest(link) else YoutubeDLRequest(emptyList())).apply {
            if (lookupFile != null) addOption("--load-info-json", lookupFile.absolutePath)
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
            // Download only part of the video.
            if (trim != null) addOption("--download-sections", trim.engineOption)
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
            // Uptodown version only: skip videos from the blocked sites.
            if (BlockedSites.isOn) addOption("--match-filters", BlockedSites.engineFilter)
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
            text.contains(BLOCKED) ->
                "This app doesn't download videos from this website."
            text.contains(ENDS_EARLIER) ->
                "This video is shorter than the start time you chose, so there was " +
                    "nothing to save."
            needsLogin ->
                "This video is only visible to logged-in users, so it can't be " +
                    "downloaded. Public videos from the same site should still work."
            text.contains("No video formats found", ignoreCase = true) ||
                text.contains("saved no video file", ignoreCase = true) ->
                "This post doesn't seem to contain a video."
            text.contains("Unsupported URL", ignoreCase = true) ->
                "This website isn't supported."
            text.contains("Unable to resolve host", ignoreCase = true) ||
                text.contains("Failed to resolve", ignoreCase = true) ||
                text.contains("No address associated", ignoreCase = true) ->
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
            // yt-dlp asks people to report this to its makers. It nearly always means
            // the website changed and yt-dlp hasn't caught up yet.
            text.contains("please report this issue", ignoreCase = true) ->
                "The download engine couldn't read this website. The site may have " +
                    "changed. Updating the download engine (on the home screen) usually fixes this."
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
    /** Only videos from sites this version doesn't download from (see [BlockedSites]). */
    data object OnlyBlocked : FindResult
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
