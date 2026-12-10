package com.sumit.playfetch.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumit.playfetch.data.downloader.YoutubeDlEngine
import com.sumit.playfetch.data.preferences.SettingsPreferences
import com.sumit.playfetch.data.preferences.UserSettings
import com.sumit.playfetch.domain.model.DownloadFormatConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiStatus(
    val isUpdatingEngine: Boolean = false,
    val updateStatusMessage: String? = null,
    val showDefaultFormatSheet: Boolean = false
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsPreferences: SettingsPreferences,
    private val youtubeDlEngine: YoutubeDlEngine
) : ViewModel() {

    val settings: StateFlow<UserSettings> = settingsPreferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val _uiStatus = MutableStateFlow(SettingsUiStatus())
    val uiStatus: StateFlow<SettingsUiStatus> = _uiStatus.asStateFlow()

    init {
        viewModelScope.launch {
            val version = runCatching { youtubeDlEngine.currentVersion() }.getOrNull()
            if (!version.isNullOrBlank()) {
                settingsPreferences.setYtDlpVersion(version)
            }
        }
    }

    fun onFolderSelected(uri: Uri?) {
        if (uri == null) return
        val previousTreeUri = settings.value.treeUriString
        val persisted = runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }.isSuccess

        if (!persisted) {
            _uiStatus.update {
                it.copy(updateStatusMessage = "Could not obtain persistent permission for that folder")
            }
            return
        }

        if (!previousTreeUri.isNullOrBlank() && previousTreeUri != uri.toString()) {
            releasePersistedUri(previousTreeUri)
        }

        val docName = DocumentFile.fromTreeUri(context, uri)?.name ?: "Custom Folder"
        viewModelScope.launch {
            settingsPreferences.setDownloadFolder(uri.toString(), docName)
        }
    }

    fun resetFolderToDefault() {
        val previousTreeUri = settings.value.treeUriString
        if (!previousTreeUri.isNullOrBlank()) {
            releasePersistedUri(previousTreeUri)
        }
        viewModelScope.launch {
            settingsPreferences.setDownloadFolder(null, "Downloads/PlayFetch")
        }
    }

    private fun releasePersistedUri(uriString: String) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.releasePersistableUriPermission(Uri.parse(uriString), flags)
        }
    }

    fun openDefaultFormatSheet() {
        _uiStatus.update { it.copy(showDefaultFormatSheet = true) }
    }

    fun dismissDefaultFormatSheet() {
        _uiStatus.update { it.copy(showDefaultFormatSheet = false) }
    }

    fun saveDefaultFormat(config: DownloadFormatConfig) {
        viewModelScope.launch {
            settingsPreferences.setDefaultFormat(config)
            _uiStatus.update { it.copy(showDefaultFormatSheet = false) }
        }
    }

    fun setMaxConcurrent(count: Int) {
        viewModelScope.launch {
            settingsPreferences.setMaxConcurrentDownloads(count)
        }
    }

    fun setWifiOnly(enabled: Boolean) {
        viewModelScope.launch {
            settingsPreferences.setWifiOnly(enabled)
        }
    }

    fun setPlaylistSubfolder(enabled: Boolean) {
        viewModelScope.launch {
            settingsPreferences.setSavePlaylistInSubfolder(enabled)
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            settingsPreferences.markOnboardingCompleted()
        }
    }

    fun updateYtDlp(nightly: Boolean) {
        if (_uiStatus.value.isUpdatingEngine) return
        viewModelScope.launch {
            _uiStatus.update {
                it.copy(isUpdatingEngine = true, updateStatusMessage = "Checking for yt-dlp updates...")
            }
            runCatching {
                youtubeDlEngine.updateEngine(nightly)
            }.onSuccess { result ->
                if (!result.version.isNullOrBlank()) {
                    settingsPreferences.setYtDlpVersion(result.version)
                }
                _uiStatus.update {
                    it.copy(
                        isUpdatingEngine = false,
                        updateStatusMessage = "Update status: ${result.statusLabel}" +
                            (result.version?.let { v -> " ($v)" } ?: "")
                    )
                }
            }.onFailure { err ->
                _uiStatus.update {
                    it.copy(
                        isUpdatingEngine = false,
                        updateStatusMessage = "Update failed: ${err.message ?: "Network error"}"
                    )
                }
            }
        }
    }
}
