package com.sumit.playfetch.domain.engine

import com.sumit.playfetch.domain.model.MediaInspectionResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpJsonParserTest {

    @Test
    fun `parses playlist flat json into MediaInspectionResult Playlist`() {
        val json = """
            {
              "_type": "playlist",
              "id": "PL123",
              "title": "Android Compose Course",
              "uploader": "DevChannel",
              "webpage_url": "https://www.youtube.com/playlist?list=PL123",
              "entries": [
                {
                  "id": "vid1",
                  "title": "Lesson 1",
                  "url": "https://www.youtube.com/watch?v=vid1",
                  "duration": 620.0,
                  "uploader": "DevChannel",
                  "thumbnails": [{"url": "https://i.ytimg.com/vi/vid1/hqdefault.jpg"}]
                },
                {
                  "id": "vid2",
                  "title": "[Private video]",
                  "url": "https://www.youtube.com/watch?v=vid2"
                },
                {
                  "id": "vid3",
                  "title": "Lesson 2",
                  "duration": 310.0
                }
              ]
            }
        """.trimIndent()

        val result = YtDlpJsonParser.parseInspectionJson(json, fallbackUrl = "https://www.youtube.com/playlist?list=PL123")
        assertTrue(result is MediaInspectionResult.Playlist)
        val playlist = result as MediaInspectionResult.Playlist
        assertEquals("Android Compose Course", playlist.title)
        assertEquals(2, playlist.items.size)
        assertEquals(1, playlist.items[0].indexInPlaylist)
        assertEquals("https://i.ytimg.com/vi/vid1/hqdefault.jpg", playlist.items[0].thumbnailUrl)
        assertEquals("https://www.youtube.com/watch?v=vid3", playlist.items[1].url)
    }

    @Test
    fun `parses single video json with available heights`() {
        val json = """
            {
              "id": "abc123",
              "title": "Single Demo Video",
              "webpage_url": "https://www.youtube.com/watch?v=abc123",
              "uploader": "Creator",
              "duration": 185.0,
              "thumbnail": "https://i.ytimg.com/vi/abc123/maxresdefault.jpg",
              "formats": [
                {"height": 360, "vcodec": "avc1"},
                {"height": 720, "vcodec": "avc1"},
                {"height": 1080, "vcodec": "vp9"},
                {"vcodec": "none", "acodec": "opus"}
              ]
            }
        """.trimIndent()

        val result = YtDlpJsonParser.parseInspectionJson(json, fallbackUrl = "https://www.youtube.com/watch?v=abc123")
        assertTrue(result is MediaInspectionResult.SingleVideo)
        val single = (result as MediaInspectionResult.SingleVideo).item
        assertEquals("Single Demo Video", single.title)
        assertEquals(listOf(1080, 720, 360), single.availableHeights)
    }

    @Test
    fun `parses ytsearch json into SearchResultItem list`() {
        val json = """
            {
              "_type": "playlist",
              "id": "ytsearch15:kotlin",
              "entries": [
                {
                  "id": "s1",
                  "title": "Kotlin Tutorial",
                  "url": "https://www.youtube.com/watch?v=s1",
                  "uploader": "CodeSchool",
                  "duration": 900.0,
                  "thumbnail": "https://i.ytimg.com/vi/s1/hqdefault.jpg"
                },
                {
                  "id": "PL99",
                  "_type": "playlist",
                  "title": "Kotlin Playlist",
                  "url": "https://www.youtube.com/playlist?list=PL99",
                  "uploader": "CodeSchool"
                }
              ]
            }
        """.trimIndent()

        val results = YtDlpJsonParser.parseSearchJson(json)
        assertEquals(2, results.size)
        assertEquals(false, results[0].isPlaylist)
        assertEquals(true, results[1].isPlaylist)
        assertEquals("Kotlin Playlist", results[1].title)
    }

    @Test
    fun `skips deleted and unavailable entries in playlists`() {
        val json = """
            {
              "_type": "playlist",
              "id": "PL_DEL",
              "title": "Mixed Playlist",
              "entries": [
                {"id": "1", "title": "[Deleted video]"},
                {"id": "2", "title": "[Unavailable video]"},
                {"id": "3", "title": "Valid Video"}
              ]
            }
        """.trimIndent()
        val result = YtDlpJsonParser.parseInspectionJson(json, "https://youtube.com/playlist?list=PL_DEL")
        val playlist = result as MediaInspectionResult.Playlist
        assertEquals(1, playlist.items.size)
        assertEquals("Valid Video", playlist.items[0].title)
        assertEquals(1, playlist.items[0].indexInPlaylist)
    }
}
