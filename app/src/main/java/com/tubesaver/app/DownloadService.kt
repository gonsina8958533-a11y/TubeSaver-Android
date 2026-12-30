package com.tubesaver.app

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()
    private val notifManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                val jobId = intent.getStringExtra(EXTRA_JOB_ID)
                if (!jobId.isNullOrBlank()) {
                    cancelledIds.add(jobId)
                    try {
                        YoutubeDL.getInstance().destroyProcessById(jobId)
                    } catch (t: Throwable) {
                        Log.w("DownloadService", "Cancel error", t)
                    }
                    DownloadStore.update(jobId) {
                        it.copy(
                            status = DownloadStatus.CANCELLED,
                            statusLine = "Cancelled",
                            error = "Cancelled by user."
                        )
                    }
                    notifManager.cancel(notificationIdFor(jobId))
                    stopIfIdle()
                }
                return START_NOT_STICKY
            }

            ACTION_ENQUEUE -> {
                val url = intent.getStringExtra(EXTRA_URL) ?: return START_NOT_STICKY
                val qualityId = intent.getStringExtra(EXTRA_QUALITY_ID) ?: "1080"
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "YouTube Video"
                val channel = intent.getStringExtra(EXTRA_CHANNEL) ?: ""
                val thumb = intent.getStringExtra(EXTRA_THUMB) ?: ""

                val job = DownloadStore.enqueue(url, title, channel, thumb, qualityId)
                startForeground(
                    notificationIdFor(job.id),
                    buildProgressNotification(job, 0, "Preparing download…")
                )
                scope.launch { executeDownload(job) }
            }
        }
        return START_NOT_STICKY
    }

    private fun executeDownload(job: DownloadJob) {
        try {
            // Ensure engine is initialized before running.
            if (!TubeSaverApp.engineReady.value) {
                YoutubeDL.getInstance().init(applicationContext)
                com.yausername.ffmpeg.FFmpeg.getInstance().init(applicationContext)
            }

            val downloadsRoot = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS
            )
            val saveDir = File(downloadsRoot, "TubeSaver").apply { mkdirs() }

            val request = YoutubeDLRequest(job.url).apply {
                addOption("--no-playlist")
                addOption("--restrict-filenames")
                addOption("--no-mtime")
                addOption("-o", "${saveDir.absolutePath}/%(title).90s [${job.id}].%(ext)s")
                YouTubeHelper.applyFormatOptions(this, job.qualityId)
            }

            DownloadStore.update(job.id) {
                it.copy(status = DownloadStatus.DOWNLOADING, statusLine = "Connecting…")
            }

            YoutubeDL.getInstance().execute(request, job.id) { progress, etaInSeconds, line ->
                if (cancelledIds.contains(job.id)) return@execute
                val clamped = progress.coerceIn(0f, 100f)
                val status = if (clamped >= 99.5f || line.contains("Merger", ignoreCase = true) ||
                    line.contains("ExtractAudio", ignoreCase = true)
                ) {
                    DownloadStatus.PROCESSING
                } else {
                    DownloadStatus.DOWNLOADING
                }
                val summary = if (status == DownloadStatus.PROCESSING) {
                    "Finalizing file…"
                } else {
                    val etaPart = if (etaInSeconds > 0) " · ${etaInSeconds}s left" else ""
                    "${clamped.toInt()}%$etaPart"
                }

                DownloadStore.update(job.id) {
                    it.copy(
                        status = status,
                        progress = clamped,
                        etaSeconds = etaInSeconds,
                        statusLine = summary
                    )
                }
                notifManager.notify(
                    notificationIdFor(job.id),
                    buildProgressNotification(job, clamped.toInt(), summary)
                )
            }

            if (cancelledIds.contains(job.id)) {
                cleanupPartialFiles(saveDir, job.id)
                return
            }

            val savedFile = saveDir.listFiles()
                ?.filter { it.isFile && it.name.contains("[${job.id}]") && !it.name.endsWith(".part") }
                ?.maxByOrNull { it.lastModified() }

            if (savedFile != null) {
                // Immediately index into Android Gallery / Music / Files app!
                MediaScannerConnection.scanFile(
                    applicationContext,
                    arrayOf(savedFile.absolutePath),
                    null,
                    null
                )
            }

            DownloadStore.update(job.id) {
                it.copy(
                    status = DownloadStatus.COMPLETED,
                    progress = 100f,
                    etaSeconds = 0L,
                    statusLine = "Saved to Downloads/TubeSaver",
                    savedFilePath = savedFile?.absolutePath,
                    error = null
                )
            }
            notifManager.notify(
                notificationIdFor(job.id),
                buildCompletedNotification(job, savedFile?.name)
            )
        } catch (t: Throwable) {
            if (cancelledIds.contains(job.id)) {
                return
            }
            val friendly = YouTubeHelper.friendlyError(t)
            DownloadStore.update(job.id) {
                it.copy(
                    status = DownloadStatus.FAILED,
                    statusLine = "Failed",
                    error = friendly
                )
            }
            notifManager.notify(
                notificationIdFor(job.id),
                buildFailedNotification(job, friendly)
            )
        } finally {
            cancelledIds.remove(job.id)
            stopIfIdle()
        }
    }

    private fun cleanupPartialFiles(dir: File, jobId: String) {
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.contains("[$jobId]")) {
                file.delete()
            }
        }
    }

    private fun stopIfIdle() {
        if (DownloadStore.activeCount() == 0) {
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
        }
    }

    private fun notificationIdFor(jobId: String): Int =
        1000 + (jobId.hashCode() and 0x7FFF)

    private fun openAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun cancelPendingIntent(jobId: String): PendingIntent {
        val intent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_CANCEL
            putExtra(EXTRA_JOB_ID, jobId)
        }
        return PendingIntent.getService(
            this,
            notificationIdFor(jobId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildProgressNotification(
        job: DownloadJob,
        percent: Int,
        contentText: String
    ): Notification {
        return NotificationCompat.Builder(this, TubeSaverApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(job.title)
            .setContentText(contentText)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, percent, percent <= 0)
            .setContentIntent(openAppPendingIntent())
            .addAction(0, "Cancel", cancelPendingIntent(job.id))
            .build()
    }

    private fun buildCompletedNotification(job: DownloadJob, fileName: String?): Notification {
        return NotificationCompat.Builder(this, TubeSaverApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Saved: ${job.title}")
            .setContentText(fileName ?: "Saved to Downloads/TubeSaver")
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent())
            .build()
    }

    private fun buildFailedNotification(job: DownloadJob, error: String): Notification {
        return NotificationCompat.Builder(this, TubeSaverApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Download failed")
            .setContentText(error)
            .setStyle(NotificationCompat.BigTextStyle().bigText(error))
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent())
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_ENQUEUE = "com.tubesaver.app.action.ENQUEUE"
        const val ACTION_CANCEL = "com.tubesaver.app.action.CANCEL"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_QUALITY_ID = "extra_quality_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_CHANNEL = "extra_channel"
        const val EXTRA_THUMB = "extra_thumb"
        const val EXTRA_JOB_ID = "extra_job_id"

        fun enqueue(context: Context, metadata: VideoMetadata, qualityId: String) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_ENQUEUE
                putExtra(EXTRA_URL, metadata.url)
                putExtra(EXTRA_QUALITY_ID, qualityId)
                putExtra(EXTRA_TITLE, metadata.title)
                putExtra(EXTRA_CHANNEL, metadata.channel)
                putExtra(EXTRA_THUMB, metadata.thumbnailUrl)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancel(context: Context, jobId: String) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_JOB_ID, jobId)
            }
            context.startService(intent)
        }
    }
}
