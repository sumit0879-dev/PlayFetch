package com.sumit.playfetch.ui.queue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumit.playfetch.data.repository.DownloadRepository
import com.sumit.playfetch.domain.model.DownloadStatus
import com.sumit.playfetch.domain.model.DownloadTask
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class QueueFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    COMPLETED("Saved"),
    FAILED("Failed")
}

data class QueueUiState(
    val filter: QueueFilter = QueueFilter.ALL,
    val tasks: List<DownloadTask> = emptyList(),
    val activeCount: Int = 0,
    val completedCount: Int = 0,
    val failedCount: Int = 0
)

@HiltViewModel
class QueueViewModel @Inject constructor(
    private val downloadRepository: DownloadRepository
) : ViewModel() {

    private val filterFlow = MutableStateFlow(QueueFilter.ALL)

    val uiState: StateFlow<QueueUiState> = combine(
        downloadRepository.observeTasks(),
        filterFlow
    ) { allTasks, filter ->
        val filtered = when (filter) {
            QueueFilter.ALL -> allTasks
            QueueFilter.ACTIVE -> allTasks.filter {
                it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.QUEUED
            }
            QueueFilter.COMPLETED -> allTasks.filter { it.status == DownloadStatus.COMPLETED }
            QueueFilter.FAILED -> allTasks.filter {
                it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED
            }
        }
        QueueUiState(
            filter = filter,
            tasks = filtered,
            activeCount = allTasks.count {
                it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.QUEUED
            },
            completedCount = allTasks.count { it.status == DownloadStatus.COMPLETED },
            failedCount = allTasks.count { it.status == DownloadStatus.FAILED }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), QueueUiState())

    fun setFilter(filter: QueueFilter) {
        filterFlow.value = filter
    }

    fun cancelTask(taskId: String) {
        viewModelScope.launch { downloadRepository.cancelTask(taskId) }
    }

    fun retryTask(taskId: String) {
        viewModelScope.launch { downloadRepository.retryTask(taskId) }
    }

    fun retryAllFailed() {
        viewModelScope.launch { downloadRepository.retryAllFailed() }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch { downloadRepository.deleteTask(taskId) }
    }

    fun clearCompleted() {
        viewModelScope.launch { downloadRepository.clearCompletedAndCancelled() }
    }
}
