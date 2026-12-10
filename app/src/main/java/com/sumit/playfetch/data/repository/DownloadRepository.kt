package com.sumit.playfetch.data.repository

import android.content.Context
import com.sumit.playfetch.data.downloader.YoutubeDlEngine
import com.sumit.playfetch.data.local.DownloadTaskDao
import com.sumit.playfetch.data.local.DownloadTaskEntity
import com.sumit.playfetch.domain.model.DownloadFormatConfig
import com.sumit.playfetch.domain.model.DownloadStatus
import com.sumit.playfetch.domain.model.DownloadTask
import com.sumit.playfetch.domain.model.VideoItem
import com.sumit.playfetch.service.DownloadForegroundService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: DownloadTaskDao,
    private val youtubeDlEngine: YoutubeDlEngine
) {
    fun observeTasks(): Flow<List<DownloadTask>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    suspend fun enqueueSingle(item: VideoItem, config: DownloadFormatConfig) {
        enqueueItems(playlistTitle = null, items = listOf(item), config = config)
    }

    suspend fun enqueueItems(
        playlistTitle: String?,
        items: List<VideoItem>,
        config: DownloadFormatConfig
    ) {
        if (items.isEmpty()) return
        val now = System.currentTimeMillis()
        val ext = config.effectiveExtension()
        // Use a shared createdAt timestamp per batch so playlistIndex ASC keeps items #1..#N in order.
        val entities = items.map { item ->
            DownloadTaskEntity(
                id = UUID.randomUUID().toString(),
                videoId = item.id,
                title = item.title,
                sourceUrl = item.url,
                thumbnailUrl = item.thumbnailUrl,
                playlistTitle = playlistTitle?.takeIf { config.saveInPlaylistSubfolder },
                playlistIndex = item.indexInPlaylist,
                mode = config.mode.name,
                resolution = config.resolution.name,
                extension = ext,
                status = DownloadStatus.QUEUED.name,
                progress = 0f,
                etaSeconds = -1L,
                statusMessage = "Queued",
                savedDisplayPath = null,
                savedUri = null,
                errorMessage = null,
                createdAt = now,
                updatedAt = now
            )
        }
        dao.upsertAll(entities)
        DownloadForegroundService.startQueue(context)
    }

    suspend fun retryTask(taskId: String) {
        dao.requeueTask(taskId, System.currentTimeMillis())
        DownloadForegroundService.startQueue(context)
    }

    suspend fun retryAllFailed() {
        dao.requeueAllFailed(System.currentTimeMillis())
        DownloadForegroundService.startQueue(context)
    }

    suspend fun cancelTask(taskId: String) {
        val current = dao.getById(taskId)
        dao.markCancelled(taskId, System.currentTimeMillis())
        youtubeDlEngine.cancelProcess(taskId)
        if (current?.status == DownloadStatus.RUNNING.name) {
            DownloadForegroundService.cancelTask(context, taskId)
        }
    }

    suspend fun deleteTask(taskId: String) {
        val current = dao.getById(taskId)
        if (current?.status == DownloadStatus.RUNNING.name) {
            dao.markCancelled(taskId, System.currentTimeMillis())
            youtubeDlEngine.cancelProcess(taskId)
            DownloadForegroundService.cancelTask(context, taskId)
        }
        dao.deleteById(taskId)
    }

    suspend fun clearCompletedAndCancelled() {
        dao.clearCompletedAndCancelled()
    }
}
