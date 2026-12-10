package com.sumit.playfetch.domain.engine

import java.util.Locale

object FilenameSanitizer {
    private val illegalCharsRegex = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val whitespaceRegex = Regex("""\s+""")

    fun sanitize(raw: String, maxLength: Int = 120): String {
        val cleaned = raw
            .replace(illegalCharsRegex, "_")
            .replace(whitespaceRegex, " ")
            .trim()
            .trim('.')
            .trim()

        if (cleaned.isBlank() || cleaned.all { it == '_' || it == '.' || it == ' ' }) {
            return "PlayFetch_Media"
        }

        val capped = if (cleaned.length > maxLength) {
            cleaned.take(maxLength).trim().trim('.')
        } else {
            cleaned
        }

        return if (capped.isBlank() || capped.all { it == '_' || it == '.' || it == ' ' }) {
            "PlayFetch_Media"
        } else {
            capped
        }
    }

    fun buildOutputStem(title: String, playlistIndex: Int?): String {
        val safeTitle = sanitize(title)
        return if (playlistIndex != null && playlistIndex > 0) {
            val prefix = String.format(Locale.US, "%02d", playlistIndex)
            "$prefix - $safeTitle"
        } else {
            safeTitle
        }
    }
}
