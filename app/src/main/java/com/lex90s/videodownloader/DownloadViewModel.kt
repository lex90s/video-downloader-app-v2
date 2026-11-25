package com.lex90s.videodownloader

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

/** The stages a download goes through, which the screen shows to you. */
sealed interface DownloadState {
    data object NotStarted : DownloadState
    data class Working(val status: String, val percent: Float?) : DownloadState
    data class Finished(val videos: List<SavedVideo>) : DownloadState
    data class Failed(val message: String, val details: String) : DownloadState
}

/**
 * Runs the download and remembers how far it has got.
 *
 * A "ViewModel" keeps going if the screen is rebuilt, for example when you
 * turn the phone sideways, so the download isn't interrupted or started twice.
 */
class DownloadViewModel(application: Application) : AndroidViewModel(application) {

    var state: DownloadState by mutableStateOf(DownloadState.NotStarted)
        private set

    /** Starts downloading [url], unless a download has already started. */
    fun start(url: String) {
        if (state != DownloadState.NotStarted) return
        state = DownloadState.Working("Getting ready…", null)

        viewModelScope.launch {
            state = try {
                val videos = Downloader.download(
                    context = getApplication(),
                    url = url,
                    onStatus = { status ->
                        val percent = (state as? DownloadState.Working)?.percent
                        state = DownloadState.Working(status, percent)
                    },
                    onProgress = { percent ->
                        val status = (state as? DownloadState.Working)?.status ?: "Downloading…"
                        state = DownloadState.Working(status, percent)
                    },
                )
                DownloadState.Finished(videos)
            } catch (e: DownloadException) {
                DownloadState.Failed(e.message ?: "Something went wrong.", e.technicalDetails)
            } catch (e: Exception) {
                DownloadState.Failed("Something went wrong.", e.toString())
            }
        }
    }

    /** Lets you try again after a failed download. */
    fun retry(url: String) {
        state = DownloadState.NotStarted
        start(url)
    }
}
