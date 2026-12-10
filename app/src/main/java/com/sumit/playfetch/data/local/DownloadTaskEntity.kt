package com.sumit.playfetch.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.sumit.playfetch.domain.model.DownloadMode
import com.sumit.playfetch.domain.model.DownloadStatus
import com.sumit.playfetch.domain.model.DownloadTask
import com.sumit.playfetch.domain.model.ResolutionOption

@Entity(tableName = "download_tasks")
data class DownloadTaskEntity(
    @PrimaryKey val id: String,
    val videoId: String,
    val title: String,
    val sourceUrl: String,
    val thumbnailUrl: String?,
    val playlistTitle: String?,
    val playlistIndex: Int?,
    val mode: String,
    val resolution: String,
    val extension: String,
    val status: String,
    val progress: Float,
    val etaSeconds: Long,
    val statusMessage: String,
    val savedDisplayPath: String?,
    val savedUri: String?,
    val errorMessage: String?,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): DownloadTask = DownloadTask(
        id = id,
        videoId = videoId,
        title = title,
        sourceUrl = sourceUrl,
        thumbnailUrl = thumbnailUrl,
        playlistTitle = playlistTitle,
        playlistIndex = playlistIndex,
        mode = runCatching { DownloadMode.valueOf(mode) }.getOrDefault(DownloadMode.VIDEO_AUDIO),
        resolution = runCatching { ResolutionOption.valueOf(resolution) }.getOrDefault(ResolutionOption.P1080),
        extension = extension,
        status = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.QUEUED),
        progress = progress,
        etaSeconds = etaSeconds,
        statusMessage = statusMessage,
        savedDisplayPath = savedDisplayPath,
        savedUri = savedUri,
        errorMessage = errorMessage,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    companion object {
        fun fromDomain(task: DownloadTask): DownloadTaskEntity = DownloadTaskEntity(
            id = task.id,
            videoId = task.videoId,
            title = task.title,
            sourceUrl = task.sourceUrl,
            thumbnailUrl = task.thumbnailUrl,
            playlistTitle = task.playlistTitle,
            playlistIndex = task.playlistIndex,
            mode = task.mode.name,
            resolution = task.resolution.name,
            extension = task.extension,
            status = task.status.name,
            progress = task.progress,
            etaSeconds = task.etaSeconds,
            statusMessage = task.statusMessage,
            savedDisplayPath = task.savedDisplayPath,
            savedUri = task.savedUri,
            errorMessage = task.errorMessage,
            createdAt = task.createdAt,
            updatedAt = task.updatedAt
        )
    }
}
