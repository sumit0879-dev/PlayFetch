package com.sumit.playfetch.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumit.playfetch.data.downloader.YoutubeDlEngine
import com.sumit.playfetch.data.preferences.SettingsPreferences
import com.sumit.playfetch.data.preferences.UserSettings
import com.sumit.playfetch.data.repository.DownloadRepository
import com.sumit.playfetch.domain.model.DownloadFormatConfig
import com.sumit.playfetch.domain.model.SearchResultItem
import com.sumit.playfetch.domain.model.VideoItem
import dagger.hilt.android.lifecycle.HiltViewModel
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

data class SearchUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val errorMessage: String? = null,
    val results: List<SearchResultItem> = emptyList(),
    val pendingDownloadItem: SearchResultItem? = null
)

sealed interface SearchEvent {
    data class Enqueued(val message: String) : SearchEvent
}

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val youtubeDlEngine: YoutubeDlEngine,
    private val downloadRepository: DownloadRepository,
    settingsPreferences: SettingsPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    val settings: StateFlow<UserSettings> = settingsPreferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val _events = MutableSharedFlow<SearchEvent>()
    val events = _events.asSharedFlow()

    fun onQueryChanged(query: String) {
        _uiState.update { it.copy(query = query, errorMessage = null) }
    }

    fun submitSearch() {
        val cleaned = _uiState.value.query.trim()
        if (cleaned.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Type a video or playlist name to search") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, errorMessage = null) }
            runCatching {
                youtubeDlEngine.search(cleaned)
            }.onSuccess { list ->
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        results = list,
                        errorMessage = if (list.isEmpty()) "No results found" else null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        errorMessage = err.message ?: "Search failed"
                    )
                }
            }
        }
    }

    fun openDownloadSheet(item: SearchResultItem) {
        _uiState.update { it.copy(pendingDownloadItem = item) }
    }

    fun dismissDownloadSheet() {
        _uiState.update { it.copy(pendingDownloadItem = null) }
    }

    fun enqueueSearchResult(config: DownloadFormatConfig) {
        val target = _uiState.value.pendingDownloadItem ?: return
        viewModelScope.launch {
            val videoItem = VideoItem(
                id = target.id,
                title = target.title,
                url = target.url,
                uploader = target.uploader,
                durationSeconds = target.durationSeconds,
                thumbnailUrl = target.thumbnailUrl
            )
            downloadRepository.enqueueSingle(videoItem, config)
            _uiState.update { it.copy(pendingDownloadItem = null) }
            _events.emit(SearchEvent.Enqueued("Queued \"${target.title}\""))
        }
    }
}
