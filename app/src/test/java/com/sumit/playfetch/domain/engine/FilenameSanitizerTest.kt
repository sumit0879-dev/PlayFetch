package com.sumit.playfetch.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilenameSanitizerTest {

    @Test
    fun `replaces illegal filesystem characters with underscores`() {
        val raw = "Kotlin: Part 1 / 2? <Demo> | \"Best\" *View*"
        val sanitized = FilenameSanitizer.sanitize(raw)
        assertFalse(sanitized.contains(":"))
        assertFalse(sanitized.contains("/"))
        assertFalse(sanitized.contains("?"))
        assertFalse(sanitized.contains("<"))
        assertFalse(sanitized.contains(">"))
        assertFalse(sanitized.contains("|"))
        assertFalse(sanitized.contains("\""))
        assertFalse(sanitized.contains("*"))
    }

    @Test
    fun `trims leading and trailing dots and spaces`() {
        val sanitized = FilenameSanitizer.sanitize("... My Video ... ")
        assertEquals("My Video", sanitized)
    }

    @Test
    fun `returns fallback for blank or symbols-only input`() {
        assertEquals("PlayFetch_Media", FilenameSanitizer.sanitize("   "))
        assertEquals("PlayFetch_Media", FilenameSanitizer.sanitize("///..."))
    }

    @Test
    fun `truncates overly long names safely`() {
        val longName = "A".repeat(200)
        val sanitized = FilenameSanitizer.sanitize(longName, maxLength = 80)
        assertTrue(sanitized.length <= 80)
    }

    @Test
    fun `builds playlist prefixed filename when index is present`() {
        val name = FilenameSanitizer.buildOutputStem(
            title = "Intro: Setup",
            playlistIndex = 3
        )
        assertEquals("03 - Intro_ Setup", name)
    }
}
