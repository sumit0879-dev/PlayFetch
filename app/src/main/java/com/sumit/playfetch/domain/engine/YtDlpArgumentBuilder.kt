package com.sumit.playfetch.domain.engine

import com.sumit.playfetch.domain.model.DownloadFormatConfig
import com.sumit.playfetch.domain.model.DownloadMode
import com.sumit.playfetch.domain.model.VideoContainer
import java.net.URI

object YtDlpArgumentBuilder {

    private val urlRegex = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

    private val allowedHosts = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtu.be",
        "www.youtu.be",
        "youtube-nocookie.com",
        "www.youtube-nocookie.com"
    )

    fun isValidMediaUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank() || trimmed.length > 2048 || trimmed.startsWith("-")) return false
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()
            scheme == "https" && !host.isNullOrBlank() && host in allowedHosts
        }.getOrDefault(false)
    }

    fun isValidHttpsUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank() || trimmed.length > 2048 || trimmed.startsWith("-")) return false
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()
            scheme == "https" && !host.isNullOrBlank() && host.contains('.')
        }.getOrDefault(false)
    }

    fun extractFirstHttpUrl(rawText: String): String? {
        val bounded = rawText.take(4096)
        val match = urlRegex.find(bounded)?.value ?: return null
        val cleaned = match.trimEnd('.', ',', ')', ']', ';')
        return cleaned.takeIf { isValidMediaUrl(it) }
    }

    fun buildDownloadArgs(
        outputTemplate: String,
        config: DownloadFormatConfig,
        quickJsPath: String? = null,
        playerClientsOverride: String? = null,
        forceIpv4: Boolean = true
    ): Map<String, String?> {
        val args = LinkedHashMap<String, String?>()
        args["--no-warnings"] = null
        args["--no-playlist"] = null
        args["--newline"] = null
        args["--retries"] = "3"
        args["--fragment-retries"] = "3"
        args["--sleep-requests"] = "1"
        args["--sleep-interval"] = "2"
        args["--max-sleep-interval"] = "5"
        if (forceIpv4) {
            args["--force-ipv4"] = null
        }
        if (!quickJsPath.isNullOrBlank()) {
            args["--js-runtimes"] = "quickjs:$quickJsPath"
            args["--remote-components"] = "ejs:github"
        }
        if (!playerClientsOverride.isNullOrBlank()) {
            args["--extractor-args"] = "youtube:player_client=$playerClientsOverride"
        }
        args["-o"] = outputTemplate

        val heightFilter = config.resolution.maxHeight?.let { "[height<=$it]" } ?: ""

        when (config.mode) {
            DownloadMode.VIDEO_AUDIO -> {
                val formatExpr = when (config.videoContainer) {
                    VideoContainer.MP4 ->
                        "bestvideo${heightFilter}[ext=mp4]+bestaudio[ext=m4a]/bestvideo${heightFilter}+bestaudio/best${heightFilter}/best"
                    VideoContainer.WEBM ->
                        "bestvideo${heightFilter}[ext=webm]+bestaudio[ext=webm]/bestvideo${heightFilter}[vcodec~='^(vp0?9|vp8|av01)']+bestaudio/best${heightFilter}/best"
                    VideoContainer.MKV ->
                        "bestvideo${heightFilter}+bestaudio/best${heightFilter}/best"
                }
                args["-f"] = formatExpr
                args["--merge-output-format"] = config.videoContainer.ext
                if (config.embedMetadata) args["--add-metadata"] = null
            }

            DownloadMode.VIDEO_ONLY -> {
                val ext = config.effectiveExtension()
                args["-f"] = if (ext == VideoContainer.WEBM.ext) {
                    "bestvideo${heightFilter}[ext=webm]/bestvideo${heightFilter}[vcodec~='^(vp0?9|vp8|av01)']/bestvideo[ext=webm]"
                } else {
                    "bestvideo${heightFilter}[ext=mp4]/bestvideo${heightFilter}/bestvideo"
                }
                args["--remux-video"] = ext
            }

            DownloadMode.AUDIO_ONLY -> {
                args["-f"] = "bestaudio/best"
                args["-x"] = null
                args["--audio-format"] = config.audioContainer.ext
                args["--audio-quality"] = "0"
                if (config.embedThumbnail) args["--embed-thumbnail"] = null
                if (config.embedMetadata) args["--add-metadata"] = null
            }
        }

        return args
    }
}
