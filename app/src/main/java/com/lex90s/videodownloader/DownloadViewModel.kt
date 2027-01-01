package com.lex90s.videodownloader

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.launch

/** How far the "Find videos" step has got. */
sealed interface FindState {
    data object Looking : FindState
    data class Done(val result: FindResult) : FindState
    data class Failed(val message: String, val details: String) : FindState
}

/**
 * One video you chose to download: its title, its position on the page (null
 * if the link is the video itself), and the number of its background download.
 */
data class ChosenVideo(val title: String?, val item: Int?, val downloadId: Int)

/**
 * Remembers the link you're looking at, finds the videos on it, starts their
 * background downloads, and follows their progress for the screen.
 *
 * A "ViewModel" keeps going if the screen is rebuilt, for example when you
 * turn the phone sideways, so nothing is looked up or downloaded twice.
 */
class DownloadViewModel(application: Application) : AndroidViewModel(application) {

    /** The link being looked at, or null on the home screen. */
    var url: String? by mutableStateOf(null)
        private set

    /** What the "Find videos" step found. Null until it starts. */
    var find: FindState? by mutableStateOf(null)
        private set

    /** On a page with several videos: the positions of the ones you ticked. */
    var ticked: Set<Int> by mutableStateOf(emptySet())
        private set

    /** The videos you chose to download. Empty until you press Download. */
    var chosen: List<ChosenVideo> by mutableStateOf(emptyList())
        private set

    /** The latest progress of every download, by its number. */
    var progress: Map<Int, DownloadState> by mutableStateOf(emptyMap())
        private set

    /** How sharp the downloads should be. Remembered for next time. */
    var quality: Quality by mutableStateOf(Quality.remembered(application))
        private set

    /** True once you press Trim, to download only part of the video. */
    var trimming: Boolean by mutableStateOf(false)
        private set

    /** The digits typed for where that part starts and ends. See Trim.kt. */
    var trimStart: String by mutableStateOf("")
        private set
    var trimEnd: String by mutableStateOf("")
        private set

    /** The part to download, or null for the whole video. */
    val trim: Trim? get() = if (trimming) Trim.fromTyped(trimStart, trimEnd) else null

    private var looking: Job? = null

    init {
        // Copy download progress from the shared noticeboard onto the screen.
        viewModelScope.launch {
            DownloadTracker.downloads.collect { progress = it }
        }
    }

    /** Gets the download engine ready in the background. Call it when the app opens. */
    fun warmUp() {
        viewModelScope.launch { Downloader.warmUp(getApplication()) }
    }

    /** How "Update now" is going, or null if it hasn't been pressed. */
    var updateMessage: String? by mutableStateOf(null)
        private set

    /** True while "Update now" is working. */
    var updating: Boolean by mutableStateOf(false)
        private set

    /** Fetches the newest download engine right away. */
    fun updateNow() {
        if (updating) return
        updating = true
        updateMessage = "Updating…"
        viewModelScope.launch {
            updateMessage = Downloader.updateNow(getApplication())
            updating = false
        }
    }

    /** How the download with number [id] is going. */
    fun stateOf(id: Int): DownloadState =
        progress[id] ?: DownloadState.Working("Waiting…", null)

    /**
     * Opens [link]: on the screen it shows the link, then finds its videos.
     * Opening the same link again (for example after turning the phone) does nothing.
     */
    fun open(link: String) {
        if (link == url) return
        close()
        url = link
        if (BlockedSites.isBlocked(link)) {
            find = FindState.Done(FindResult.OnlyBlocked)
        } else if (SharedLink.isSinglePostSite(link)) {
            // Links from the big social media apps point at one post, so
            // there's nothing to choose from: show the Download button straight away.
            // (A post with several videos still saves all of them.)
            find = FindState.Done(FindResult.One(item = null, title = null))
        } else if (SharedLink.isSingleVideo(link)) {
            // Also just one video, but slow to look up. Show the Download button
            // straight away, and get started on the slow part in the meantime.
            find = FindState.Done(FindResult.One(item = null, title = null))
            Downloader.lookAhead(getApplication(), link)
        } else {
            findVideos()
        }
    }

