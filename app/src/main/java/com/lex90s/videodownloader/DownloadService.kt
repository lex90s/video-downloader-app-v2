package com.lex90s.videodownloader

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Downloads videos in the background, so you can leave the app while they save.
 *
 * Android lets an app keep working in the background only if it shows a
 * notification saying so. That's the "Downloading video" notification. If you
 * share several videos quickly, they wait in line and download one at a time.
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Makes downloads take turns instead of running all at once. */
    private val oneAtATime = Mutex()

    /** How many downloads have been asked for but haven't finished yet. */
    private var unfinished = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val url = intent?.getStringExtra(EXTRA_URL)
        val downloadId = intent?.getIntExtra(EXTRA_ID, -1) ?: -1
        // Which video on a page with several, or null for "the link's video".
        val item = intent?.getIntExtra(EXTRA_ITEM, 0)?.takeIf { it > 0 }
        val quality = Quality.fromName(intent?.getStringExtra(EXTRA_QUALITY))

        // Android requires the notification to appear straight away.
        Notifications.createChannels(this)
        ServiceCompat.startForeground(
            this,
            Notifications.PROGRESS_NOTIFICATION_ID,
            Notifications.progress(this, "Waiting…", null, unfinished),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )

        if (url == null || downloadId < 0) {
            stopIfIdle()
            return START_NOT_STICKY
        }

        unfinished++
        DownloadTracker.update(downloadId, DownloadState.Working("Waiting…", null))
        scope.launch {
            oneAtATime.withLock { runDownload(downloadId, url, item, quality) }
            unfinished--
            stopIfIdle()
        }
        return START_NOT_STICKY
    }

    private suspend fun runDownload(id: Int, url: String, item: Int?, quality: Quality) {
        var lastShownPercent = -1
        var status = "Getting ready…"
        var percent: Float? = null

        fun report() {
            DownloadTracker.update(id, DownloadState.Working(status, percent))
            // Only refresh the notification when the whole-number percentage
            // changes. Android slows down apps that update notifications too often.
            val shown = percent?.toInt() ?: -1
            if (shown != lastShownPercent || percent == null) {
                lastShownPercent = shown
                Notifications.update(
                    this, Notifications.progress(this, status, percent, unfinished - 1)
                )
            }
        }

        try {
            val videos = Downloader.download(
                context = this,
                url = url,
                item = item,
                quality = quality,
                onStatus = { status = it; report() },
                onProgress = { percent = it; report() },
            )
            DownloadTracker.update(id, DownloadState.Finished(videos))
            Notifications.showSaved(this, id, videos)
        } catch (e: DownloadException) {
            DownloadTracker.update(id, DownloadState.Failed(e.message ?: "", e.technicalDetails))
            Notifications.showFailed(this, id, e.message ?: "Something went wrong.")
        } catch (e: Exception) {
            DownloadTracker.update(id, DownloadState.Failed("Something went wrong.", e.toString()))
            Notifications.showFailed(this, id, "Something went wrong.")
        }
    }

    /** Removes the "Downloading" notification and stops once nothing is left to do. */
    private fun stopIfIdle() {
        if (unfinished > 0) return
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_URL = "url"
        private const val EXTRA_ID = "download_id"
        private const val EXTRA_ITEM = "item"
        private const val EXTRA_QUALITY = "quality"

        /**
         * Starts downloading [url] in the background. Returns the download's number.
         * [item] picks one video from a page with several (see Downloader.findVideos).
         * [quality] is how sharp the video should be.
         */
        fun start(context: Context, url: String, item: Int? = null, quality: Quality = Quality.BEST): Int {
            val id = DownloadTracker.newId()
            val intent = Intent(context, DownloadService::class.java)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_ID, id)
                .putExtra(EXTRA_QUALITY, quality.name)
            if (item != null) intent.putExtra(EXTRA_ITEM, item)
            ContextCompat.startForegroundService(context, intent)
            return id
        }
    }
}
