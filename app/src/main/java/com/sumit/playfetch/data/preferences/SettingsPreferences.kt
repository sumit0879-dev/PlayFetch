package com.sumit.playfetch.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.sumit.playfetch.domain.model.AudioContainer
import com.sumit.playfetch.domain.model.DownloadFormatConfig
import com.sumit.playfetch.domain.model.DownloadMode
import com.sumit.playfetch.domain.model.ResolutionOption
import com.sumit.playfetch.domain.model.VideoContainer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "playfetch_settings")

data class UserSettings(
    val treeUriString: String? = null,
    val folderDisplayName: String = "Downloads/PlayFetch",
    val defaultMode: DownloadMode = DownloadMode.VIDEO_AUDIO,
    val defaultResolution: ResolutionOption = ResolutionOption.P1080,
    val defaultVideoContainer: VideoContainer = VideoContainer.MP4,
    val defaultAudioContainer: AudioContainer = AudioContainer.MP3,
    val maxConcurrentDownloads: Int = 1,
    val wifiOnly: Boolean = false,
    val savePlaylistInSubfolder: Boolean = true,
    val ytDlpVersion: String? = null,
    val onboardingCompleted: Boolean = false,
    val lastYtDlpUpdateAt: Long = 0L
) {
    fun toFormatConfig(): DownloadFormatConfig = DownloadFormatConfig(
        mode = defaultMode,
        resolution = defaultResolution,
        videoContainer = defaultVideoContainer,
        audioContainer = defaultAudioContainer,
        saveInPlaylistSubfolder = savePlaylistInSubfolder
    )
}

@Singleton
class SettingsPreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val TREE_URI = stringPreferencesKey("tree_uri")
        val FOLDER_DISPLAY = stringPreferencesKey("folder_display")
        val DEFAULT_MODE = stringPreferencesKey("default_mode")
        val DEFAULT_RESOLUTION = stringPreferencesKey("default_resolution")
        val DEFAULT_VIDEO_CONTAINER = stringPreferencesKey("default_video_container")
        val DEFAULT_AUDIO_CONTAINER = stringPreferencesKey("default_audio_container")
        val MAX_CONCURRENT = intPreferencesKey("max_concurrent")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val PLAYLIST_SUBFOLDER = booleanPreferencesKey("playlist_subfolder")
        val YTDLP_VERSION = stringPreferencesKey("ytdlp_version")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val LAST_YTDLP_UPDATE_AT = longPreferencesKey("last_ytdlp_update_at")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            treeUriString = prefs[Keys.TREE_URI],
            folderDisplayName = prefs[Keys.FOLDER_DISPLAY] ?: "Downloads/PlayFetch",
            defaultMode = enumOrDefault(prefs[Keys.DEFAULT_MODE], DownloadMode.VIDEO_AUDIO),
            defaultResolution = enumOrDefault(prefs[Keys.DEFAULT_RESOLUTION], ResolutionOption.P1080),
            defaultVideoContainer = enumOrDefault(prefs[Keys.DEFAULT_VIDEO_CONTAINER], VideoContainer.MP4),
            defaultAudioContainer = enumOrDefault(prefs[Keys.DEFAULT_AUDIO_CONTAINER], AudioContainer.MP3),
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT] ?: 1).coerceIn(1, 3),
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            savePlaylistInSubfolder = prefs[Keys.PLAYLIST_SUBFOLDER] ?: true,
            ytDlpVersion = prefs[Keys.YTDLP_VERSION],
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            lastYtDlpUpdateAt = prefs[Keys.LAST_YTDLP_UPDATE_AT] ?: 0L
        )
    }

    suspend fun setDownloadFolder(treeUriString: String?, displayName: String) {
        context.dataStore.edit { prefs ->
            if (treeUriString == null) {
                prefs.remove(Keys.TREE_URI)
            } else {
                prefs[Keys.TREE_URI] = treeUriString
            }
            prefs[Keys.FOLDER_DISPLAY] = displayName
        }
    }

    suspend fun setDefaultFormat(config: DownloadFormatConfig) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DEFAULT_MODE] = config.mode.name
            prefs[Keys.DEFAULT_RESOLUTION] = config.resolution.name
            prefs[Keys.DEFAULT_VIDEO_CONTAINER] = config.videoContainer.name
            prefs[Keys.DEFAULT_AUDIO_CONTAINER] = config.audioContainer.name
            prefs[Keys.PLAYLIST_SUBFOLDER] = config.saveInPlaylistSubfolder
        }
    }

    suspend fun setMaxConcurrentDownloads(count: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.MAX_CONCURRENT] = count.coerceIn(1, 3)
        }
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.WIFI_ONLY] = enabled
        }
    }

    suspend fun setSavePlaylistInSubfolder(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PLAYLIST_SUBFOLDER] = enabled
        }
    }

    suspend fun setYtDlpVersion(version: String?, updatedAtMs: Long? = null) {
        context.dataStore.edit { prefs ->
            if (version == null) prefs.remove(Keys.YTDLP_VERSION) else prefs[Keys.YTDLP_VERSION] = version
            if (updatedAtMs != null) prefs[Keys.LAST_YTDLP_UPDATE_AT] = updatedAtMs
        }
    }

    suspend fun markOnboardingCompleted() {
        context.dataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = true
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }
}
