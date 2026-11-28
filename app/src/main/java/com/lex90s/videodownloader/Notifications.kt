package com.lex90s.videodownloader

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Builds and shows the app's notifications. */
object Notifications {

    /** Quiet channel for "downloading…" progress. */
    private const val PROGRESS_CHANNEL = "download_progress"

    /** Normal channel for "saved" and "failed" messages. */
    private const val RESULT_CHANNEL = "download_results"

    /** The number of the ongoing "Downloading…" notification. */
    const val PROGRESS_NOTIFICATION_ID = 1

    /**
     * Registers the two kinds of notification with Android. You can turn each
     * one on or off separately in the phone's Settings > Apps > (the app's name).
     */
    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                PROGRESS_CHANNEL, "Download progress", NotificationManager.IMPORTANCE_LOW
            )
        )
        manager.createNotificationChannel(
            NotificationChannel(
                RESULT_CHANNEL, "Finished downloads", NotificationManager.IMPORTANCE_DEFAULT
            )
        )
    }

    /**
     * The ongoing notification shown while a download runs. [cancelId] is the
     * number of the running download, which its Cancel button stops. When other
     * downloads are [waiting] their turn, a "Cancel all" button is added too.
     */
    fun progress(
        context: Context,
        status: String,
        percent: Float?,
        waiting: Int,
        cancelId: Int?,
    ): Notification {
        val text = if (waiting > 0) "$status ($waiting more waiting)" else status
        val builder = NotificationCompat.Builder(context, PROGRESS_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("Downloading video")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent?.toInt() ?: 0, percent == null)
            .setContentIntent(openAppIntent(context))
        if (cancelId != null) {
            // Each download gets its own button (numbered by the download), so
            // an old button can never cancel the wrong download.
            val cancel = PendingIntent.getService(
                context, cancelId, DownloadService.cancelIntent(context, cancelId),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(0, "Cancel", cancel)
        }
        if (waiting > 0) {
            val cancelAll = PendingIntent.getService(
                context, 0, DownloadService.cancelAllIntent(context),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(0, "Cancel all", cancelAll)
        }
        return builder.build()
    }

    /** Tells you a video was saved. Tapping it plays the video. */
    fun showSaved(context: Context, downloadId: Int, videos: List<SavedVideo>) {
        val first = videos.first()
        val title = if (videos.size == 1) "Video saved" else "${videos.size} videos saved"
        val play = Intent(Intent.ACTION_VIEW)
            .setDataAndType(first.uri, "video/mp4")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val tapAction = PendingIntent.getActivity(
            context, downloadId, play,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        show(
            context, resultId(downloadId),
            NotificationCompat.Builder(context, RESULT_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_download)
                .setContentTitle(title)
                .setContentText("${first.name}. Tap to watch.")
                .setContentIntent(tapAction)
                .setAutoCancel(true)
                .build()
        )
    }

    /** Tells you a download failed, and why. */
    fun showFailed(context: Context, downloadId: Int, message: String) {
        show(
            context, resultId(downloadId),
            NotificationCompat.Builder(context, RESULT_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_download)
                .setContentTitle("Couldn't download video")
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(openAppIntent(context))
                .setAutoCancel(true)
                .build()
        )
    }

    /** Updates the ongoing notification's text and progress bar. */
    fun update(context: Context, notification: Notification) {
        show(context, PROGRESS_NOTIFICATION_ID, notification)
    }

    @SuppressLint("MissingPermission") // We check the permission just below.
    private fun show(context: Context, id: Int, notification: Notification) {
        val manager = NotificationManagerCompat.from(context)
        // If you said no to notifications, Android won't show them. That's fine:
        // downloads still work, you just won't be told when they finish.
        if (manager.areNotificationsEnabled()) {
            manager.notify(id, notification)
        }
    }

    /**
     * The notification number for a finished download. It must never equal
     * [PROGRESS_NOTIFICATION_ID]: when the "Downloading…" notification is removed,
     * anything sharing its number is removed too.
     */
    private fun resultId(downloadId: Int) = 1000 + downloadId

    private fun openAppIntent(context: Context): PendingIntent {
        val open = Intent(context, MainActivity::class.java)
        return PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE)
    }
}
