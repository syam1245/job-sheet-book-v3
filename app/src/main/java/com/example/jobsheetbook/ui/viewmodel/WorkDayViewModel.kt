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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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

    val uiState: StateFlow<WorkDayUiState> = combine(
        selectedYearMonth,
        jobDao.getAllActiveJobCreationTimestamps(),
        jobEventDao.getAllActiveEventTimestamps(),
        workDayRepository.activeWorkDays
    ) { (year, month), jobTimestamps, eventTimestamps, workDays ->
        val summary = WorkDayAnalyzer.buildMonthSummary(
            year = year,
            monthZeroBased = month,
            jobCreationTimestamps = jobTimestamps,
            recordedWorkDays = workDays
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
            set(Calendar.YEAR, y)
            set(Calendar.MONTH, m)
            add(Calendar.MONTH, -1)
        }
        selectedYearMonth.value = cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH)
    }

    fun nextMonth() {
        val (y, m) = selectedYearMonth.value
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, y)
            set(Calendar.MONTH, m)
            add(Calendar.MONTH, 1)
        }
        selectedYearMonth.value = cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH)
    }

    fun markLeave(dateKey: String, note: String = "") {
        viewModelScope.launch {
            workDayRepository.markLeave(dateKey, note)
        }
    }

    fun markNoJobsWorking(dateKey: String, note: String = "") {
        viewModelScope.launch {
            workDayRepository.markNoJobsWorking(dateKey, note)
        }
    }

    fun markWorkedExtra(dateKey: String, note: String = "") {
        viewModelScope.launch {
            workDayRepository.markWorkedExtra(dateKey, note)
        }
    }

    fun clearWorkDay(dateKey: String) {
        viewModelScope.launch {
            workDayRepository.clearWorkDay(dateKey)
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
