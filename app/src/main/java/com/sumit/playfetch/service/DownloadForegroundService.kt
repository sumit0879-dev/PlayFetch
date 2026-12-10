package com.sumit.playfetch.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.sumit.playfetch.data.downloader.MediaStorageExporter
import com.sumit.playfetch.data.downloader.YoutubeDlEngine
import com.sumit.playfetch.data.local.DownloadTaskDao
import com.sumit.playfetch.data.local.DownloadTaskEntity
import com.sumit.playfetch.data.preferences.SettingsPreferences
import com.sumit.playfetch.domain.model.AudioContainer
import com.sumit.playfetch.domain.model.DownloadFormatConfig
import com.sumit.playfetch.domain.model.DownloadMode
import com.sumit.playfetch.domain.model.DownloadStatus
import com.sumit.playfetch.domain.model.ResolutionOption
import com.sumit.playfetch.domain.model.VideoContainer
import com.yausername.youtubedl_android.YoutubeDL
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlin.coroutines.coroutineContext

@AndroidEntryPoint
class DownloadForegroundService : Service() {

    companion object {
        private const val ACTION_START_QUEUE = "com.sumit.playfetch.action.START_QUEUE"
        private const val ACTION_CANCEL_TASK = "com.sumit.playfetch.action.CANCEL_TASK"
        private const val EXTRA_TASK_ID = "extra_task_id"

        fun startQueue(context: Context) {
            val intent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_START_QUEUE
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancelTask(context: Context, taskId: String) {
            val intent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_CANCEL_TASK
                putExtra(EXTRA_TASK_ID, taskId)
            }
            runCatching { context.startService(intent) }
        }
    }

    @Inject lateinit var dao: DownloadTaskDao
    @Inject lateinit var settingsPreferences: SettingsPreferences
    @Inject lateinit var youtubeDlEngine: YoutubeDlEngine
    @Inject lateinit var mediaStorageExporter: MediaStorageExporter
    @Inject lateinit var notificationHelper: DownloadNotificationHelper

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queuePickMutex = Mutex()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private var orchestratorJob: Job? = null

    private val sessionCompletedCount = AtomicInteger(0)
    private val sessionFailedCount = AtomicInteger(0)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val alreadyRunning = orchestratorJob?.isActive == true

        if (action == ACTION_CANCEL_TASK) {
            val taskId = intent.getStringExtra(EXTRA_TASK_ID)
            if (!taskId.isNullOrBlank()) {
                activeJobs[taskId]?.cancel()
                youtubeDlEngine.cancelProcess(taskId)
            }
            if (!alreadyRunning && activeJobs.isEmpty()) {
                stopSelf()
            }
            return START_NOT_STICKY
        }

