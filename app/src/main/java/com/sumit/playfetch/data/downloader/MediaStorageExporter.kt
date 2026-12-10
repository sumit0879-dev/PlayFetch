package com.sumit.playfetch.data.downloader

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.sumit.playfetch.domain.engine.FilenameSanitizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class ExportedMedia(
    val uriString: String,
    val displayPath: String
)

@Singleton
class MediaStorageExporter @Inject constructor(
    @ApplicationContext private val context: Context
) {

    suspend fun exportStagedFile(
        stagedFile: File,
        desiredFileName: String,
        treeUriString: String?,
        folderDisplayName: String,
        playlistSubfolder: String?
    ): ExportedMedia = withContext(Dispatchers.IO) {
        val safeSubfolder = playlistSubfolder
            ?.takeIf { it.isNotBlank() }
            ?.let { FilenameSanitizer.sanitize(it, maxLength = 80) }

        val ext = stagedFile.extension.ifBlank { desiredFileName.substringAfterLast('.', "mp4") }
        val mimeType = resolveMimeType(ext)

        if (!treeUriString.isNullOrBlank()) {
            return@withContext exportToSafTree(
                stagedFile = stagedFile,
                treeUri = Uri.parse(treeUriString),
                folderDisplayName = folderDisplayName,
                safeSubfolder = safeSubfolder,
                fileName = desiredFileName,
                mimeType = mimeType
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return@withContext exportToMediaStoreDownloads(
                stagedFile = stagedFile,
                safeSubfolder = safeSubfolder,
                fileName = desiredFileName,
                mimeType = mimeType
            )
        }

        exportToLegacyPublicDownloads(
            stagedFile = stagedFile,
            safeSubfolder = safeSubfolder,
            fileName = desiredFileName,
            mimeType = mimeType
        )
    }

    private fun exportToSafTree(
        stagedFile: File,
        treeUri: Uri,
        folderDisplayName: String,
        safeSubfolder: String?,
        fileName: String,
        mimeType: String
    ): ExportedMedia {
        val rootDir = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalStateException("Selected download folder is no longer accessible")

        val targetDir = if (safeSubfolder != null) {
            rootDir.findFile(safeSubfolder)?.takeIf { it.isDirectory }
                ?: rootDir.createDirectory(safeSubfolder)
                ?: throw IllegalStateException("Unable to create playlist folder: $safeSubfolder")
        } else {
            rootDir
        }

        val uniqueName = resolveUniqueDocumentName(targetDir, fileName)
        val created = targetDir.createFile(mimeType, uniqueName)
            ?: throw IllegalStateException("Unable to create output file in selected folder")

        val outStream = context.contentResolver.openOutputStream(created.uri)
            ?: throw IllegalStateException("Unable to open output stream for $uniqueName")

        outStream.use { out ->
            stagedFile.inputStream().use { input ->
                input.copyTo(out)
            }
        }

        val actualName = created.name ?: uniqueName
        val displayPath = if (safeSubfolder != null) {
            "$folderDisplayName/$safeSubfolder/$actualName"
        } else {
            "$folderDisplayName/$actualName"
        }
        return ExportedMedia(
            uriString = created.uri.toString(),
            displayPath = displayPath
        )
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun exportToMediaStoreDownloads(
        stagedFile: File,
        safeSubfolder: String?,
        fileName: String,
        mimeType: String
    ): ExportedMedia {
        val relativeDir = buildString {
            append(Environment.DIRECTORY_DOWNLOADS)
            append("/PlayFetch")
            if (safeSubfolder != null) {
                append("/")
                append(safeSubfolder)
            }
        }

        val resolver = context.contentResolver
        val uniqueFileName = resolveUniqueMediaStoreName(resolver, relativeDir, fileName)
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, uniqueFileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, relativeDir)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("MediaStore rejected download entry for $uniqueFileName")

        try {
            val outStream = resolver.openOutputStream(uri)
                ?: throw IllegalStateException("Failed to open MediaStore stream")
            outStream.use { out ->
                stagedFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            }
            val doneValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, doneValues, null, null)
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }

        val actualDisplayName = queryDisplayName(resolver, uri) ?: uniqueFileName
        return ExportedMedia(
            uriString = uri.toString(),
            displayPath = "$relativeDir/$actualDisplayName"
        )
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun resolveUniqueMediaStoreName(
        resolver: android.content.ContentResolver,
        relativeDir: String,
        fileName: String
    ): String {
        val existing = mutableSetOf<String>()
        val projection = arrayOf(MediaStore.Downloads.DISPLAY_NAME)
        val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("$relativeDir%")
        runCatching {
            resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                val col = cursor.getColumnIndex(MediaStore.Downloads.DISPLAY_NAME)
                if (col >= 0) {
                    while (cursor.moveToNext()) {
                        cursor.getString(col)?.let { existing.add(it) }
                    }
                }
            }
        }
        if (fileName !in existing) return fileName
        val dotIndex = fileName.lastIndexOf('.')
        val stem = if (dotIndex > 0) fileName.substring(0, dotIndex) else fileName
        val ext = if (dotIndex > 0) fileName.substring(dotIndex) else ""
        var counter = 1
        while ("$stem ($counter)$ext" in existing) {
            counter++
        }
        return "$stem ($counter)$ext"
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun queryDisplayName(
        resolver: android.content.ContentResolver,
        uri: Uri
    ): String? = runCatching {
        resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun exportToLegacyPublicDownloads(
        stagedFile: File,
        safeSubfolder: String?,
        fileName: String,
        mimeType: String
    ): ExportedMedia {
        val baseDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "PlayFetch"
        )
        val targetDir = if (safeSubfolder != null) File(baseDir, safeSubfolder) else baseDir
        if (!targetDir.exists()) targetDir.mkdirs()

        val destFile = resolveUniqueLegacyFile(targetDir, fileName)
        stagedFile.inputStream().use { input ->
            destFile.outputStream().use { out ->
                input.copyTo(out)
            }
        }

        MediaScannerConnection.scanFile(
            context,
            arrayOf(destFile.absolutePath),
            arrayOf(mimeType),
            null
        )

        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            destFile
        )

        return ExportedMedia(
            uriString = contentUri.toString(),
            displayPath = destFile.absolutePath
        )
    }

    private fun resolveUniqueDocumentName(dir: DocumentFile, fileName: String): String {
        if (dir.findFile(fileName) == null) return fileName
        val dotIndex = fileName.lastIndexOf('.')
        val stem = if (dotIndex > 0) fileName.substring(0, dotIndex) else fileName
        val ext = if (dotIndex > 0) fileName.substring(dotIndex) else ""
        var counter = 1
        while (dir.findFile("$stem ($counter)$ext") != null) {
            counter++
        }
        return "$stem ($counter)$ext"
    }

    private fun resolveUniqueLegacyFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val dotIndex = fileName.lastIndexOf('.')
        val stem = if (dotIndex > 0) fileName.substring(0, dotIndex) else fileName
        val ext = if (dotIndex > 0) fileName.substring(dotIndex) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$stem ($counter)$ext")
            counter++
        }
        return candidate
    }

    private fun resolveMimeType(ext: String): String {
        val normalized = ext.lowercase()
        return when (normalized) {
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "opus" -> "audio/ogg"
            "flac" -> "audio/flac"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(normalized)
                ?: "application/octet-stream"
        }
    }
}
