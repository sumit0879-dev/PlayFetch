package com.sumit.playfetch.data.downloader

import android.content.Context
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
import kotlinx.coroutines.Dispatchers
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
    @ApplicationContext private val context: Context
) {
    private val initMutex = Mutex()
    private val validTaskIdRegex = Regex("""^[a-zA-Z0-9_-]{1,64}$""")
    private val controlCharsRegex = Regex("""[\u0000-\u001F\u007F]""")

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

    suspend fun inspectUrl(rawUrl: String): MediaInspectionResult = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        require(YtDlpArgumentBuilder.isValidMediaUrl(url)) {
            "Please enter a valid YouTube HTTPS video or playlist link"
        }
        ensureInitialized()

        val request = YoutubeDLRequest(url).apply {
            addOption("--flat-playlist")
            addOption("--dump-single-json")
            addOption("--no-warnings")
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
            ensureInitialized()

            val boundedLimit = limit.coerceIn(1, 50)
            val request = YoutubeDLRequest("ytsearch$boundedLimit:$cleaned").apply {
                addOption("--flat-playlist")
                addOption("--dump-single-json")
                addOption("--no-warnings")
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
        ensureInitialized()

        val stagingDir = stagingDirFor(taskId)
        if (stagingDir.exists()) {
            stagingDir.deleteRecursively()
        }
        stagingDir.mkdirs()

        // Use a fixed safe template name inside staging so special chars or '%' in title never break yt-dlp.
        val outputTemplate = "${stagingDir.absolutePath}/media.%(ext)s"

        val request = YoutubeDLRequest(sourceUrl).apply {
            YtDlpArgumentBuilder.buildDownloadArgs(outputTemplate, config)
                .forEach { (flag, value) ->
                    if (value == null) addOption(flag) else addOption(flag, value)
                }
        }

        YoutubeDL.getInstance().execute(request, taskId, false) { progress, etaInSeconds, line ->
            onProgress(progress.coerceIn(0f, 100f), etaInSeconds, line)
        }

        val produced = stagingDir.listFiles()
            ?.filter { file ->
                file.isFile &&
                    !file.name.endsWith(".part") &&
                    !file.name.endsWith(".ytdl") &&
                    !file.name.endsWith(".temp")
            }
            ?.maxByOrNull { it.length() }
            ?: throw IllegalStateException("Download finished but no output file was created")

        val safeStem = FilenameSanitizer.buildOutputStem(title, playlistIndex)
        val ext = produced.extension.ifBlank { config.effectiveExtension() }
        StagedDownload(
            file = produced,
            desiredFileName = "$safeStem.$ext"
        )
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
        val channel = if (nightly) {
            UpdateChannel.NIGHTLY
        } else {
            UpdateChannel.STABLE
        }
        val status = YoutubeDL.getInstance().updateYoutubeDL(context, channel)
        val version = runCatching { YoutubeDL.getInstance().version(context) }.getOrNull()
        EngineUpdateResult(
            statusLabel = status?.name ?: "UNKNOWN",
            version = version
        )
    }

    suspend fun currentVersion(): String? = withContext(Dispatchers.IO) {
        ensureInitialized()
        runCatching { YoutubeDL.getInstance().version(context) }.getOrNull()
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
