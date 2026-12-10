package com.sumit.playfetch.domain.model

data class VideoItem(
    val id: String,
    val title: String,
    val url: String,
    val uploader: String,
    val durationSeconds: Long,
    val thumbnailUrl: String?,
    val indexInPlaylist: Int? = null,
    val availableHeights: List<Int> = emptyList()
)

sealed interface MediaInspectionResult {
    data class SingleVideo(
        val item: VideoItem
    ) : MediaInspectionResult

    data class Playlist(
        val id: String,
        val title: String,
        val uploader: String,
        val webpageUrl: String,
        val items: List<VideoItem>
    ) : MediaInspectionResult
}

data class SearchResultItem(
    val id: String,
    val title: String,
    val url: String,
    val uploader: String,
    val durationSeconds: Long,
    val thumbnailUrl: String?,
    val isPlaylist: Boolean
)
