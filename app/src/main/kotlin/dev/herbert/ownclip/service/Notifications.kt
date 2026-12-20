package dev.herbert.ownclip.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.herbert.ownclip.core.JobCopy
import dev.herbert.ownclip.data.DownloadJob
import dev.herbert.ownclip.data.JobStatus
import kotlin.math.roundToInt

object Notifications {

    const val CHANNEL_PROGRESS = "download_progress"
    const val CHANNEL_RESULTS = "download_results"
    const val PROGRESS_ID = 4100

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val progress = NotificationChannel(
            CHANNEL_PROGRESS,
            "Download progress",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Shows the current download and its progress."
            setShowBadge(false)
        }
        val results = NotificationChannel(
            CHANNEL_RESULTS,
            "Download results",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Tells you when a video has been saved or has failed."
        }
        manager.createNotificationChannel(progress)
        manager.createNotificationChannel(results)
    }

    fun canNotify(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return true
    }

    fun startingNotification(context: Context): Notification =
        NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("OwnClip")
            .setContentText("Preparing download…")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setProgress(0, 0, true)
            .build()

    fun postProgress(
        context: Context,
        job: DownloadJob,
        cancelIntent: PendingIntent,
        destinationLabel: String,
    ) {
        if (!canNotify(context)) return
        val indeterminate = job.status == JobStatus.MERGING ||
            job.status == JobStatus.SAVING ||
            job.status == JobStatus.QUEUED
        val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(job.title)
            .setContentText(JobCopy.progressLabels(job, destinationLabel).joinToString(", "))
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(
                100,
                job.progress.roundToInt().coerceIn(0, 100),
                indeterminate,
            )
            .addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "Cancel",
                    cancelIntent,
                ).build(),
            )
        notifySafely(context, PROGRESS_ID, builder.build())
    }

    fun postDone(
        context: Context,
        job: DownloadJob,
        savedTo: String,
        openAppIntent: PendingIntent,
        openVideoIntent: PendingIntent?,
    ) {
        if (!canNotify(context)) return
        val builder = NotificationCompat.Builder(context, CHANNEL_RESULTS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(job.title)
            .setContentText("Saved to $savedTo")
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
        if (openVideoIntent != null) {
            builder.addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_media_play,
                    "Open",
                    openVideoIntent,
                ).build(),
            )
        }
        notifySafely(context, notificationId(job.id), builder.build())
    }

    fun postFailed(context: Context, job: DownloadJob, openAppIntent: PendingIntent) {
        if (!canNotify(context)) return
        val builder = NotificationCompat.Builder(context, CHANNEL_RESULTS)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(job.title)
            .setContentText(job.errorTitle ?: "Download failed")
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
        notifySafely(context, notificationId(job.id), builder.build())
    }

    fun cancelProgress(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(PROGRESS_ID) }
    }

    fun notificationId(jobId: String): Int = 5000 + (jobId.hashCode() and 0x0FFFFFFF) % 100000

    private fun notifySafely(context: Context, id: Int, notification: Notification) {
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Notification permission was revoked between checks; nothing to do.
        }
    }
}
