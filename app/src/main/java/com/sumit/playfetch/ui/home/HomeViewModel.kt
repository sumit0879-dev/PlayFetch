package com.sumit.playfetch.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumit.playfetch.data.downloader.YoutubeDlEngine
import com.sumit.playfetch.data.preferences.SettingsPreferences
import com.sumit.playfetch.data.preferences.UserSettings
import com.sumit.playfetch.data.repository.DownloadRepository
import com.sumit.playfetch.domain.engine.YtDlpArgumentBuilder
import com.sumit.playfetch.domain.model.DownloadFormatConfig
import com.sumit.playfetch.domain.model.MediaInspectionResult
import com.sumit.playfetch.domain.model.VideoItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val urlInput: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val inspectionResult: MediaInspectionResult? = null,
    val selectedEntryKeys: Set<String> = emptySet(),
    val showFormatSheet: Boolean = false
)

sealed interface HomeEvent {
    data class EnqueuedMessage(val message: String) : HomeEvent
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val youtubeDlEngine: YoutubeDlEngine,
    private val downloadRepository: DownloadRepository,
    settingsPreferences: SettingsPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    val settings: StateFlow<UserSettings> = settingsPreferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val _events = MutableSharedFlow<HomeEvent>()
    val events = _events.asSharedFlow()

    private var inspectJob: Job? = null

    fun entryKeyFor(item: VideoItem): String =
        "${item.indexInPlaylist ?: 0}_${item.id}"

    fun onUrlChanged(newUrl: String) {
        _uiState.update { it.copy(urlInput = newUrl, errorMessage = null) }
    }

    fun inspectSharedOrExternalUrl(rawText: String) {
        val bounded = rawText.take(2048)
        val extracted = YtDlpArgumentBuilder.extractFirstHttpUrl(bounded) ?: bounded.trim()
        if (extracted.isBlank()) return
        _uiState.update { it.copy(urlInput = extracted) }
        if (YtDlpArgumentBuilder.isValidMediaUrl(extracted)) {
            inspectUrl(extracted)
        }
    }

    fun inspectCurrentUrl() {
        inspectUrl(_uiState.value.urlInput)
    }

    fun inspectUrl(rawUrl: String) {
        val cleaned = rawUrl.trim()
        if (!YtDlpArgumentBuilder.isValidMediaUrl(cleaned)) {
            _uiState.update {
                it.copy(errorMessage = "Please enter a valid YouTube HTTPS playlist or video URL")
            }
            return
        }

        inspectJob?.cancel()
        inspectJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    inspectionResult = null,
                    selectedEntryKeys = emptySet()
                )
            }

            runCatching {
                youtubeDlEngine.inspectUrl(cleaned)
            }.onSuccess { result ->
                val defaultSelected = when (result) {
                    is MediaInspectionResult.Playlist -> result.items.map(::entryKeyFor).toSet()
                    is MediaInspectionResult.SingleVideo -> setOf(entryKeyFor(result.item))
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        inspectionResult = result,
                        selectedEntryKeys = defaultSelected,
                        showFormatSheet = result is MediaInspectionResult.SingleVideo
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Failed to fetch link info"
                    )
                }
            }
        }
    }

    fun toggleVideoSelection(entryKey: String) {
        _uiState.update { state ->
            val updated = state.selectedEntryKeys.toMutableSet()
            if (!updated.add(entryKey)) {
                updated.remove(entryKey)
            }
            state.copy(selectedEntryKeys = updated)
        }
    }

    fun selectAll() {
        val result = _uiState.value.inspectionResult as? MediaInspectionResult.Playlist ?: return
        _uiState.update { it.copy(selectedEntryKeys = result.items.map(::entryKeyFor).toSet()) }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedEntryKeys = emptySet()) }
    }

    fun openFormatSheet() {
        _uiState.update { it.copy(showFormatSheet = true) }
    }

    fun dismissFormatSheet() {
        _uiState.update { it.copy(showFormatSheet = false) }
    }

    fun clearResult() {
        inspectJob?.cancel()
        _uiState.update {
            it.copy(
                urlInput = "",
                isLoading = false,
                inspectionResult = null,
                selectedEntryKeys = emptySet(),
                errorMessage = null
            )
        }
    }

    fun enqueueSelected(config: DownloadFormatConfig) {
        val result = _uiState.value.inspectionResult ?: return
        val selectedKeys = _uiState.value.selectedEntryKeys

        viewModelScope.launch {
            val (playlistTitle, items) = when (result) {
                is MediaInspectionResult.SingleVideo -> null to listOf(result.item)
                is MediaInspectionResult.Playlist -> {
                    val chosen = result.items.filter { entryKeyFor(it) in selectedKeys }
                    result.title to chosen
                }
            }

            if (items.isEmpty()) {
                _uiState.update { it.copy(showFormatSheet = false) }
                return@launch
            }

            downloadRepository.enqueueItems(
                playlistTitle = playlistTitle,
                items = items,
                config = config
            )
            _uiState.update { it.copy(showFormatSheet = false) }
            _events.emit(
                HomeEvent.EnqueuedMessage(
                    if (items.size == 1) {
                        "Added \"${items.first().title}\" to download queue"
                    } else {
                        "Queued ${items.size} items from playlist"
                    }
                )
            )
        }
    }
}
