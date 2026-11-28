package com.timelens.app.presentation.screens.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.timelens.app.data.local.prefs.UserPreferencesManager
import com.timelens.app.domain.model.DaySummary
import com.timelens.app.domain.repository.UsageRepository
import com.timelens.app.domain.usecase.CalculateHistoryInsightsUseCase
import com.timelens.app.domain.usecase.HistoryInsights
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface HistoryUiState {
    data object Loading : HistoryUiState
    data class Success(
        val weeklyData: List<DaySummary>,
        val insights: HistoryInsights = HistoryInsights()
    ) : HistoryUiState
    data class Error(val message: String) : HistoryUiState
}

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val repository: UsageRepository,
    private val prefsManager: UserPreferencesManager,
    private val calculateHistoryInsightsUseCase: CalculateHistoryInsightsUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow<HistoryUiState>(HistoryUiState.Loading)
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _rangeDays = MutableStateFlow(DEFAULT_RANGE_DAYS)
    val rangeDays: StateFlow<Int> = _rangeDays.asStateFlow()

    private var loadJob: Job? = null

    init {
        loadWeeklyData()
    }

    private suspend fun fetchSuccessState(days: Int): HistoryUiState.Success {
        val fullHistory = repository.getTrend(MAX_INSIGHTS_WINDOW_DAYS)
        val visibleData = fullHistory.takeLast(days)
        val insights = calculateHistoryInsightsUseCase(
            days = fullHistory,
            goalHours = prefsManager.dailyGoalHours.value
        )
        return HistoryUiState.Success(
            weeklyData = visibleData,
            insights = insights
        )
    }

    fun setRange(days: Int) {
        if (days !in AVAILABLE_RANGES || days == _rangeDays.value) return
        _rangeDays.value = days
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                _uiState.value = fetchSuccessState(days)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_uiState.value !is HistoryUiState.Success) {
                    _uiState.value = HistoryUiState.Error(e.message ?: "Error desconocido")
                }
            }
        }
    }

    fun refresh(showIndicator: Boolean = true) {
        viewModelScope.launch {
            if (showIndicator) {
                _isRefreshing.value = true
            }
            try {
                _uiState.value = fetchSuccessState(_rangeDays.value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Keep existing state if background refresh fails
            } finally {
                if (showIndicator) {
                    _isRefreshing.value = false
                }
            }
        }
    }

    fun loadWeeklyData() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = HistoryUiState.Loading
            try {
                _uiState.value = fetchSuccessState(_rangeDays.value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = HistoryUiState.Error(e.message ?: "Error desconocido")
            }
        }
    }

    companion object {
        const val DEFAULT_RANGE_DAYS = 7
        const val MAX_INSIGHTS_WINDOW_DAYS = 30
        val AVAILABLE_RANGES = listOf(7, 14, 30)
    }
}
