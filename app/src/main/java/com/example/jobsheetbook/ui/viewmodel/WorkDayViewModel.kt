package com.example.jobsheetbook.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.JobEventDao
import com.example.jobsheetbook.data.repository.WorkDayRepository
import com.example.jobsheetbook.domain.workday.MissedWorkDay
import com.example.jobsheetbook.domain.workday.MonthSummary
import com.example.jobsheetbook.domain.workday.WorkDayAnalyzer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

data class WorkDayUiState(
    val selectedYear: Int = Calendar.getInstance().get(Calendar.YEAR),
    val selectedMonthZeroBased: Int = Calendar.getInstance().get(Calendar.MONTH),
    val monthSummary: MonthSummary = WorkDayAnalyzer.buildMonthSummary(
        year = Calendar.getInstance().get(Calendar.YEAR),
        monthZeroBased = Calendar.getInstance().get(Calendar.MONTH),
        jobCreationTimestamps = emptyList(),
        recordedWorkDays = emptyList()
    ),
    val missedWorkDays: List<MissedWorkDay> = emptyList()
)

@HiltViewModel
class WorkDayViewModel @Inject constructor(
    private val workDayRepository: WorkDayRepository,
    jobDao: JobDao,
    jobEventDao: JobEventDao
) : ViewModel() {

    private val selectedYearMonth = MutableStateFlow(
        Calendar.getInstance().let { it.get(Calendar.YEAR) to it.get(Calendar.MONTH) }
    )

    private fun midnightTickFlow(): Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            val nextMidnight = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 1)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            kotlinx.coroutines.delay((nextMidnight - System.currentTimeMillis()).coerceAtLeast(1_000L))
        }
    }

    val uiState: StateFlow<WorkDayUiState> = combine(
        selectedYearMonth,
        jobDao.getAllActiveJobCreationTimestamps(),
        jobEventDao.getAllActiveEventTimestamps(),
        workDayRepository.activeWorkDays,
        midnightTickFlow()
    ) { (year, month), jobTimestamps, eventTimestamps, workDays, _ ->
        val summary = WorkDayAnalyzer.buildMonthSummary(
            year = year,
            monthZeroBased = month,
            jobCreationTimestamps = jobTimestamps,
            recordedWorkDays = workDays,
            activityTimestamps = eventTimestamps
        )
        val missed = WorkDayAnalyzer.findUnconfirmedMissedDays(
            jobCreationTimestamps = jobTimestamps,
            activityTimestamps = eventTimestamps,
            recordedWorkDays = workDays
        )
        WorkDayUiState(
            selectedYear = year,
            selectedMonthZeroBased = month,
            monthSummary = summary,
            missedWorkDays = missed
        )
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = WorkDayUiState()
    )

    fun previousMonth() {
        val (y, m) = selectedYearMonth.value
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.YEAR, y)
            set(Calendar.MONTH, m)
            add(Calendar.MONTH, -1)
        }
        selectedYearMonth.value = cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH)
    }

    fun nextMonth() {
        val (y, m) = selectedYearMonth.value
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.YEAR, y)
            set(Calendar.MONTH, m)
            add(Calendar.MONTH, 1)
        }
        selectedYearMonth.value = cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH)
    }

    fun markLeave(dateKey: String, note: String = "") {
        viewModelScope.launch {
            try {
                workDayRepository.markLeave(dateKey, note)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("WorkDayViewModel", "Failed to mark leave for $dateKey", e)
            }
        }
    }

    fun markNoJobsWorking(dateKey: String, note: String = "") {
        viewModelScope.launch {
            try {
                workDayRepository.markNoJobsWorking(dateKey, note)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("WorkDayViewModel", "Failed to mark no-jobs working for $dateKey", e)
            }
        }
    }

    fun markWorkedExtra(dateKey: String, note: String = "") {
        viewModelScope.launch {
            try {
                workDayRepository.markWorkedExtra(dateKey, note)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("WorkDayViewModel", "Failed to mark extra work day for $dateKey", e)
            }
        }
    }

    fun clearWorkDay(dateKey: String) {
        viewModelScope.launch {
            try {
                workDayRepository.clearWorkDay(dateKey)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("WorkDayViewModel", "Failed to clear work day for $dateKey", e)
            }
        }
    }

    fun markAllMissedAsNoJobs(days: List<MissedWorkDay>) {
        if (days.isEmpty()) return
        viewModelScope.launch {
            try {
                workDayRepository.markAllNoJobsWorking(days.map { it.dateKey })
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("WorkDayViewModel", "Failed to mark missed days", e)
            }
        }
    }
}
