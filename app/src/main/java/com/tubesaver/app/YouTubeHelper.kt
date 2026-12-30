package com.tubesaver.app

import android.net.Uri
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONObject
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

    private val PRESET_HEIGHTS = listOf(2160, 1440, 1080, 720, 480, 360)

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

    fun fetchVideoMetadata(url: String): VideoMetadata {
        val request = YoutubeDLRequest(url).apply {
            addOption("--dump-single-json")
            addOption("--no-download")
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--socket-timeout", "20")
        }
        val response = YoutubeDL.getInstance().execute(request)
        val raw = response.out.trim()
        if (raw.isEmpty()) {
            throw IllegalStateException("Could not read video details. Please try again.")
        }

        val root = JSONObject(raw)
        val info = if (root.optString("_type") == "playlist") {
            val entries = root.optJSONArray("entries")
            if (entries == null || entries.length() == 0) {
                throw IllegalStateException("No downloadable video found in this link.")
            }
            entries.getJSONObject(0)
        } else {
            root
        }

        val title = info.optString("title", "Untitled Video")
        val channel = info.optString("uploader")
            .ifBlank { info.optString("channel") }
            .ifBlank { "YouTube" }
        val durationSec = info.optLong("duration", 0L)
        val viewCount = info.optLong("view_count", 0L)
        val thumbnailUrl = info.optString("thumbnail", "")
        val isLive = info.optBoolean("is_live", false)
        val pageUrl = info.optString("webpage_url").ifBlank { url }

        val options = buildQualityOptions(info, durationSec)

        return VideoMetadata(
            url = pageUrl,
            title = title,
            channel = channel,
            durationSec = durationSec,
            viewCount = viewCount,
            thumbnailUrl = thumbnailUrl,
            isLive = isLive,
            options = options
        )
    }

    private fun buildQualityOptions(info: JSONObject, durationSec: Long): List<QualityOption> {
        val formatsArr = info.optJSONArray("formats")
        val availableHeights = mutableSetOf<Int>()
        val bestVideoByHeight = mutableMapOf<Int, Long>()
        val bestVideoHasAudio = mutableMapOf<Int, Boolean>()
        var bestAudioBytes = 0L

        if (formatsArr != null) {
            for (i in 0 until formatsArr.length()) {
                val f = formatsArr.optJSONObject(i) ?: continue
                val vcodec = f.optString("vcodec", "none")
                val acodec = f.optString("acodec", "none")
                val size = maxOf(
                    f.optLong("filesize", 0L),
                    f.optLong("filesize_approx", 0L)
                )
                if (vcodec == "none" && acodec != "none") {
                    if (size > bestAudioBytes) bestAudioBytes = size
                } else if (vcodec != "none") {
                    val h = f.optInt("height", 0)
                    if (h > 0) {
                        availableHeights.add(h)
                        val cur = bestVideoByHeight[h] ?: 0L
                        if (size >= cur) {
                            bestVideoByHeight[h] = size
                            bestVideoHasAudio[h] = acodec != "none"
                        }
                    }
                }
            }
        }

        val options = mutableListOf<QualityOption>()
        val maxHeight = availableHeights.maxOrNull() ?: 0

        val heightSpecs = mapOf(
            2160 to Triple("Best · 4K Ultra HD", QualityTier.HIGH, "Sharpest possible quality"),
            1440 to Triple("High · 2K QHD", QualityTier.HIGH, "Crisp detail, larger file"),
            1080 to Triple("High · Full HD", QualityTier.HIGH, "Best balance for crisp video"),
            720 to Triple("Standard · HD", QualityTier.STANDARD, "Good clarity, medium size"),
            480 to Triple("Basic · SD", QualityTier.BASIC, "Smaller file, saves data"),
            360 to Triple("Basic · Lite", QualityTier.BASIC, "Smallest file, fastest download")
        )

        val chosenHeights = PRESET_HEIGHTS.filter { target -> availableHeights.any { it >= target } }
        for (h in chosenHeights) {
            val matchHeight = if (bestVideoByHeight.containsKey(h)) h
            else availableHeights.filter { it <= h }.maxOrNull() ?: h
            val vBytes = bestVideoByHeight[matchHeight] ?: 0L
            val hasAudio = bestVideoHasAudio[matchHeight] ?: false
            val est = when {
                vBytes <= 0L -> 0L
                hasAudio -> vBytes
                else -> vBytes + bestAudioBytes
            }
            val (title, tier, desc) = heightSpecs[h]
                ?: Triple("${h}p MP4", QualityTier.STANDARD, "MP4 video stream")
            options.add(
                QualityOption(
                    id = h.toString(),
                    kind = FormatKind.VIDEO,
                    tier = tier,
                    title = title,
                    badge = "${h}p",
                    description = desc,
                    ext = "MP4",
                    estimatedBytes = est,
                    recommended = h == 1080 || (h == 720 && maxHeight == 720)
                )
            )
        }

        if (options.isEmpty()) {
            options.add(
                QualityOption(
                    id = "best",
                    kind = FormatKind.VIDEO,
                    tier = QualityTier.HIGH,
                    title = "Best Available",
                    badge = "AUTO",
                    description = "Automatic highest MP4 quality",
                    ext = "MP4",
                    recommended = true
                )
            )
        } else if (options.none { it.recommended }) {
            options[0] = options[0].copy(recommended = true)
        }

        fun mp3Estimate(kbps: Int): Long =
            if (durationSec > 0L) durationSec * kbps * 1000L / 8L else 0L

        options.add(
            QualityOption(
                id = "audio_mp3_320",
                kind = FormatKind.AUDIO,
                tier = QualityTier.HIGH,
                title = "High Quality MP3",
                badge = "320 kbps",
                description = "Best sound clarity",
                ext = "MP3",
                estimatedBytes = mp3Estimate(320)
            )
        )
        options.add(
            QualityOption(
                id = "audio_mp3_192",
                kind = FormatKind.AUDIO,
                tier = QualityTier.STANDARD,
                title = "Standard MP3",
                badge = "192 kbps",
                description = "Balanced size & crisp audio",
                ext = "MP3",
                estimatedBytes = mp3Estimate(192),
                recommended = true
            )
        )
        options.add(
            QualityOption(
                id = "audio_mp3_128",
                kind = FormatKind.AUDIO,
                tier = QualityTier.BASIC,
                title = "Basic MP3",
                badge = "128 kbps",
                description = "Small file, fast download",
                ext = "MP3",
                estimatedBytes = mp3Estimate(128)
            )
        )
        options.add(
            QualityOption(
                id = "audio_m4a",
                kind = FormatKind.AUDIO,
                tier = QualityTier.STANDARD,
                title = "Original M4A",
                badge = "ORIG",
                description = "Direct audio without re-encoding",
                ext = "M4A",
                estimatedBytes = bestAudioBytes
            )
        )

        return options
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
                request.addOption(
                    "-f",
                    "bestvideo[height<=$qualityId][ext=mp4]+bestaudio[ext=m4a]/" +
                        "bestvideo[height<=$qualityId]+bestaudio/" +
                        "best[height<=$qualityId][ext=mp4]/best[height<=$qualityId]/best"
                )
                request.addOption("--merge-output-format", "mp4")
            }
            else -> {
                request.addOption("-f", "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best")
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
            "not available in your country" in low ->
                "This video is not available in your region."
            "unavailable" in low || "removed" in low ->
                "This video is unavailable or has been removed."
            "is live" in low || "live event" in low ->
                "Active live streams cannot be downloaded while live."
            "timed out" in low || "network" in low || "unable to resolve" in low ->
                "Network error. Please check your internet connection."
            else -> msg.replace(Regex("""\x1B\[[0-9;]*m"""), "").take(200)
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

    fun formatViews(count: Long): String {
        if (count <= 0L) return ""
        return when {
            count >= 1_000_000_000L -> String.format(Locale.US, "%.1fB views", count / 1e9)
            count >= 1_000_000L -> String.format(Locale.US, "%.1fM views", count / 1e6)
            count >= 1_000L -> String.format(Locale.US, "%.1fK views", count / 1e3)
            else -> "$count views"
        }
    }
}
