package com.sumit.playfetch.domain.engine

import com.sumit.playfetch.domain.model.AudioContainer
import com.sumit.playfetch.domain.model.DownloadFormatConfig
import com.sumit.playfetch.domain.model.DownloadMode
import com.sumit.playfetch.domain.model.ResolutionOption
import com.sumit.playfetch.domain.model.VideoContainer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpArgumentBuilderTest {

    @Test
    fun `validates supported youtube urls and rejects invalid urls`() {
        assertTrue(YtDlpArgumentBuilder.isValidMediaUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(YtDlpArgumentBuilder.isValidMediaUrl("https://youtube.com/playlist?list=PL12345"))
        assertTrue(YtDlpArgumentBuilder.isValidMediaUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertTrue(YtDlpArgumentBuilder.isValidMediaUrl("https://music.youtube.com/playlist?list=OLAK5uy"))
        assertFalse(YtDlpArgumentBuilder.isValidMediaUrl("http://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertFalse(YtDlpArgumentBuilder.isValidMediaUrl("https://127.0.0.1/watch?v=123"))
        assertFalse(YtDlpArgumentBuilder.isValidMediaUrl("--exec=calc"))
        assertFalse(YtDlpArgumentBuilder.isValidMediaUrl(""))
        assertFalse(YtDlpArgumentBuilder.isValidMediaUrl("not a url"))
        assertFalse(YtDlpArgumentBuilder.isValidMediaUrl("file:///etc/passwd"))
    }

    @Test
    fun `extracts url from shared youtube text`() {
        val shared = "Check out this playlist! https://youtube.com/playlist?list=PLxyz123 via YouTube"
        assertEquals(
            "https://youtube.com/playlist?list=PLxyz123",
            YtDlpArgumentBuilder.extractFirstHttpUrl(shared)
        )
    }

    @Test
    fun `builds video plus audio mp4 args at 1080p`() {
        val args = YtDlpArgumentBuilder.buildDownloadArgs(
            outputTemplate = "/tmp/staging/01 - Demo.%(ext)s",
            config = DownloadFormatConfig(
                mode = DownloadMode.VIDEO_AUDIO,
                resolution = ResolutionOption.P1080,
                videoContainer = VideoContainer.MP4
            )
        )
        assertEquals("bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=1080]+bestaudio/best[height<=1080]/best", args["-f"])
        assertEquals("mp4", args["--merge-output-format"])
        assertEquals("/tmp/staging/01 - Demo.%(ext)s", args["-o"])
    }

    @Test
    fun `builds video only webm args at 720p without audio`() {
        val args = YtDlpArgumentBuilder.buildDownloadArgs(
            outputTemplate = "/tmp/staging/Demo.%(ext)s",
            config = DownloadFormatConfig(
                mode = DownloadMode.VIDEO_ONLY,
                resolution = ResolutionOption.P720,
                videoContainer = VideoContainer.WEBM
            )
        )
        val formatSelector = args["-f"].orEmpty()
        assertTrue(formatSelector.contains("bestvideo[height<=720][ext=webm]"))
        assertFalse(formatSelector.contains("bestaudio"))
        assertEquals("webm", args["--remux-video"])
    }

    @Test
    fun `builds audio only mp3 args with extraction and metadata flags`() {
        val args = YtDlpArgumentBuilder.buildDownloadArgs(
            outputTemplate = "/tmp/staging/Song.%(ext)s",
            config = DownloadFormatConfig(
                mode = DownloadMode.AUDIO_ONLY,
                audioContainer = AudioContainer.MP3,
                embedMetadata = true,
                embedThumbnail = true
            )
        )
        assertEquals("bestaudio/best", args["-f"])
        assertTrue(args.containsKey("-x"))
        assertEquals("mp3", args["--audio-format"])
        assertTrue(args.containsKey("--embed-thumbnail"))
        assertTrue(args.containsKey("--add-metadata"))
    }

    @Test
    fun `falls back to mp4 when mkv is paired with video only mode`() {
        val config = DownloadFormatConfig(
            mode = DownloadMode.VIDEO_ONLY,
            resolution = ResolutionOption.P1080,
            videoContainer = VideoContainer.MKV
        )
        assertEquals("mp4", config.effectiveExtension())
        val args = YtDlpArgumentBuilder.buildDownloadArgs("/tmp/out.%(ext)s", config)
        assertEquals("mp4", args["--remux-video"])
    }

    @Test
    fun `includes no-playlist flag on single item download args`() {
        val args = YtDlpArgumentBuilder.buildDownloadArgs(
            outputTemplate = "/tmp/out.%(ext)s",
            config = DownloadFormatConfig()
        )
        assertTrue(args.containsKey("--no-playlist"))
        assertTrue(args.containsKey("--force-ipv4"))
        assertEquals("1", args["--sleep-requests"])
        assertEquals("2", args["--sleep-interval"])
        assertEquals("5", args["--max-sleep-interval"])
    }

    @Test
    fun `adds quickjs runtime and ejs remote components when libqjs path provided`() {
        val args = YtDlpArgumentBuilder.buildDownloadArgs(
            outputTemplate = "/tmp/out.%(ext)s",
            config = DownloadFormatConfig(),
            quickJsPath = "/data/app/lib/arm64/libqjs.so",
            playerClientsOverride = "android_vr,tv"
        )
        assertEquals("quickjs:/data/app/lib/arm64/libqjs.so", args["--js-runtimes"])
        assertEquals("ejs:github", args["--remote-components"])
        assertEquals("youtube:player_client=android_vr,tv", args["--extractor-args"])
    }
}
