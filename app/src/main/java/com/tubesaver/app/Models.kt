package com.tubesaver.app

enum class FormatKind { VIDEO, AUDIO }

enum class QualityTier(val label: String) {
    HIGH("High Quality"),
    STANDARD("Standard"),
    BASIC("Basic")
}

data class QualityOption(
    val id: String,
    val kind: FormatKind,
    val tier: QualityTier,
    val title: String,
    val badge: String,
    val description: String,
    val ext: String,
    val estimatedBytes: Long = 0L,
    val recommended: Boolean = false
)

data class VideoMetadata(
    val url: String,
    val title: String,
    val channel: String,
    val durationSec: Long,
    val viewCount: Long,
    val thumbnailUrl: String,
    val isLive: Boolean,
    val options: List<QualityOption>,
    val isPreviewLoading: Boolean = false
)

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PROCESSING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class DownloadJob(
    val id: String,
    val url: String,
    val title: String,
    val channel: String,
    val thumbnailUrl: String,
    val qualityId: String,
    val qualityLabel: String,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progress: Float = 0f,
    val etaSeconds: Long = -1L,
    val statusLine: String = "Queued…",
    val savedFilePath: String? = null,
    val savedContentUri: String? = null,
    val savedMimeType: String? = null,
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