        if (!alreadyRunning) {
            val initialNotification = notificationHelper.buildOngoingNotification(
                title = "PlayFetch Queue",
                subtitle = "Preparing downloads...",
                progress = 0,
                indeterminate = true
            )
            val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }
            ServiceCompat.startForeground(
                this,
                DownloadNotificationHelper.ONGOING_NOTIFICATION_ID,
                initialNotification,
                serviceType
            )
        }

        ensureQueueLoopRunning()
        return START_NOT_STICKY
    }

    private fun ensureQueueLoopRunning() {
        if (orchestratorJob?.isActive == true) return
        sessionCompletedCount.set(0)
        sessionFailedCount.set(0)

        orchestratorJob = serviceScope.launch {
            dao.resetRunningToQueued(System.currentTimeMillis())

            try {
                while (true) {
                    val settings = settingsPreferences.settingsFlow.first()
                    val queued = dao.getQueuedTasks()
                    val activeCount = activeJobs.size

                    if (queued.isEmpty() && activeCount == 0) {
                        delay(250L)
                        if (dao.getQueuedTasks().isEmpty() && activeJobs.isEmpty()) {
                            break
                        }
                        continue
                    }

                    if (settings.wifiOnly && !isUnmeteredOrWifiConnected()) {
                        if (activeCount == 0) {
                            notificationHelper.updateOngoingNotification(
                                title = "PlayFetch Paused",
                                subtitle = "Waiting for Wi-Fi (${queued.size} queued)",
                                progress = 0,
                                indeterminate = true
                            )
                        }
                        delay(3000L)
                        continue
                    }

                    val targetWorkers = settings.maxConcurrentDownloads.coerceIn(1, 3)
                    val availableSlots = (targetWorkers - activeJobs.size).coerceAtLeast(0)

                    repeat(availableSlots) {
                        val next = pickNextQueuedTask() ?: return@repeat
                        val job = serviceScope.launch {
                            try {
                                processSingleTask(next)
                            } finally {
                                activeJobs.remove(next.id)
                            }
                        }
                        activeJobs[next.id] = job
                    }

                    delay(400L)
                }
            } finally {
                val completed = sessionCompletedCount.get()
                val failed = sessionFailedCount.get()
                if (completed > 0 || failed > 0) {
                    notificationHelper.postCompletionSummary(completed, failed)
                }
                ServiceCompat.stopForeground(
                    this@DownloadForegroundService,
                    ServiceCompat.STOP_FOREGROUND_REMOVE
                )
                stopSelf()
            }
        }
    }

    private suspend fun pickNextQueuedTask(): DownloadTaskEntity? = queuePickMutex.withLock {
        val next = dao.getQueuedTasks().firstOrNull() ?: return@withLock null
        dao.markRunning(
            id = next.id,
            statusMessage = "Starting download...",
            updatedAt = System.currentTimeMillis()
        )
        next
    }

    private suspend fun processSingleTask(entity: DownloadTaskEntity) {
        val config = buildConfigFromEntity(entity)
        val dbWriteMutex = Mutex()
        var lastNotificationUpdate = 0L
        var lastDbUpdate = 0L

        try {
            updateNotificationForProgress(entity.title, 0f, -1L, indeterminate = true)

            val staged = youtubeDlEngine.downloadToStaging(
                taskId = entity.id,
                sourceUrl = entity.sourceUrl,
                title = entity.title,
                playlistIndex = entity.playlistIndex,
                config = config
            ) { progress, etaSeconds, line ->
                val now = System.currentTimeMillis()
                if (now - lastDbUpdate >= 350L || progress >= 99.5f) {
                    lastDbUpdate = now
                    val statusMsg = line.takeIf { it.isNotBlank() }?.take(80)
                        ?: "Downloading ${progress.toInt()}%"
                    serviceScope.launch {
                        dbWriteMutex.withLock {
                            dao.updateProgress(
                                id = entity.id,
                                progress = progress,
                                etaSeconds = etaSeconds,
                                statusMessage = statusMsg,
                                updatedAt = now
                            )
                        }
                    }
                }
                if (now - lastNotificationUpdate >= 600L) {
                    lastNotificationUpdate = now
                    updateNotificationForProgress(entity.title, progress, etaSeconds, progress <= 0f)
                }
            }

            val currentSettings = settingsPreferences.settingsFlow.first()
            val currentEntity = dao.getById(entity.id)
            if (currentEntity == null || currentEntity.status == DownloadStatus.CANCELLED.name) {
                youtubeDlEngine.cleanupStaging(entity.id)
                return
            }

            dbWriteMutex.withLock {
                dao.updateProgress(
                    id = entity.id,
                    progress = 99f,
                    etaSeconds = 0L,
                    statusMessage = "Saving to folder...",
                    updatedAt = System.currentTimeMillis()
                )
            }

            val exported = mediaStorageExporter.exportStagedFile(
                stagedFile = staged.file,
                desiredFileName = staged.desiredFileName,
                treeUriString = currentSettings.treeUriString,
                folderDisplayName = currentSettings.folderDisplayName,
                playlistSubfolder = entity.playlistTitle
            )

            youtubeDlEngine.cleanupStaging(entity.id)
            dao.markCompleted(
                id = entity.id,
                savedDisplayPath = exported.displayPath,
                savedUri = exported.uriString,
                updatedAt = System.currentTimeMillis()
            )
            sessionCompletedCount.incrementAndGet()
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                youtubeDlEngine.cancelProcess(entity.id)
                dao.markCancelled(entity.id, System.currentTimeMillis())
            }
            throw ce
        } catch (_: YoutubeDL.CanceledException) {
            withContext(NonCancellable) {
                youtubeDlEngine.cleanupStaging(entity.id)
                dao.markCancelled(entity.id, System.currentTimeMillis())
            }
        } catch (t: Throwable) {
            youtubeDlEngine.cleanupStaging(entity.id)
            val latest = dao.getById(entity.id)
            if (latest == null || latest.status == DownloadStatus.CANCELLED.name) {
                return
            }
            val msg = t.message?.takeIf { it.isNotBlank() } ?: "Download failed"
            dao.markFailed(entity.id, msg.take(300), System.currentTimeMillis())
            sessionFailedCount.incrementAndGet()
        }
    }

    private fun updateNotificationForProgress(
        title: String,
        progress: Float,
        etaSeconds: Long,
        indeterminate: Boolean
    ) {
        val activeTotal = activeJobs.size.coerceAtLeast(1)
        val notifTitle = if (activeTotal > 1) {
            "Downloading $activeTotal items • $title"
        } else {
            title
        }
        val etaText = if (etaSeconds > 0) " • ${etaSeconds}s left" else ""
        notificationHelper.updateOngoingNotification(
            title = notifTitle,
            subtitle = "${progress.toInt()}%$etaText",
            progress = progress.toInt(),
            indeterminate = indeterminate
        )
    }

    private fun buildConfigFromEntity(entity: DownloadTaskEntity): DownloadFormatConfig {
        val mode = runCatching { DownloadMode.valueOf(entity.mode) }
            .getOrDefault(DownloadMode.VIDEO_AUDIO)
        val resolution = runCatching { ResolutionOption.valueOf(entity.resolution) }
            .getOrDefault(ResolutionOption.P1080)
        val videoContainer = VideoContainer.entries
            .firstOrNull { it.ext.equals(entity.extension, ignoreCase = true) }
            ?: VideoContainer.MP4
        val audioContainer = AudioContainer.entries
            .firstOrNull { it.ext.equals(entity.extension, ignoreCase = true) }
            ?: AudioContainer.MP3

        return DownloadFormatConfig(
            mode = mode,
            resolution = resolution,
            videoContainer = videoContainer,
            audioContainer = audioContainer,
            saveInPlaylistSubfolder = !entity.playlistTitle.isNullOrBlank()
        )
    }

    private fun isUnmeteredOrWifiConnected(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
