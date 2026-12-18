package com.sumit.playfetch.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

data class AppUpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val downloadUrl: String
)

object AppReleaseVersion {
    private val releaseTagRegex = Regex("""^v(\d+)\.(\d+)\.(\d+)$""")

    fun versionNameFromTag(tag: String): String? {
        val match = releaseTagRegex.matchEntire(tag) ?: return null
        return "${match.groupValues[1]}.${match.groupValues[2]}.${match.groupValues[3]}"
    }

    fun versionCodeFromTag(tag: String): Int? {
        val match = releaseTagRegex.matchEntire(tag) ?: return null
        val patchVersion = match.groupValues[3].toLongOrNull() ?: return null
        if (patchVersion >= Int.MAX_VALUE) return null
        return patchVersion.toInt() + 1
    }
}

@Singleton
class GitHubAppUpdater @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val releaseApiUrl =
        "https://api.github.com/repos/sumit0879-dev/PlayFetch/releases/latest"
    private val releaseDownloadPrefix =
        "https://github.com/sumit0879-dev/PlayFetch/releases/download/"
    private val maxApkSizeBytes = 250L * 1024L * 1024L

    suspend fun checkForUpdate(installedVersionCode: Int): AppUpdateInfo? =
        withContext(Dispatchers.IO) {
            val release = getLatestRelease()
            val versionName = AppReleaseVersion.versionNameFromTag(release.tagName)
                ?: throw IOException("Latest release has an unsupported version tag")
            val versionCode = AppReleaseVersion.versionCodeFromTag(release.tagName)
                ?: throw IOException("Latest release version code is invalid")
            if (versionCode <= installedVersionCode) return@withContext null

            val apk = release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) &&
                    it.name.contains("universal", ignoreCase = true)
            } ?: throw IOException("Latest release does not contain a universal APK")
            if (!apk.browserDownloadUrl.startsWith(releaseDownloadPrefix)) {
                throw IOException("Latest release APK URL is not trusted")
            }

            AppUpdateInfo(
                versionName = versionName,
                versionCode = versionCode,
                downloadUrl = apk.browserDownloadUrl
            )
        }

    suspend fun downloadUpdate(update: AppUpdateInfo): File = withContext(Dispatchers.IO) {
        if (!update.downloadUrl.startsWith(releaseDownloadPrefix)) {
            throw IOException("Update APK URL is not trusted")
        }
        val directory = File(context.cacheDir, "app_updates")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create update download directory")
        }

        val target = File(directory, "playfetch-${update.versionCode}.apk")
        val partial = File(directory, "${target.name}.part")
        partial.delete()

        val connection = (URL(update.downloadUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECTION_TIMEOUT_MS
            readTimeout = CONNECTION_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "PlayFetch")
            setRequestProperty("Accept", "application/octet-stream")
        }

        try {
            val statusCode = connection.responseCode
            if (statusCode !in 200..299) {
                throw IOException("APK download failed: HTTP $statusCode")
            }
            val finalHost = connection.url.host.lowercase()
            if (finalHost !in ALLOWED_ASSET_HOSTS) {
                throw IOException("APK download redirected to an untrusted host")
            }
            if (connection.contentLengthLong > maxApkSizeBytes) {
                throw IOException("APK is larger than the allowed download size")
            }

            var downloadedBytes = 0L
            connection.inputStream.use { input ->
                partial.outputStream().buffered().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        downloadedBytes += read
                        if (downloadedBytes > maxApkSizeBytes) {
                            throw IOException("APK is larger than the allowed download size")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
            if (downloadedBytes == 0L) throw IOException("Downloaded APK is empty")
            if (target.exists() && !target.delete()) {
                throw IOException("Could not replace the previous update APK")
            }
            if (!partial.renameTo(target)) {
                throw IOException("Could not save the downloaded update APK")
            }
            target
        } catch (error: Exception) {
            partial.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    fun canInstallPackages(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        return context.packageManager.canRequestPackageInstalls()
    }

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun installUpdate(apkFile: File) {
        require(apkFile.isFile && apkFile.name.endsWith(".apk", ignoreCase = true)) {
            "Update APK is missing or invalid"
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun getLatestRelease(): GitHubRelease {
        val connection = (URL(releaseApiUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECTION_TIMEOUT_MS
            readTimeout = CONNECTION_TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "PlayFetch")
        }
        return try {
            val statusCode = connection.responseCode
            if (statusCode !in 200..299) {
                throw IOException("GitHub update check failed: HTTP $statusCode")
            }
            json.decodeFromString<GitHubRelease>(connection.inputStream.bufferedReader().use { it.readText() })
        } catch (error: IOException) {
            throw error
        } catch (error: Exception) {
            throw IOException("Could not check GitHub for app updates", error)
        } finally {
            connection.disconnect()
        }
    }

    @Serializable
    private data class GitHubRelease(
        @SerialName("tag_name") val tagName: String,
        val assets: List<GitHubReleaseAsset>
    )

    @Serializable
    private data class GitHubReleaseAsset(
        val name: String,
        @SerialName("browser_download_url") val browserDownloadUrl: String
    )

    private companion object {
        const val CONNECTION_TIMEOUT_MS = 20_000
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        val ALLOWED_ASSET_HOSTS = setOf(
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com"
        )
    }
}
