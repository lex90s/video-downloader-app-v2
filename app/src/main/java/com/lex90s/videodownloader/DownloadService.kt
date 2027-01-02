package com.lex90s.videodownloader

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Downloads videos in the background, so you can leave the app while they save.
 *
 * Android lets an app keep working in the background only if it shows a
 * notification saying so. That's the "Downloading video" notification. If you
 * share several videos quickly, they wait in line and download one at a time.
 * Each download can be cancelled, from the screen or from the notification.
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Makes downloads take turns instead of running all at once. */
    private val oneAtATime = Mutex()

    /** How many downloads have been asked for but haven't finished yet. */
    private var unfinished = 0

    /** Every download that hasn't finished yet, by its number, so it can be cancelled. */
    private val jobs = mutableMapOf<Int, Job>()

    /** The number of the download running right now, or null if none is. */
    private var runningId: Int? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A Cancel button was pressed, on the screen or in the notification.
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancel(intent.getIntExtra(EXTRA_ID, -1))
                stopIfIdle()
                return START_NOT_STICKY
            }
            ACTION_CANCEL_ALL -> {
                jobs.keys.toList().forEach { cancel(it) }
                stopIfIdle()
                return START_NOT_STICKY
            }
        }

        val url = intent?.getStringExtra(EXTRA_URL)
        val downloadId = intent?.getIntExtra(EXTRA_ID, -1) ?: -1
        // Which video on a page with several, or null for "the link's video".
        val item = intent?.getIntExtra(EXTRA_ITEM, 0)?.takeIf { it > 0 }
        val quality = Quality.fromName(intent?.getStringExtra(EXTRA_QUALITY))
        // Which part of the video to download, or null for all of it.
        val trim = intent?.takeIf { it.hasExtra(EXTRA_TRIM_START) }?.let {
            Trim(it.getIntExtra(EXTRA_TRIM_START, 0), it.getIntExtra(EXTRA_TRIM_END, 0).takeIf { end -> end > 0 })
        }

        // Android requires the notification to appear straight away.
        Notifications.createChannels(this)
        ServiceCompat.startForeground(
            this,
            Notifications.PROGRESS_NOTIFICATION_ID,
            Notifications.progress(this, "Waiting…", null, unfinished, runningId),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )

        if (url == null || downloadId < 0) {
            stopIfIdle()
            return START_NOT_STICKY
        }

        unfinished++
        DownloadTracker.update(downloadId, DownloadState.Working("Waiting…", null))
        jobs[downloadId] = scope.launch {
            try {
                oneAtATime.withLock { runDownload(downloadId, url, item, quality, trim) }
            } finally {
                // Runs whether the download finished, failed or was cancelled.
                unfinished--
                jobs.remove(downloadId)
                stopIfIdle()
            }
        }
        return START_NOT_STICKY
    }

    /**
     * Cancels the download with number [id]. If it's waiting its turn, it's
     * taken out of the line. If it's running, yt-dlp is stopped and the
     * unfinished file is thrown away.
     */
    private fun cancel(id: Int) {
        val job = jobs[id] ?: return // Already finished, or never existed.
        DownloadTracker.update(id, DownloadState.Cancelled)
        job.cancel()
        // Stopping yt-dlp takes a moment, so do it off the screen's thread.
        scope.launch(Dispatchers.IO) { Downloader.stop(processId(id)) }
    }

    private suspend fun runDownload(id: Int, url: String, item: Int?, quality: Quality, trim: Trim?) {
        var lastShownPercent = -1
        var status = "Getting ready…"
        var percent: Float? = null
        val job = currentCoroutineContext()[Job]

        fun report() {
            // yt-dlp can send one last progress update just after Cancel was
            // pressed. Ignore it, so the download doesn't look like it restarted.
            if (job?.isActive == false) return
            DownloadTracker.update(id, DownloadState.Working(status, percent))
            // Only refresh the notification when the whole-number percentage
            // changes. Android slows down apps that update notifications too often.
            val shown = percent?.toInt() ?: -1
            if (shown != lastShownPercent || percent == null) {
                lastShownPercent = shown
                Notifications.update(
                    this, Notifications.progress(this, status, percent, unfinished - 1, id)
                )
            }
        }

        runningId = id
        try {
            val videos = Downloader.download(
                context = this,
                url = url,
                item = item,
                quality = quality,
                trim = trim,
                processId = processId(id),
                onStatus = { status = it; report() },
                onProgress = { percent = it; report() },
            )
            DownloadTracker.update(id, DownloadState.Finished(videos))
            Notifications.showSaved(this, id, videos)
        } catch (e: CancellationException) {
            // You pressed Cancel. Not an error, so no "Couldn't download" message.
            DownloadTracker.update(id, DownloadState.Cancelled)
            throw e
        } catch (e: DownloadException) {
            DownloadTracker.update(id, DownloadState.Failed(e.message ?: "", e.technicalDetails))
            Notifications.showFailed(this, id, e.message ?: "Something went wrong.")
        } catch (e: Exception) {
            DownloadTracker.update(id, DownloadState.Failed("Something went wrong.", e.toString()))
            Notifications.showFailed(this, id, "Something went wrong.")
        } finally {
            runningId = null
        }
    }

    /** Removes the "Downloading" notification and stops once nothing is left to do. */
    private fun stopIfIdle() {
        if (unfinished > 0) return
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /**
     * Android 15 and newer let a background download like this run for 6
     * hours a day at most. If that's ever reached, Android calls this and the
     * app must stop straight away, or Android closes it with an error. So we
     * cancel what's left; you can start those downloads again later.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        jobs.keys.toList().forEach { cancel(it) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_CANCEL = "com.lex90s.videodownloader.CANCEL"
        private const val ACTION_CANCEL_ALL = "com.lex90s.videodownloader.CANCEL_ALL"
        private const val EXTRA_URL = "url"
        private const val EXTRA_ID = "download_id"
        private const val EXTRA_ITEM = "item"
        private const val EXTRA_QUALITY = "quality"
        private const val EXTRA_TRIM_START = "trim_start"
        private const val EXTRA_TRIM_END = "trim_end"

        /**
         * Starts downloading [url] in the background. Returns the download's number.
         * [item] picks one video from a page with several (see Downloader.findVideos).
         * [quality] is how sharp the video should be.
         * [trim] is the part to download, or null for the whole video.
         */
        fun start(
            context: Context,
            url: String,
            item: Int? = null,
            quality: Quality = Quality.BEST,
            trim: Trim? = null,
        ): Int {
            val id = DownloadTracker.newId()
            val intent = Intent(context, DownloadService::class.java)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_ID, id)
                .putExtra(EXTRA_QUALITY, quality.name)
            if (item != null) intent.putExtra(EXTRA_ITEM, item)
            if (trim != null) {
                intent.putExtra(EXTRA_TRIM_START, trim.start)
                if (trim.end != null) intent.putExtra(EXTRA_TRIM_END, trim.end)
            }
            ContextCompat.startForegroundService(context, intent)
            return id
        }

        /** Cancels the download with number [id]. */
        fun cancel(context: Context, id: Int) {
            context.startService(cancelIntent(context, id))
        }

        /** What a Cancel button sends to the service to cancel download [id]. */
        fun cancelIntent(context: Context, id: Int): Intent =
            Intent(context, DownloadService::class.java)
                .setAction(ACTION_CANCEL)
                .putExtra(EXTRA_ID, id)

        /** What "Cancel all" sends to the service: cancels every download, running or waiting. */
        fun cancelAllIntent(context: Context): Intent =
            Intent(context, DownloadService::class.java).setAction(ACTION_CANCEL_ALL)

        /** The name the running yt-dlp gets, so Cancel can find and stop it. */
        private fun processId(id: Int) = "download-$id"
    }
}
