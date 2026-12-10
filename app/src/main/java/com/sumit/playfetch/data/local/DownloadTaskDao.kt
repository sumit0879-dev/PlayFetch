package com.sumit.playfetch.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadTaskDao {

    @Query("SELECT * FROM download_tasks ORDER BY createdAt DESC, playlistIndex ASC")
    fun observeAll(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks WHERE status = 'QUEUED' ORDER BY createdAt ASC, playlistIndex ASC")
    suspend fun getQueuedTasks(): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DownloadTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<DownloadTaskEntity>)

    @Query(
        "UPDATE download_tasks SET status = 'RUNNING', progress = 0.0, statusMessage = :statusMessage, " +
            "errorMessage = NULL, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun markRunning(id: String, statusMessage: String, updatedAt: Long)

    @Query(
        "UPDATE download_tasks SET progress = :progress, etaSeconds = :etaSeconds, " +
            "statusMessage = :statusMessage, updatedAt = :updatedAt WHERE id = :id AND status = 'RUNNING'"
    )
    suspend fun updateProgress(
        id: String,
        progress: Float,
        etaSeconds: Long,
        statusMessage: String,
        updatedAt: Long
    )

    @Query(
        "UPDATE download_tasks SET status = 'COMPLETED', progress = 100.0, etaSeconds = 0, " +
            "statusMessage = 'Saved', savedDisplayPath = :savedDisplayPath, savedUri = :savedUri, " +
            "errorMessage = NULL, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun markCompleted(
        id: String,
        savedDisplayPath: String,
        savedUri: String,
        updatedAt: Long
    )

    @Query(
        "UPDATE download_tasks SET status = 'FAILED', errorMessage = :errorMessage, " +
            "statusMessage = 'Failed', updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun markFailed(id: String, errorMessage: String, updatedAt: Long)

    @Query(
        "UPDATE download_tasks SET status = 'CANCELLED', statusMessage = 'Cancelled', " +
            "updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun markCancelled(id: String, updatedAt: Long)

    @Query(
        "UPDATE download_tasks SET status = 'QUEUED', progress = 0.0, etaSeconds = -1, " +
            "statusMessage = 'Queued', errorMessage = NULL, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun requeueTask(id: String, updatedAt: Long)

    @Query(
        "UPDATE download_tasks SET status = 'QUEUED', progress = 0.0, etaSeconds = -1, " +
            "statusMessage = 'Queued', errorMessage = NULL, updatedAt = :updatedAt WHERE status = 'FAILED'"
    )
    suspend fun requeueAllFailed(updatedAt: Long)

    @Query(
        "UPDATE download_tasks SET status = 'QUEUED', progress = 0.0, etaSeconds = -1, " +
            "statusMessage = 'Queued', updatedAt = :updatedAt WHERE status = 'RUNNING'"
    )
    suspend fun resetRunningToQueued(updatedAt: Long)

    @Query(
        "UPDATE download_tasks SET status = 'FAILED', errorMessage = 'Interrupted before completion', " +
            "statusMessage = 'Interrupted', updatedAt = :updatedAt WHERE status = 'RUNNING'"
    )
    suspend fun markInterruptedRunningAsFailed(updatedAt: Long)

    @Query("DELETE FROM download_tasks WHERE status IN ('COMPLETED', 'CANCELLED')")
    suspend fun clearCompletedAndCancelled()

    @Query("DELETE FROM download_tasks WHERE id = :id")
    suspend fun deleteById(id: String)
}
