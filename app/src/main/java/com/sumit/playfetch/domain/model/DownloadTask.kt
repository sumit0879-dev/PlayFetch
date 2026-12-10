package com.sumit.playfetch.domain.model

enum class DownloadStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED;

    val isTerminal: Boolean
        get() = this == COMPLETED || this == FAILED || this == CANCELLED
}

data class DownloadTask(
    val id: String,
    val videoId: String,
    val title: String,
    val sourceUrl: String,
    val thumbnailUrl: String?,
    val playlistTitle: String?,
    val playlistIndex: Int?,
    val mode: DownloadMode,
    val resolution: ResolutionOption,
    val extension: String,
    val status: DownloadStatus,
    val progress: Float,
    val etaSeconds: Long,
    val statusMessage: String,
    val savedDisplayPath: String?,
    val savedUri: String?,
    val errorMessage: String?,
    val createdAt: Long,
    val updatedAt: Long
)
