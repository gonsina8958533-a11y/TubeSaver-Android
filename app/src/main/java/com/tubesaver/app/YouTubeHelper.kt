package com.tubesaver.app

import android.net.Uri
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

object YouTubeHelper {

    private val ALLOWED_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtu.be",
        "www.youtu.be"
    )

    private val URL_REGEX = Regex(
        """https?://(?:www\.|m\.|music\.)?(?:youtube\.com|youtu\.be)/[^\s"'<>]+""",
        RegexOption.IGNORE_CASE
    )

    private val VIDEO_ID_REGEX = Regex(
        """(?:v=|youtu\.be/|/shorts/|/embed/|/live/)([A-Za-z0-9_-]{11})"""
    )

    fun extractYouTubeUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val candidate = URL_REGEX.find(rawText)?.value ?: rawText.trim()
        return validateYouTubeUrl(candidate)
    }

    fun validateYouTubeUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > 2048) return null
        val uri = Uri.parse(trimmed)
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        return if (host in ALLOWED_HOSTS) trimmed else null
    }

    fun extractVideoId(url: String): String? =
        VIDEO_ID_REGEX.find(url)?.groupValues?.getOrNull(1)

    fun defaultThumbnail(url: String): String {
        val id = extractVideoId(url) ?: return ""
        return "https://i.ytimg.com/vi/$id/hqdefault.jpg"
    }

    /** Instant quality presets shown in 0ms without booting Python/yt-dlp! */
    fun defaultQualityOptions(): List<QualityOption> = listOf(
        QualityOption(
            id = "2160",
            kind = FormatKind.VIDEO,
            tier = QualityTier.HIGH,
            title = "Best · 4K Ultra HD",
            badge = "2160p",
            description = "Highest quality available (auto-falls back if lower)",
            ext = "MP4"
        ),
        QualityOption(
            id = "1080",
            kind = FormatKind.VIDEO,
            tier = QualityTier.HIGH,
            title = "High · Full HD",
            badge = "1080p",
            description = "Crisp & clear — recommended",
            ext = "MP4",
            recommended = true
        ),
        QualityOption(
            id = "720",
            kind = FormatKind.VIDEO,
            tier = QualityTier.STANDARD,
            title = "Standard · HD",
            badge = "720p",
            description = "Balanced clarity & file size",
            ext = "MP4"
        ),
        QualityOption(
            id = "480",
            kind = FormatKind.VIDEO,
            tier = QualityTier.BASIC,
            title = "Basic · SD",
            badge = "480p",
            description = "Smaller file, saves mobile data",
            ext = "MP4"
        ),
        QualityOption(
            id = "360",
            kind = FormatKind.VIDEO,
            tier = QualityTier.BASIC,
            title = "Basic · Lite",
            badge = "360p",
            description = "Smallest file, fastest download",
            ext = "MP4"
        ),
        QualityOption(
            id = "audio_mp3_320",
            kind = FormatKind.AUDIO,
            tier = QualityTier.HIGH,
            title = "High Quality MP3",
            badge = "320 kbps",
            description = "Best sound clarity",
            ext = "MP3"
        ),
        QualityOption(
            id = "audio_mp3_192",
            kind = FormatKind.AUDIO,
            tier = QualityTier.STANDARD,
            title = "Standard MP3",
            badge = "192 kbps",
            description = "Balanced size & crisp audio",
            ext = "MP3",
            recommended = true
        ),
        QualityOption(
            id = "audio_mp3_128",
            kind = FormatKind.AUDIO,
            tier = QualityTier.BASIC,
            title = "Basic MP3",
            badge = "128 kbps",
            description = "Small file, fast download",
            ext = "MP3"
        ),
        QualityOption(
            id = "audio_m4a",
            kind = FormatKind.AUDIO,
            tier = QualityTier.STANDARD,
            title = "Original M4A",
            badge = "ORIG",
            description = "Fastest — direct audio without converting",
            ext = "M4A"
        )
    )

    /** Instant placeholder metadata so Share sheet opens immediately in <100ms. */
    fun instantMetadata(url: String, hintTitle: String? = null): VideoMetadata {
        return VideoMetadata(
            url = url,
            title = hintTitle?.takeIf { it.isNotBlank() && !it.startsWith("http") }
                ?: "YouTube Video",
            channel = "YouTube",
            durationSec = 0L,
            viewCount = 0L,
            thumbnailUrl = defaultThumbnail(url),
            isLive = false,
            options = defaultQualityOptions(),
            isPreviewLoading = true
        )
    }

    /**
     * Ultra-fast (~200-400ms) title, channel & thumbnail lookup using YouTube's
     * public oEmbed endpoint — avoids booting Python just to show the Share sheet!
     */
    fun fetchQuickPreview(url: String): VideoMetadata {
        val encoded = URLEncoder.encode(url, "UTF-8")
        val endpoint = "https://www.youtube.com/oembed?url=$encoded&format=json"
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode in 200..299) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                VideoMetadata(
                    url = url,
                    title = json.optString("title").ifBlank { "YouTube Video" },
                    channel = json.optString("author_name").ifBlank { "YouTube" },
                    durationSec = 0L,
                    viewCount = 0L,
                    thumbnailUrl = json.optString("thumbnail_url").ifBlank { defaultThumbnail(url) },
                    isLive = false,
                    options = defaultQualityOptions(),
                    isPreviewLoading = false
                )
            } else {
                instantMetadata(url).copy(isPreviewLoading = false)
            }
        } catch (_: Throwable) {
            instantMetadata(url).copy(isPreviewLoading = false)
        } finally {
            conn?.disconnect()
        }
    }

    fun formatLabel(qualityId: String): String = when (qualityId) {
        "2160" -> "4K 2160p MP4 (Best)"
        "1440" -> "2K 1440p MP4 (High)"
        "1080" -> "1080p Full HD MP4 (High)"
        "720" -> "720p HD MP4 (Standard)"
        "480" -> "480p SD MP4 (Basic)"
        "360" -> "360p MP4 (Basic)"
        "audio_mp3_320" -> "MP3 320 kbps (High)"
        "audio_mp3_192" -> "MP3 192 kbps (Standard)"
        "audio_mp3_128" -> "MP3 128 kbps (Basic)"
        "audio_m4a" -> "M4A Original Audio"
        else -> "Best Available MP4"
    }

    fun isAudioQuality(qualityId: String): Boolean =
        qualityId.startsWith("audio_")

    fun applyFormatOptions(request: YoutubeDLRequest, qualityId: String) {
        when (qualityId) {
            "audio_mp3_320" -> {
                request.addOption("-f", "bestaudio/best")
                request.addOption("-x")
                request.addOption("--audio-format", "mp3")
                request.addOption("--audio-quality", "320K")
            }
            "audio_mp3_192" -> {
                request.addOption("-f", "bestaudio/best")
                request.addOption("-x")
                request.addOption("--audio-format", "mp3")
                request.addOption("--audio-quality", "192K")
            }
            "audio_mp3_128" -> {
                request.addOption("-f", "bestaudio/best")
                request.addOption("-x")
                request.addOption("--audio-format", "mp3")
                request.addOption("--audio-quality", "128K")
            }
            "audio_m4a" -> {
                request.addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
            }
            "2160", "1440", "1080", "720", "480", "360" -> {
                // Prefer H.264/MP4 + M4A for 100% playback compatibility in Android Photos/Gallery.
                request.addOption(
                    "-f",
                    "bestvideo[height<=$qualityId][vcodec^=avc1][ext=mp4]+bestaudio[ext=m4a]/" +
                        "bestvideo[height<=$qualityId][ext=mp4]+bestaudio[ext=m4a]/" +
                        "bestvideo[height<=$qualityId]+bestaudio/" +
                        "best[height<=$qualityId][ext=mp4]/best[height<=$qualityId]/best"
                )
                request.addOption("--merge-output-format", "mp4")
            }
            else -> {
                request.addOption(
                    "-f",
                    "bestvideo[vcodec^=avc1][ext=mp4]+bestaudio[ext=m4a]/" +
                        "bestvideo[ext=mp4]+bestaudio[ext=m4a]/" +
                        "bestvideo+bestaudio/best"
                )
                request.addOption("--merge-output-format", "mp4")
            }
        }
    }

    fun friendlyError(throwable: Throwable): String {
        val msg = throwable.message ?: "Something went wrong."
        val low = msg.lowercase(Locale.ROOT)
        return when {
            "drm" in low -> "This video is DRM-protected and cannot be downloaded."
            "private video" in low -> "This video is private and cannot be downloaded."
            "members-only" in low || "join this channel" in low ->
                "This video is members-only and is not supported."
            "age-restricted" in low || "confirm your age" in low ->
                "This video is age-restricted and requires signing in."
            "sign in to confirm" in low && "bot" in low ->
                "YouTube temporarily blocked this request. Tap Update and try again."
            "not available in your country" in low ->
                "This video is not available in your region."
            "unavailable" in low || "removed" in low ->
                "This video is unavailable or has been removed."
            "is live" in low || "live event" in low ->
                "Active live streams cannot be downloaded while live."
            "permission denied" in low ->
                "Storage permission issue while saving file."
            "timed out" in low || "network" in low || "unable to resolve" in low ->
                "Network error. Please check your internet connection."
            else -> msg.replace(Regex("""\x1B\[[0-9;]*m"""), "").trim().take(200)
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        val units = arrayOf("B", "KB", "MB", "GB")
        var idx = 0
        var v = bytes.toDouble()
        while (v >= 1024.0 && idx < units.lastIndex) {
            v /= 1024.0
            idx++
        }
        return if (v >= 100 || idx == 0) {
            String.format(Locale.US, "%.0f %s", v, units[idx])
        } else {
            String.format(Locale.US, "%.1f %s", v, units[idx])
        }
    }

    fun formatDuration(seconds: Long): String {
        if (seconds <= 0L) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }
}
