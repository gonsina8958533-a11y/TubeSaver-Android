package com.tubesaver.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TubeSaverApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        warmUpInBackground()
    }

    private fun warmUpInBackground() {
        appScope.launch {
            val ok = ensureEngineReady(this@TubeSaverApp)
            if (ok) {
                autoUpdateYtDlpIfDue(this@TubeSaverApp)
            }
        }
    }

    fun retryInit() {
        if (!_engineReady.value) {
            warmUpInBackground()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_DOWNLOADS,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_DOWNLOADS = "tubesaver_downloads"
        private const val PREFS_NAME = "tubesaver_prefs"
        private const val KEY_LAST_YTDLP_UPDATE = "last_ytdlp_update_ms"
        private const val UPDATE_INTERVAL_MS = 24L * 60L * 60L * 1000L

        private val initLock = Any()
        @Volatile
        private var initialized = false

        private val _engineReady = MutableStateFlow(false)
        val engineReady: StateFlow<Boolean> = _engineReady.asStateFlow()

        private val _engineError = MutableStateFlow<String?>(null)
        val engineError: StateFlow<String?> = _engineError.asStateFlow()

        /** Thread-safe one-time engine initialization shared by App and Service. */
        fun ensureEngineReady(context: Context): Boolean {
            if (initialized) return true
            synchronized(initLock) {
                if (initialized) return true
                return try {
                    val appCtx = context.applicationContext
                    YoutubeDL.getInstance().init(appCtx)
                    FFmpeg.getInstance().init(appCtx)
                    initialized = true
                    _engineReady.value = true
                    _engineError.value = null
                    true
                } catch (t: Throwable) {
                    Log.e("TubeSaverApp", "Engine init failed", t)
                    _engineReady.value = false
                    _engineError.value = t.message ?: "Failed to initialize download engine."
                    false
                }
            }
        }

        /** Quietly keeps yt-dlp fresh once per day without delaying the UI. */
        fun autoUpdateYtDlpIfDue(context: Context) {
            try {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val last = prefs.getLong(KEY_LAST_YTDLP_UPDATE, 0L)
                val now = System.currentTimeMillis()
                if (now - last < UPDATE_INTERVAL_MS) return
                YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext)
                prefs.edit().putLong(KEY_LAST_YTDLP_UPDATE, now).apply()
            } catch (t: Throwable) {
                Log.w("TubeSaverApp", "Auto-update skipped: ${t.message}")
            }
        }
    }
}
