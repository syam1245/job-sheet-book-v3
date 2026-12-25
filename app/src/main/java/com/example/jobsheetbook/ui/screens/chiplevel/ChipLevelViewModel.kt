package com.example.jobsheetbook.ui.screens.chiplevel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.jobsheetbook.data.repository.ChipLevelInfo
import com.example.jobsheetbook.data.repository.ChipLevelRepository
import com.example.jobsheetbook.data.repository.JobRepository
import com.example.jobsheetbook.domain.models.Job
import com.example.jobsheetbook.domain.models.JobStatus
import com.example.jobsheetbook.domain.usecase.SaveChipLevelChargesUseCase
import com.example.jobsheetbook.ui.screens.chiplevel.components.TechMechEnquiryState
import com.example.jobsheetbook.ui.viewmodel.ChipLevelJobItem
import com.example.jobsheetbook.ui.viewmodel.TechMechPipelineSummary
import com.example.jobsheetbook.util.FollowUpState
import com.example.jobsheetbook.util.TechMechEnquiryMessage
import com.example.jobsheetbook.util.TechMechStatusUtil
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

const val TRACKER_RECENT_DAYS = 90L

@HiltViewModel
class ChipLevelViewModel @Inject constructor(
    private val jobRepository: JobRepository,
    private val chipLevelRepo: ChipLevelRepository,
    private val saveChipLevelChargesUseCase: SaveChipLevelChargesUseCase
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow("All")
    val selectedFilter = _selectedFilter.asStateFlow()

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onFilterChange(filter: String) {
        _selectedFilter.value = filter
    }

    private fun isAtTechMech(status: JobStatus): Boolean =
        status == JobStatus.CHIP_LEVEL ||
        status == JobStatus.SENT_OUT

    private val _techMechEnquiryState = MutableStateFlow<TechMechEnquiryState?>(null)
    val techMechEnquiryState: StateFlow<TechMechEnquiryState?> = _techMechEnquiryState.asStateFlow()

    fun onJobCardLongClick(job: Job, labels: TechMechEnquiryMessage.Labels = TechMechEnquiryMessage.Labels()) {
        val status = JobStatus.fromString(job.rawStatus)
        if (!isAtTechMech(status)) return

        viewModelScope.launch {
            val tmJobId = chipLevelRepo.getChipLevelInfo(job.jobId)?.tmJobId ?: ""
            val message = TechMechEnquiryMessage.build(
                jobNumber = job.displayId,
                customerName = job.customerName,
                make = job.make,
                model = job.model,
                remarks = job.remarks,
                tmJobId = tmJobId,
                labels = labels
            )
            _techMechEnquiryState.value = TechMechEnquiryState(job, message)
        }
    }

    fun dismissTechMechEnquiry() {
        _techMechEnquiryState.value = null
    }

    private fun dailyTickFlow(): Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            val nextMidnight = java.util.Calendar.getInstance().apply {
                add(java.util.Calendar.DAY_OF_YEAR, 1)
                set(java.util.Calendar.HOUR_OF_DAY, 0)
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 1)
                set(java.util.Calendar.MILLISECOND, 0)
            }.timeInMillis
            kotlinx.coroutines.delay((nextMidnight - System.currentTimeMillis()).coerceAtLeast(1_000L))
        }
    }

    // Shared upstream flow that queries only chip-level and tracked jobs instead of the full jobs table.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val trackerJobsFlow: Flow<List<Job>> = chipLevelRepo.chipLevelData
        .map { it.keys }
        .distinctUntilChanged()
        .flatMapLatest { trackedIds -> jobRepository.getJobsForTracker(trackedIds) }

    private val sharedJobsAndChipData: Flow<Triple<List<Job>, Map<Long, ChipLevelInfo>, Long>> = combine(
        trackerJobsFlow,
        chipLevelRepo.chipLevelData,
        dailyTickFlow()
    ) { jobs, chipData, nowMs ->
        Triple(jobs, chipData, nowMs)
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).shareIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        replay = 1
    )

    private fun buildCandidateJobs(
        jobs: List<Job>,
        chipData: Map<Long, ChipLevelInfo>,
        ninetyDaysAgo: Long,
        includeAllHistoryForSearch: Boolean = false
    ): List<ChipLevelJobItem> {
        val result = ArrayList<ChipLevelJobItem>()
        for (job in jobs) {
            if (job.isDeleted) continue
            val atTechMech = isAtTechMech(job.status)
            val include = atTechMech || (
                chipData.containsKey(job.jobId) &&
                    (includeAllHistoryForSearch || job.lastModified >= ninetyDaysAgo)
                )
            if (!include) continue
            val info = chipData[job.jobId] ?: ChipLevelInfo(
                jobId = job.jobId,
                tmJobId = "",
                tmCost = 0,
                finalCost = 0,
                workDone = "",
                pickedUp = true,
                pickedUpAt = job.createdAt
            )
            result.add(ChipLevelJobItem(job, info))
        }
        return result
    }

    val techMechPipelineSummary: StateFlow<TechMechPipelineSummary> = sharedJobsAndChipData.map { (jobs, chipData, nowMs) ->
        val ninetyDaysAgo = nowMs - TRACKER_RECENT_DAYS * 24 * 60 * 60 * 1000L
        val candidateJobs = buildCandidateJobs(jobs, chipData, ninetyDaysAgo)

        val atTechMechJobs = candidateJobs.filter { isAtTechMech(it.job.status) }
        val backFromTechMechJobs = candidateJobs.filter { !isAtTechMech(it.job.status) }

        var needsFollowUp = 0
        var overdue = 0
        for (item in atTechMechJobs) {
            val since = item.info.pickedUpAt ?: item.job.createdAt
            when (TechMechStatusUtil.getFollowUpState(isAtTechMech = true, sinceMillis = since, now = nowMs)) {
                FollowUpState.NEEDS_FOLLOW_UP -> needsFollowUp++
                FollowUpState.OVERDUE -> overdue++
                FollowUpState.NONE -> {}
            }
        }

        val oldestJob = atTechMechJobs.minByOrNull { it.info.pickedUpAt ?: it.job.createdAt }
        val oldestDays = oldestJob?.let {
            TechMechStatusUtil.daysSince(it.info.pickedUpAt ?: it.job.createdAt, now = nowMs)
        } ?: 0

        val incompleteRecords = candidateJobs.count { it.info.tmJobId.isBlank() || it.info.tmCost == 0 }

        TechMechPipelineSummary(
            awaitingPickup = 0,
            atTechMech = atTechMechJobs.size,
            backInShop = backFromTechMechJobs.size,
            needsFollowUp = needsFollowUp,
            overdue = overdue,
            oldestPendingJobId = oldestJob?.job?.jobId,
            oldestPendingDays = oldestDays,
            incompleteRecords = incompleteRecords
        )
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        TechMechPipelineSummary(0, 0, 0, 0, 0, null, 0, 0)
    )

    val chipLevelJobsFlow: StateFlow<List<ChipLevelJobItem>> = combine(
        sharedJobsAndChipData,
        _searchQuery,
        _selectedFilter
    ) { (jobs, chipData, nowMs), query, filter ->
        val ninetyDaysAgo = nowMs - TRACKER_RECENT_DAYS * 24 * 60 * 60 * 1000L
        val hasSearchQuery = query.isNotBlank()
        val candidateJobs = buildCandidateJobs(jobs, chipData, ninetyDaysAgo, includeAllHistoryForSearch = hasSearchQuery)

        val filteredItems = candidateJobs.filter { item ->
            // Search logic
            val matchesSearch = query.isBlank() || 
                item.job.displayId.contains(query, ignoreCase = true) ||
                item.job.customerName.contains(query, ignoreCase = true) ||
                item.job.customerPhone.contains(query, ignoreCase = true) ||
                item.job.model.contains(query, ignoreCase = true) ||
                item.info.tmJobId.contains(query, ignoreCase = true)
                
            if (!matchesSearch) return@filter false

            val atTechMech = isAtTechMech(item.job.status)
            val since = item.info.pickedUpAt ?: item.job.createdAt
            val followUpState = TechMechStatusUtil.getFollowUpState(
                isAtTechMech = atTechMech,
                sinceMillis = since,
                now = nowMs
            )

            // Filter logic: All, At TechMech, Need follow-up, Overdue, Back from TechMech
            when (filter) {
                "At TechMech" -> atTechMech
                "Need follow-up", "Need Follow-up" -> atTechMech && followUpState == FollowUpState.NEEDS_FOLLOW_UP
                "Overdue" -> atTechMech && followUpState == FollowUpState.OVERDUE
                "Back from TechMech" -> !atTechMech
                else -> true // "All"
            }
        }

        // Sort: At TechMech jobs with the longest wait first, then Back from TechMech jobs by lastModified, newest first.
        val atTechMechList = filteredItems.filter { isAtTechMech(it.job.status) }
            .sortedBy { it.info.pickedUpAt ?: it.job.createdAt }
        val backFromTechMechList = filteredItems.filter { !isAtTechMech(it.job.status) }
            .sortedByDescending { it.job.lastModified }

        atTechMechList + backFromTechMechList
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun saveChipLevelDetails(
        jobId: Long,
        tmJobId: String,
        tmCost: Int,
        finalCost: Int,
        workDone: String,
        clearManualOverride: Boolean = false
    ) {
        viewModelScope.launch {
            try {
                saveChipLevelChargesUseCase.execute(
                    jobId = jobId,
                    tmJobId = tmJobId,
                    workDone = workDone,
                    tmCost = tmCost,
                    finalCost = finalCost,
                    clearManualOverride = clearManualOverride
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("ChipLevelViewModel", "Failed to save chip-level details for job $jobId", e)
            }
        }
    }
}
