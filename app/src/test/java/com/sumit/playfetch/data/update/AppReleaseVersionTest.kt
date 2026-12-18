package com.sumit.playfetch.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppReleaseVersionTest {

    @Test
    fun `maps release tag to app version`() {
        assertEquals("1.0.12", AppReleaseVersion.versionNameFromTag("v1.0.12"))
        assertEquals(13, AppReleaseVersion.versionCodeFromTag("v1.0.12"))
    }

    @Test
    fun `rejects unsupported release tag`() {
        assertNull(AppReleaseVersion.versionNameFromTag("latest"))
        assertNull(AppReleaseVersion.versionCodeFromTag("v1.0.0-build12"))
    }
}
