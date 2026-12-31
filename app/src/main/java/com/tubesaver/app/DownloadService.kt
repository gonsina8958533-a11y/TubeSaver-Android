package com.tubesaver.app

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.MediaStore
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.core.app.NotificationCompat
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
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
        // Always download inside app private cache first (fixes Android 10-15 Scoped Storage errors!).
        val workDir = File(cacheDir, "ts_work/${job.id}").apply { mkdirs() }

        try {
            if (!TubeSaverApp.ensureEngineReady(applicationContext)) {
                throw IllegalStateException(
                    TubeSaverApp.engineError.value ?: "Download engine failed to initialize."
                )
            }

            DownloadStore.update(job.id) {
                it.copy(status = DownloadStatus.DOWNLOADING, statusLine = "Starting download…")
            }

            val request = YoutubeDLRequest(job.url).apply {
                addOption("--no-playlist")
                addOption("--no-warnings")
                addOption("--no-mtime")
                addOption("--retries", "5")
                addOption("--fragment-retries", "5")
                addOption("--concurrent-fragments", "4")
                addOption("--socket-timeout", "25")
                addOption("-o", "${workDir.absolutePath}/%(title).80s.%(ext)s")
                YouTubeHelper.applyFormatOptions(this, job.qualityId)
            }

            val response = YoutubeDL.getInstance().execute(request, job.id) { progress, etaInSeconds, line ->
                if (cancelledIds.contains(job.id)) return@execute
                val clamped = progress.coerceIn(0f, 100f)
                val status = if (clamped >= 99.5f ||
                    line.contains("Merger", ignoreCase = true) ||
                    line.contains("ExtractAudio", ignoreCase = true) ||
                    line.contains("Fixup", ignoreCase = true)
                ) {
                    DownloadStatus.PROCESSING
                } else {
                    DownloadStatus.DOWNLOADING
                }
                val summary = if (status == DownloadStatus.PROCESSING) {
                    "Saving to Gallery/Music…"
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
                return
            }

            val downloadedFile = workDir.listFiles()
                ?.filter {
                    it.isFile &&
                        !it.name.endsWith(".part") &&
                        !it.name.endsWith(".ytdl") &&
                        !it.name.endsWith(".temp") &&
                        it.length() > 0L
                }
                ?.maxByOrNull { it.lastModified() }
                ?: throw IllegalStateException(
                    response.err.takeIf { it.isNotBlank() }?.take(200)
                        ?: "Download finished, but output file was not found."
                )

            val isAudio = YouTubeHelper.isAudioQuality(job.qualityId)
            val saved = saveToPublicMediaStore(downloadedFile, job.title, isAudio)

            val destLabel = if (isAudio) "Saved to Music/TubeSaver" else "Saved to Gallery (Movies/TubeSaver)"

            DownloadStore.update(job.id) {
                it.copy(
                    title = if (it.title == "YouTube Video") downloadedFile.nameWithoutExtension else it.title,
                    status = DownloadStatus.COMPLETED,
                    progress = 100f,
                    etaSeconds = 0L,
                    statusLine = destLabel,
                    savedFilePath = saved.displayName,
                    savedContentUri = saved.uri?.toString(),
                    savedMimeType = saved.mimeType,
                    error = null
                )
            }
            notifManager.notify(
                notificationIdFor(job.id),
                buildCompletedNotification(job, saved, destLabel)
            )
        } catch (t: Throwable) {
            if (cancelledIds.contains(job.id)) {
                return
            }
            Log.e("DownloadService", "Download failed for ${job.url}", t)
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
            // Clean up temp files so phone storage stays spotless.
            workDir.deleteRecursively()
            stopIfIdle()
        }
    }

    private data class SavedMedia(
        val uri: Uri?,
        val displayName: String,
        val mimeType: String
    )

    private fun sanitizeFileName(raw: String, fallback: String): String {
        val cleaned = raw
            .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '.')
            .take(80)
        return cleaned.ifBlank { fallback }
    }

    private fun guessMimeType(file: File, isAudio: Boolean): String {
        val ext = file.extension.lowercase(Locale.ROOT)
        val fromMap = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        if (!fromMap.isNullOrBlank()) return fromMap
        return when {
            ext == "mp3" -> "audio/mpeg"
            ext == "m4a" -> "audio/mp4"
            ext == "mp4" -> "video/mp4"
            ext == "webm" -> if (isAudio) "audio/webm" else "video/webm"
            isAudio -> "audio/*"
            else -> "video/mp4"
        }
    }

    /**
     * Copies completed file from private cache into Android MediaStore so it shows up
     * IMMEDIATELY in Google Photos / Gallery (for videos) and Music apps (for MP3/M4A)
     * on Android 7 through Android 15+ without requiring Scoped Storage permissions!
     */
    private fun saveToPublicMediaStore(source: File, title: String, isAudio: Boolean): SavedMedia {
        val ext = source.extension.lowercase(Locale.ROOT).ifBlank { if (isAudio) "mp3" else "mp4" }
        val base = sanitizeFileName(title.takeIf { it != "YouTube Video" } ?: source.nameWithoutExtension, "TubeSaver_${System.currentTimeMillis()}")
        val displayName = "$base.$ext"
        val mimeType = guessMimeType(source, isAudio)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = contentResolver
            val collection = if (isAudio) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val relDir = if (isAudio) {
                "${Environment.DIRECTORY_MUSIC}/TubeSaver"
            } else {
                "${Environment.DIRECTORY_MOVIES}/TubeSaver"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values)
                ?: throw IllegalStateException("Could not create Gallery entry for $displayName.")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    source.inputStream().use { input -> input.copyTo(out, 256 * 1024) }
                } ?: throw IllegalStateException("Could not write file to Gallery.")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return SavedMedia(uri, displayName, mimeType)
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
        } else {
            val rootDir = Environment.getExternalStoragePublicDirectory(
                if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
            )
            val targetDir = File(rootDir, "TubeSaver").apply { mkdirs() }
            var target = File(targetDir, displayName)
            var counter = 1
            while (target.exists()) {
                target = File(targetDir, "$base ($counter).$ext")
                counter++
            }
            source.copyTo(target, overwrite = true)
            MediaScannerConnection.scanFile(
                applicationContext,
                arrayOf(target.absolutePath),
                arrayOf(mimeType),
                null
            )
            return SavedMedia(Uri.fromFile(target), target.name, mimeType)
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

    private fun openMediaPendingIntent(saved: SavedMedia): PendingIntent {
        val uri = saved.uri ?: return openAppPendingIntent()
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, saved.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return PendingIntent.getActivity(
            this,
            saved.displayName.hashCode(),
            viewIntent,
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

    private fun buildCompletedNotification(
        job: DownloadJob,
        saved: SavedMedia,
        destLabel: String
    ): Notification {
        return NotificationCompat.Builder(this, TubeSaverApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Saved: ${saved.displayName}")
            .setContentText("$destLabel · Tap to open")
            .setAutoCancel(true)
            .setContentIntent(openMediaPendingIntent(saved))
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
