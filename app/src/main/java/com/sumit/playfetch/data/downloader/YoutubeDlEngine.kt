package com.sumit.playfetch.data.downloader

import android.content.Context
import com.sumit.playfetch.data.preferences.SettingsPreferences
import com.sumit.playfetch.domain.engine.FilenameSanitizer
import com.sumit.playfetch.domain.engine.YtDlpArgumentBuilder
import com.sumit.playfetch.domain.engine.YtDlpJsonParser
import com.sumit.playfetch.domain.model.DownloadFormatConfig
import com.sumit.playfetch.domain.model.MediaInspectionResult
import com.sumit.playfetch.domain.model.SearchResultItem
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDL.UpdateChannel
import com.yausername.youtubedl_android.YoutubeDLRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class StagedDownload(
    val file: File,
    val desiredFileName: String
)

@Singleton
class YoutubeDlEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsPreferences: SettingsPreferences
) {
    private val initMutex = Mutex()
    private val updateMutex = Mutex()
    private val validTaskIdRegex = Regex("""^[a-zA-Z0-9_-]{1,64}$""")
    private val controlCharsRegex = Regex("""[\u0000-\u001F\u007F]""")
    private val autoUpdateIntervalMs = 24L * 60L * 60L * 1000L

    @Volatile
    private var initialized = false

    suspend fun ensureInitialized() {
        if (initialized) return
        initMutex.withLock {
            if (initialized) return
            withContext(Dispatchers.IO) {
                YoutubeDL.getInstance().init(context)
                FFmpeg.getInstance().init(context)
                initialized = true
            }
        }
    }

    suspend fun ensureInitializedAndFresh() {
        ensureInitialized()
        val settings = settingsPreferences.settingsFlow.first()
        val now = System.currentTimeMillis()
        if (now - settings.lastYtDlpUpdateAt >= autoUpdateIntervalMs) {
            updateMutex.withLock {
                val latestSettings = settingsPreferences.settingsFlow.first()
                if (System.currentTimeMillis() - latestSettings.lastYtDlpUpdateAt >= autoUpdateIntervalMs) {
                    runCatching {
                        YoutubeDL.getInstance().updateYoutubeDL(context, UpdateChannel.STABLE)
                        val version = runCatching { YoutubeDL.getInstance().version(context) }.getOrNull()
                        settingsPreferences.setYtDlpVersion(version, System.currentTimeMillis())
                    }
                }
            }
        }
    }

    suspend fun inspectUrl(rawUrl: String): MediaInspectionResult = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        require(YtDlpArgumentBuilder.isValidMediaUrl(url)) {
            "Please enter a valid YouTube HTTPS video or playlist link"
        }
        ensureInitializedAndFresh()

        val request = YoutubeDLRequest(url).apply {
            addOption("--flat-playlist")
            addOption("--dump-single-json")
            addOption("--no-warnings")
            addOption("--force-ipv4")
        }

        val processId = "inspect_${UUID.randomUUID()}"
        val response = YoutubeDL.getInstance().execute(request, processId, null)
        val rawJson = response.out.trim()
        if (rawJson.isBlank()) {
            throw IllegalStateException(
                response.err.ifBlank { "No metadata returned for this URL" }
            )
        }
        YtDlpJsonParser.parseInspectionJson(rawJson, fallbackUrl = url)
    }

    suspend fun search(query: String, limit: Int = 15): List<SearchResultItem> =
        withContext(Dispatchers.IO) {
            val cleaned = query
                .replace(controlCharsRegex, " ")
                .trim()
                .take(300)
            require(cleaned.isNotBlank()) { "Enter something to search" }
            ensureInitializedAndFresh()

            val boundedLimit = limit.coerceIn(1, 50)
            val request = YoutubeDLRequest("ytsearch$boundedLimit:$cleaned").apply {
                addOption("--flat-playlist")
                addOption("--dump-single-json")
                addOption("--no-warnings")
                addOption("--force-ipv4")
            }

            val processId = "search_${UUID.randomUUID()}"
            val response = YoutubeDL.getInstance().execute(request, processId, null)
            val rawJson = response.out.trim()
            if (rawJson.isBlank()) return@withContext emptyList()
            YtDlpJsonParser.parseSearchJson(rawJson)
        }

    suspend fun downloadToStaging(
        taskId: String,
        sourceUrl: String,
        title: String,
        playlistIndex: Int?,
        config: DownloadFormatConfig,
        onProgress: (progress: Float, etaSeconds: Long, statusLine: String) -> Unit
    ): StagedDownload = withContext(Dispatchers.IO) {
        require(validTaskIdRegex.matches(taskId)) { "Invalid task ID" }
        require(YtDlpArgumentBuilder.isValidMediaUrl(sourceUrl)) {
            "Invalid or unsupported download URL"
        }
        ensureInitializedAndFresh()

        val stagingDir = stagingDirFor(taskId)
        val qjsPath = resolveQuickJsPath()

        val firstError = runCatching {
            executeStagingAttempt(
                stagingDir = stagingDir,
                taskId = taskId,
                sourceUrl = sourceUrl,
                config = config,
                quickJsPath = qjsPath,
                playerClientsOverride = if (qjsPath == null) "android_vr,tv" else null,
                onProgress = onProgress
            )
        }

        val produced = firstError.getOrElse { err ->
            if (err is CancellationException || err is YoutubeDL.CanceledException) throw err
            val msg = err.message.orEmpty()
            val isAccessOrChallengeError = msg.contains("403", ignoreCase = true) ||
                msg.contains("Forbidden", ignoreCase = true) ||
                msg.contains("challenge", ignoreCase = true) ||
                msg.contains("Signature", ignoreCase = true)

            if (!isAccessOrChallengeError) throw err

            onProgress(0f, -1L, "Updating yt-dlp & retrying...")
            runCatching { updateEngine(nightly = true) }

            executeStagingAttempt(
                stagingDir = stagingDir,
                taskId = taskId,
                sourceUrl = sourceUrl,
                config = config,
                quickJsPath = qjsPath,
                playerClientsOverride = "android_vr,tv,web_embedded",
                onProgress = onProgress
            )
        }

        val safeStem = FilenameSanitizer.buildOutputStem(title, playlistIndex)
        val ext = produced.extension.ifBlank { config.effectiveExtension() }
        StagedDownload(
            file = produced,
            desiredFileName = "$safeStem.$ext"
        )
    }

    private fun executeStagingAttempt(
        stagingDir: File,
        taskId: String,
        sourceUrl: String,
        config: DownloadFormatConfig,
        quickJsPath: String?,
        playerClientsOverride: String?,
        onProgress: (progress: Float, etaSeconds: Long, statusLine: String) -> Unit
    ): File {
        if (stagingDir.exists()) {
            stagingDir.deleteRecursively()
        }
        stagingDir.mkdirs()

        // Fixed safe template inside staging so special chars or '%' never break yt-dlp.
        val outputTemplate = "${stagingDir.absolutePath}/media.%(ext)s"
        val request = YoutubeDLRequest(sourceUrl).apply {
            YtDlpArgumentBuilder.buildDownloadArgs(
                outputTemplate = outputTemplate,
                config = config,
                quickJsPath = quickJsPath,
                playerClientsOverride = playerClientsOverride,
                forceIpv4 = true
            ).forEach { (flag, value) ->
                if (value == null) addOption(flag) else addOption(flag, value)
            }
        }

        YoutubeDL.getInstance().execute(request, taskId, false) { progress, etaInSeconds, line ->
            onProgress(progress.coerceIn(0f, 100f), etaInSeconds, line)
        }

        return stagingDir.listFiles()
            ?.filter { file ->
                file.isFile &&
                    !file.name.endsWith(".part") &&
                    !file.name.endsWith(".ytdl") &&
                    !file.name.endsWith(".temp")
            }
            ?.maxByOrNull { it.length() }
            ?: throw IllegalStateException("Download finished but no output file was created")
    }

    fun cancelProcess(taskId: String) {
        if (!validTaskIdRegex.matches(taskId)) return
        runCatching {
            YoutubeDL.getInstance().destroyProcessById(taskId)
        }
        cleanupStaging(taskId)
    }

    fun cleanupStaging(taskId: String) {
        if (!validTaskIdRegex.matches(taskId)) return
        runCatching {
            val root = File(context.cacheDir, "playfetch_staging").canonicalFile
            val target = File(root, taskId).canonicalFile
            if (target.path.startsWith(root.path + File.separator)) {
                target.deleteRecursively()
            }
        }
    }

    suspend fun updateEngine(nightly: Boolean): EngineUpdateResult = withContext(Dispatchers.IO) {
        ensureInitialized()
        updateMutex.withLock {
            val channel = if (nightly) {
                UpdateChannel.NIGHTLY
            } else {
                UpdateChannel.STABLE
            }
            val status = YoutubeDL.getInstance().updateYoutubeDL(context, channel)
            val version = runCatching { YoutubeDL.getInstance().version(context) }.getOrNull()
            settingsPreferences.setYtDlpVersion(version, System.currentTimeMillis())
            EngineUpdateResult(
                statusLabel = status?.name ?: "UNKNOWN",
                version = version
            )
        }
    }

    suspend fun currentVersion(): String? = withContext(Dispatchers.IO) {
        ensureInitialized()
        runCatching { YoutubeDL.getInstance().version(context) }.getOrNull()
    }

    private fun resolveQuickJsPath(): String? {
        val nativeDir = context.applicationInfo.nativeLibraryDir ?: return null
        val qjs = File(nativeDir, "libqjs.so")
        return qjs.absolutePath.takeIf { qjs.exists() && qjs.canExecute() }
    }

    private fun stagingDirFor(taskId: String): File {
        require(validTaskIdRegex.matches(taskId)) { "Invalid task ID" }
        val root = File(context.cacheDir, "playfetch_staging").canonicalFile
        if (!root.exists()) root.mkdirs()
        val target = File(root, taskId).canonicalFile
        require(target.path.startsWith(root.path + File.separator)) { "Invalid staging path" }
        return target
    }
}

data class EngineUpdateResult(
    val statusLabel: String,
    val version: String?
)
