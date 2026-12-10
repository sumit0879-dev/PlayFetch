package com.sumit.playfetch.domain.model

enum class DownloadMode(val displayName: String) {
    VIDEO_AUDIO("Video + Audio"),
    VIDEO_ONLY("Video Only"),
    AUDIO_ONLY("Audio Only")
}

enum class VideoContainer(val ext: String, val label: String, val supportsVideoOnly: Boolean) {
    MP4("mp4", "MP4", supportsVideoOnly = true),
    WEBM("webm", "WEBM", supportsVideoOnly = true),
    MKV("mkv", "MKV", supportsVideoOnly = false)
}

enum class AudioContainer(val ext: String, val label: String) {
    MP3("mp3", "MP3"),
    M4A("m4a", "M4A"),
    OPUS("opus", "OPUS"),
    FLAC("flac", "FLAC")
}

enum class ResolutionOption(val maxHeight: Int?, val label: String) {
    BEST(null, "Best"),
    P2160(2160, "2160p (4K)"),
    P1440(1440, "1440p"),
    P1080(1080, "1080p"),
    P720(720, "720p"),
    P480(480, "480p"),
    P360(360, "360p")
}

data class DownloadFormatConfig(
    val mode: DownloadMode = DownloadMode.VIDEO_AUDIO,
    val resolution: ResolutionOption = ResolutionOption.P1080,
    val videoContainer: VideoContainer = VideoContainer.MP4,
    val audioContainer: AudioContainer = AudioContainer.MP3,
    val embedMetadata: Boolean = true,
    val embedThumbnail: Boolean = true,
    val saveInPlaylistSubfolder: Boolean = true
) {
    fun effectiveExtension(): String = when (mode) {
        DownloadMode.AUDIO_ONLY -> audioContainer.ext
        DownloadMode.VIDEO_AUDIO -> videoContainer.ext
        DownloadMode.VIDEO_ONLY -> {
            if (videoContainer.supportsVideoOnly) videoContainer.ext else VideoContainer.MP4.ext
        }
    }

    fun summaryLabel(): String = when (mode) {
        DownloadMode.AUDIO_ONLY -> "${audioContainer.label} • Audio Only"
        DownloadMode.VIDEO_ONLY -> "${resolution.label} • ${effectiveExtension().uppercase()} • Video Only"
        DownloadMode.VIDEO_AUDIO -> "${resolution.label} • ${videoContainer.label}"
    }
}
