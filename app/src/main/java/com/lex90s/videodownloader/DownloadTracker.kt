package com.lex90s.videodownloader

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicInteger

/** The stages a download goes through, which the screen shows to you. */
sealed interface DownloadState {
    data class Working(val status: String, val percent: Float?) : DownloadState
    data class Finished(val videos: List<SavedVideo>) : DownloadState
    data class Failed(val message: String, val details: String) : DownloadState
    /** You pressed Cancel, on the screen or in the notification. */
    data object Cancelled : DownloadState
}

/**
 * A shared noticeboard of every download and how far it has got.
 *
 * The background download service writes to it, and the screen reads from it,
 * so the screen can show progress while it's open, and it doesn't matter if
 * you close it.
 */
object DownloadTracker {

    private val nextId = AtomicInteger(1)
    private val _downloads = MutableStateFlow<Map<Int, DownloadState>>(emptyMap())

    /** Every download, by its number. */
    val downloads: StateFlow<Map<Int, DownloadState>> = _downloads.asStateFlow()

    /** Gives each new download its own number. */
    fun newId(): Int = nextId.getAndIncrement()

    fun update(id: Int, state: DownloadState) {
        _downloads.update { it + (id to state) }
    }
}