    /** Looks at the page for videos. Also used by "Try again". */
    fun findVideos() {
        val link = url ?: return
        looking?.cancel()
        find = FindState.Looking
        ticked = emptySet()
        looking = viewModelScope.launch {
            find = try {
                FindState.Done(Downloader.findVideos(getApplication(), link))
            } catch (e: DownloadException) {
                FindState.Failed(e.message ?: "Something went wrong.", e.technicalDetails)
            } catch (e: CancellationException) {
                // Leaving the page stops the search. That's not an error.
                throw e
            } catch (e: Exception) {
                FindState.Failed("Something went wrong.", e.toString())
            }
            fillInDetails()
        }
    }

    /**
     * Videos embedded from other sites start without a title or picture.
     * Fetch them a few at a time and update the list as each one arrives.
     */
    private suspend fun fillInDetails() {
        val several = (find as? FindState.Done)?.result as? FindResult.Several ?: return
        val missing = several.videos.filter { it.detailsFrom != null }.take(MAX_DETAILS)
        val fewAtATime = Semaphore(3)
        coroutineScope {
            for (video in missing) {
                launch {
                    val filled = fewAtATime.withPermit { Downloader.fillInDetails(video) }
                    val current = (find as? FindState.Done)?.result as? FindResult.Several ?: return@launch
                    find = FindState.Done(
                        FindResult.Several(current.videos.map { if (it.item == filled.item) filled else it })
                    )
                }
            }
        }
    }

    private companion object {
        /** Most videos to fetch titles and pictures for, so a huge page doesn't take forever. */
        const val MAX_DETAILS = 50
    }

    /** Ticks or unticks the video at position [item]. */
    fun toggle(item: Int) {
        ticked = if (item in ticked) ticked - item else ticked + item
    }

    /** Ticks every video in [videos], or unticks them all if they're all ticked already. */
    fun toggleAll(videos: List<FoundVideo>) {
        val all = videos.map { it.item }.toSet()
        ticked = if (ticked.containsAll(all)) emptySet() else all
    }

    /** Picks how sharp the next downloads should be. */
    fun chooseQuality(choice: Quality) {
        quality = choice
        Quality.remember(getApplication(), choice)
    }

    /** Opens the boxes for trimming, or closes them to download the whole video after all. */
    fun toggleTrimming() {
        trimming = !trimming
    }

    /** Remembers the times typed for trimming. */
    fun setTrimTimes(start: String, end: String) {
        trimStart = start
        trimEnd = end
    }

    /** Downloads the link's only video. [item] is its position on the page, if it's on one. */
    fun downloadOne(item: Int?, title: String?) {
        val link = url ?: return
        if (chosen.isNotEmpty()) return
        chosen = listOf(ChosenVideo(title, item, DownloadService.start(getApplication(), link, item, quality, trim)))
    }

    /** Downloads the ticked videos from [videos], one after another in the background. */
    fun downloadTicked(videos: List<FoundVideo>) {
        val link = url ?: return
        if (chosen.isNotEmpty()) return
        chosen = videos.filter { it.item in ticked }.map { video ->
            ChosenVideo(video.title, video.item, DownloadService.start(getApplication(), link, video.item, quality))
        }
    }

    /** Cancels the download of [video]. The others carry on. */
    fun cancel(video: ChosenVideo) {
        DownloadService.cancel(getApplication(), video.downloadId)
    }

    /** Cancels every download from this link that hasn't finished yet. */
    fun cancelAll() {
        chosen.filter { stateOf(it.downloadId) is DownloadState.Working }.forEach { cancel(it) }
    }

    /** Tries the failed and cancelled downloads again. */
    fun retryFailed() {
        val link = url ?: return
        chosen = chosen.map { video ->
            val state = stateOf(video.downloadId)
            if (state is DownloadState.Failed || state is DownloadState.Cancelled) {
                video.copy(downloadId = DownloadService.start(getApplication(), link, video.item, quality, trim))
            } else {
                video
            }
        }
    }

    /** After a trimmed download failed or was cancelled: goes back to choosing the times. */
    fun changeTimes() {
        chosen = emptyList()
    }

    /** Goes back to the home screen. Downloads already started carry on. */
    fun close() {
        looking?.cancel()
        url = null
        find = null
        ticked = emptySet()
        chosen = emptyList()
        trimming = false
        trimStart = ""
        trimEnd = ""
    }
}
