package com.tubesaver.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

object DownloadStore {

    private val _jobs = MutableStateFlow<List<DownloadJob>>(emptyList())
    val jobs: StateFlow<List<DownloadJob>> = _jobs.asStateFlow()

    fun enqueue(
        url: String,
        title: String,
        channel: String,
        thumbnailUrl: String,
        qualityId: String
    ): DownloadJob {
        val job = DownloadJob(
            id = "ts_" + UUID.randomUUID().toString().replace("-", "").take(10),
            url = url,
            title = title.ifBlank { "Preparing download…" },
            channel = channel,
            thumbnailUrl = thumbnailUrl,
            qualityId = qualityId,
            qualityLabel = YouTubeHelper.formatLabel(qualityId),
            status = DownloadStatus.QUEUED,
            statusLine = "Starting…"
        )
        _jobs.update { current -> listOf(job) + current.take(49) }
        return job
    }

    fun update(jobId: String, transform: (DownloadJob) -> DownloadJob) {
        _jobs.update { list ->
            list.map { item -> if (item.id == jobId) transform(item) else item }
        }
    }

    fun remove(jobId: String) {
        _jobs.update { list -> list.filterNot { it.id == jobId } }
    }

    fun activeCount(): Int =
        _jobs.value.count {
            it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.PROCESSING
        }
}
