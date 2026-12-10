package com.sumit.playfetch.domain.engine

import com.sumit.playfetch.domain.model.MediaInspectionResult
import com.sumit.playfetch.domain.model.SearchResultItem
import com.sumit.playfetch.domain.model.VideoItem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object YtDlpJsonParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val unavailableTitles = setOf(
        "[private video]",
        "[deleted video]",
        "[unavailable video]"
    )

    fun parseInspectionJson(rawJson: String, fallbackUrl: String): MediaInspectionResult {
        val root = json.decodeFromString(RawYtDlpNode.serializer(), rawJson)
        val entries = root.entries.orEmpty()

        val isPlaylist = root.type == "playlist" || entries.isNotEmpty()
        if (isPlaylist) {
            var runningIndex = 0
            val items = entries.mapNotNull { entry ->
                val title = entry.title?.trim().orEmpty()
                if (title.isBlank() || title.lowercase() in unavailableTitles) {
                    return@mapNotNull null
                }
                val id = entry.id?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                runningIndex += 1
                VideoItem(
                    id = id,
                    title = title,
                    url = resolveEntryUrl(entry, id),
                    uploader = entry.uploader ?: entry.channel ?: root.uploader ?: "YouTube",
                    durationSeconds = entry.duration?.toLong() ?: 0L,
                    thumbnailUrl = resolveThumbnail(entry, id),
                    indexInPlaylist = runningIndex
                )
            }
            return MediaInspectionResult.Playlist(
                id = root.id ?: "playlist",
                title = root.title?.takeIf { it.isNotBlank() } ?: "YouTube Playlist",
                uploader = root.uploader ?: root.channel ?: "YouTube",
                webpageUrl = pickValidMediaUrl(root.webpageUrl, root.url) ?: fallbackUrl,
                items = items
            )
        }

        val id = root.id?.takeIf { it.isNotBlank() } ?: "video"
        val heights = root.formats.orEmpty()
            .filter { it.vcodec != null && it.vcodec != "none" }
            .mapNotNull { it.height }
            .filter { it > 0 }
            .distinct()
            .sortedDescending()

        val item = VideoItem(
            id = id,
            title = root.title?.takeIf { it.isNotBlank() } ?: "YouTube Video",
            url = pickValidMediaUrl(root.webpageUrl, root.url) ?: fallbackUrl,
            uploader = root.uploader ?: root.channel ?: "YouTube",
            durationSeconds = root.duration?.toLong() ?: 0L,
            thumbnailUrl = resolveThumbnail(root, id),
            indexInPlaylist = null,
            availableHeights = heights
        )
        return MediaInspectionResult.SingleVideo(item)
    }

    fun parseSearchJson(rawJson: String): List<SearchResultItem> {
        val root = json.decodeFromString(RawYtDlpNode.serializer(), rawJson)
        return root.entries.orEmpty().mapNotNull { entry ->
            val id = entry.id?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = entry.title?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (entry.type == "channel" || id.startsWith("UC")) return@mapNotNull null
            val isPlaylist = entry.type == "playlist" ||
                entry.url?.contains("playlist?list=") == true ||
                id.startsWith("PL") || id.startsWith("OLAK")

            val itemUrl = pickValidMediaUrl(entry.webpageUrl, entry.url) ?: if (isPlaylist) {
                "https://www.youtube.com/playlist?list=$id"
            } else {
                "https://www.youtube.com/watch?v=$id"
            }

            SearchResultItem(
                id = id,
                title = title,
                url = itemUrl,
                uploader = entry.uploader ?: entry.channel ?: "YouTube",
                durationSeconds = entry.duration?.toLong() ?: 0L,
                thumbnailUrl = resolveThumbnail(entry, if (isPlaylist) null else id),
                isPlaylist = isPlaylist
            )
        }
    }

    private fun resolveEntryUrl(entry: RawYtDlpNode, id: String): String {
        return pickValidMediaUrl(entry.webpageUrl, entry.url)
            ?: "https://www.youtube.com/watch?v=$id"
    }

    private fun pickValidMediaUrl(vararg candidates: String?): String? =
        candidates.firstOrNull { !it.isNullOrBlank() && YtDlpArgumentBuilder.isValidMediaUrl(it) }

    private fun resolveThumbnail(node: RawYtDlpNode, fallbackVideoId: String?): String? {
        val direct = node.thumbnail?.takeIf { YtDlpArgumentBuilder.isValidHttpsUrl(it) }
        if (direct != null) return direct
        val fromList = node.thumbnails.orEmpty()
            .lastOrNull { !it.url.isNullOrBlank() && YtDlpArgumentBuilder.isValidHttpsUrl(it.url) }
            ?.url
        if (fromList != null) return fromList
        return fallbackVideoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
    }

    @Serializable
    private data class RawYtDlpNode(
        @SerialName("_type") val type: String? = null,
        val id: String? = null,
        val title: String? = null,
        val url: String? = null,
        @SerialName("webpage_url") val webpageUrl: String? = null,
        val uploader: String? = null,
        val channel: String? = null,
        val duration: Double? = null,
        val thumbnail: String? = null,
        val thumbnails: List<RawThumbnail>? = null,
        val formats: List<RawFormat>? = null,
        val entries: List<RawYtDlpNode>? = null
    )

    @Serializable
    private data class RawThumbnail(
        val url: String? = null
    )

    @Serializable
    private data class RawFormat(
        val height: Int? = null,
        val vcodec: String? = null
    )
}
