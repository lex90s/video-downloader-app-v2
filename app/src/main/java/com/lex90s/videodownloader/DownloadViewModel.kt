package com.lex90s.videodownloader

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Starts a background download and follows its progress for the screen.
 *
 * A "ViewModel" keeps going if the screen is rebuilt, for example when you
 * turn the phone sideways, so the download isn't started twice.
 */
class DownloadViewModel(application: Application) : AndroidViewModel(application) {

    /** Null until a download has been started. */
    var state: DownloadState? by mutableStateOf(null)
        private set

    private var following: Job? = null

    /** Starts downloading [url], unless a download has already started. */
    fun start(url: String) {
        if (state != null) return
        state = DownloadState.Working("Getting ready…", null)

        val id = DownloadService.start(getApplication(), url)

        // Copy this download's progress from the shared noticeboard onto the screen.
        following?.cancel()
        following = viewModelScope.launch {
            DownloadTracker.downloads.collect { all ->
                all[id]?.let { state = it }
            }
        }
    }

    /** Lets you try again after a failed download. */
    fun retry(url: String) {
        state = null
        start(url)
    }
}
