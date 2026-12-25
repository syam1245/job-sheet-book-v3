package com.example.jobsheetbook.ui.viewmodel
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.jobsheetbook.data.local.AppPreferences
import com.example.jobsheetbook.data.local.entities.CustomerEntity
import com.example.jobsheetbook.data.local.entities.JobEventEntity
import com.example.jobsheetbook.data.local.ThemeMode
import com.example.jobsheetbook.data.mappers.toDomain
import com.example.jobsheetbook.data.repository.ChipLevelInfo
import com.example.jobsheetbook.data.repository.ChipLevelRepository
import com.example.jobsheetbook.data.repository.JobRepository
import com.example.jobsheetbook.data.repository.JobIdConflictException
import com.example.jobsheetbook.data.repository.NotificationStateRepository
import com.example.jobsheetbook.data.repository.PartsOrderRepository
import com.example.jobsheetbook.data.repository.PartsOrderState
import com.example.jobsheetbook.data.sync.SyncResult
import com.example.jobsheetbook.di.IoDispatcher
import com.example.jobsheetbook.domain.models.Job
import com.example.jobsheetbook.domain.models.JobStatus
import com.example.jobsheetbook.domain.models.WALK_IN_NAME
import com.example.jobsheetbook.domain.policy.StatusTransitionPolicy
import com.example.jobsheetbook.domain.policy.TransitionResult
import com.example.jobsheetbook.domain.policy.WarningLevel
import com.example.jobsheetbook.domain.usecase.GenerateReportUseCase
import com.example.jobsheetbook.domain.usecase.ManageJobUseCase
import com.example.jobsheetbook.ui.screens.chiplevel.components.TechMechEnquiryState
import com.example.jobsheetbook.util.CustomerScope
import com.example.jobsheetbook.util.DataExportManager
import com.example.jobsheetbook.util.ExportFormat
import com.example.jobsheetbook.util.ExportScope
import com.example.jobsheetbook.util.PhoneNormalizer
import com.example.jobsheetbook.util.TechMechEnquiryMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.*
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext





data class DashboardUiState(
    val searchQuery: String = "",
    val selectedStatusFilter: String? = null,
    val currentJobs: List<Job> = emptyList(),
    val filteredJobsCount: Int = 0,
    val totalJobsCount: Int = 0,
    val newestJobsCount: Int = 0,
    val oldJobsCount: Int = 0,
    val activeJobsCount: Int = 0,
    val receivedCount: Int = 0,
    val readyCount: Int = 0,
    val inProgressCount: Int = 0,
    val activeChipLevelCount: Int = 0,
    val returnCount: Int = 0,
    val deliveredCount: Int = 0,
    val urgentJobCount: Int = 0,
    val urgentJobs: List<Job> = emptyList(),
    val overdueJobs: List<Job> = emptyList()
)

data class JobFormUiState(
    val isEditing: Boolean = false,
    val editingJobId: Long? = null,
    val isQuickMode: Boolean = false,
    val originalPhoneWasBlank: Boolean = false,
    val hasTrackerRow: Boolean = false,
    val trackerFinalCost: Int = 0,
    val jobIdInput: String = "",
    val jobIdError: String? = null,
    val customerName: String = "",
    val customerNameEdited: Boolean = false,
    val customerPhone: String = "",
    val itemType: String = "Laptop",
    val make: String = "",
    val model: String = "",
    val serialNumber: String = "",
    val devicePassword: String = "",
    val remarks: String = "",
    val preselectedBrand: String? = null,
    val selectedBrand: String? = null,
    val showCustomBrand: Boolean = false,
    val preselectedComplaints: Set<String> = emptySet(),
    val preselectedCustomRemarks: String = "",
    val accessories: Map<String, Boolean> = emptyMap(),
    val jobTypes: List<String> = emptyList(),
    val dueDate: Long? = null,
    val pendingReason: String = "",
    val finalCost: Int = 0,
    val createdAtInput: Long? = null,
    val isDeliveredStatus: Boolean = false,
    val deliveredAtInput: Long? = null,
    val originalDeliveredAt: Long? = null,
    val capturedImageUris: List<Uri> = emptyList(),
    val lineItems: List<com.example.jobsheetbook.domain.models.LineItem> = emptyList(),
    val serviceCharge: Int = 0,
    val finalCostEdited: Boolean = false,
    val finalCostManualOverride: Boolean = false,
    val serviceChargeEdited: Boolean = false,
    val isChipLevelStatus: Boolean = false,
    val isTerminalStatus: Boolean = false,
    val isSaving: Boolean = false
) {
    val isFinalCostReadOnly: Boolean
        get() = false

    val shouldFinalCostFollowItems: Boolean
        get() = !finalCostEdited && !finalCostManualOverride && !(hasTrackerRow && trackerFinalCost > 0)

    val itemTotal: Int
        get() = com.example.jobsheetbook.domain.catalog.LineItemMath.calculateTotalWithServiceCharge(
            lineItems,
            serviceCharge
        )

    val hasAnyPricedItem: Boolean
        get() = lineItems.isNotEmpty() || serviceCharge > 0
}

data class JobPreviewUiState(
    val job: Job? = null,
    val events: List<JobEventEntity> = emptyList(),
    val partsState: PartsOrderState? = null,
    val chipLevelInfo: ChipLevelInfo? = null
)

data class ChipLevelJobItem(
    val job: Job,
    val info: ChipLevelInfo
)

data class TechMechPipelineSummary(
    val awaitingPickup: Int,
    val atTechMech: Int,
    val backInShop: Int,
    val needsFollowUp: Int,
    val overdue: Int,
    val oldestPendingJobId: Long?,
    val oldestPendingDays: Int,
    val incompleteRecords: Int
)

enum class DueDateStatus { NONE, NORMAL, URGENT, TODAY, OVERDUE }


@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class JobViewModel @Inject constructor(
    private val repository: JobRepository,
    private val chipLevelRepo: ChipLevelRepository,
    private val appPreferences: AppPreferences,
    private val notificationStateRepo: NotificationStateRepository,
    private val partsOrderRepo: PartsOrderRepository,
    private val dataExportManager: DataExportManager,
    private val manageJobUseCase: ManageJobUseCase,
    private val generateReportUseCase: GenerateReportUseCase,
    private val transitionPolicy: StatusTransitionPolicy,
    @IoDispatcher private val dispatcher: CoroutineDispatcher
) : ViewModel() {

    val themeMode: StateFlow<ThemeMode> = appPreferences.themeMode

    fun setThemeMode(mode: ThemeMode) {
        appPreferences.setThemeMode(mode)
    }

    private val _dashboardUiState = MutableStateFlow(DashboardUiState())
    val dashboardUiState = _dashboardUiState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    private val _selectedStatusFilter = MutableStateFlow<String?>(null)
    private val _refreshTrigger = MutableStateFlow(0)
    private val _jobsLimit = MutableStateFlow(appPreferences.getDashboardScrollState().jobsLimit)

    val jobsLimit: StateFlow<Int> = _jobsLimit.asStateFlow()

    fun getSavedDashboardScrollState() = appPreferences.getDashboardScrollState()

    fun saveDashboardScrollState(index: Int, offset: Int) {
        if (_searchQuery.value.isBlank()) {
            appPreferences.setDashboardScrollState(index, offset, _jobsLimit.value)
        }
    }

    fun clearDashboardScrollState() {
        appPreferences.clearDashboardScrollState()
    }

    init {
        viewModelScope.launch {
            try {
                combine(
                    _searchQuery.debounce(300),
                    _selectedStatusFilter,
                    _jobsLimit,
                    _refreshTrigger
                ) { query, status, limit, _ ->
                    val searchKey = PhoneNormalizer.normalizeSearchQuery(query)
                    repository.getJobsWithLimit(query = searchKey, status = status, limit = limit)
                }.flatMapLatest { it }
                .catch { e -> android.util.Log.e("JobViewModel", "Error collecting jobsWithLimit", e) }
                .collect { jobs ->
                    _dashboardUiState.update { it.copy(currentJobs = jobs) }
                }
            } catch (e: Exception) {
                android.util.Log.e("JobViewModel", "Failed jobsWithLimit launch", e)
            }
        }

        viewModelScope.launch {
            try {
                combine(
                    _searchQuery.debounce(300),
                    _selectedStatusFilter,
                    _refreshTrigger
                ) { query, status, _ ->
                    val searchKey = PhoneNormalizer.normalizeSearchQuery(query)
                    repository.getFilteredJobsCount(query = searchKey, status = status)
                }.flatMapLatest { it }
                .catch { e -> android.util.Log.e("JobViewModel", "Error collecting filteredJobsCount", e) }
                .collect { count ->
                    _dashboardUiState.update { it.copy(filteredJobsCount = count) }
                }
            } catch (e: Exception) {
                android.util.Log.e("JobViewModel", "Failed filteredJobsCount launch", e)
            }
        }

        viewModelScope.launch {
            try {
                _refreshTrigger.flatMapLatest { repository.getDashboardSummaryCounts() }
                    .catch { e -> android.util.Log.e("JobViewModel", "Error collecting dashboard summary counts", e) }
                    .collect { counts ->
                        _dashboardUiState.update { state ->
                            state.copy(
                                totalJobsCount = counts.totalCount,
                                activeJobsCount = counts.activeCount,
                                receivedCount = counts.receivedCount,
                                readyCount = counts.readyCount,
                                inProgressCount = counts.inProgressCount,
                                activeChipLevelCount = counts.chipLevelCount,
                                returnCount = counts.returnCount,
                                deliveredCount = counts.deliveredCount,
                                newestJobsCount = counts.newestCount,
                                oldJobsCount = counts.oldJobsCount
                            )
                        }
                    }
            } catch (e: Exception) {
                android.util.Log.e("JobViewModel", "Failed getDashboardSummaryCounts launch", e)
            }
        }
        viewModelScope.launch {
            try {
                _refreshTrigger.flatMapLatest { repository.getUrgentJobCount() }
                    .catch { e -> android.util.Log.e("JobViewModel", "Error collecting urgent job count", e) }
                    .collect { count ->
                        _dashboardUiState.update { it.copy(urgentJobCount = count) }
                    }
            } catch (e: Exception) {
                android.util.Log.e("JobViewModel", "Failed getUrgentJobCount launch", e)
            }
        }
        viewModelScope.launch {
            try {
                _refreshTrigger.flatMapLatest { repository.getUrgentJobs() }
                    .catch { e -> android.util.Log.e("JobViewModel", "Error collecting urgent jobs", e) }
                    .collect { jobs ->
                        _dashboardUiState.update { it.copy(urgentJobs = jobs) }
                    }
            } catch (e: Exception) {
                android.util.Log.e("JobViewModel", "Failed getUrgentJobs launch", e)
            }
        }
        viewModelScope.launch {
            try {
                _refreshTrigger.flatMapLatest { repository.getOverdueJobs() }
                    .catch { e -> android.util.Log.e("JobViewModel", "Error collecting overdue jobs", e) }
                    .collect { jobs ->
                        _dashboardUiState.update { it.copy(overdueJobs = jobs) }
                    }
            } catch (e: Exception) {
                android.util.Log.e("JobViewModel", "Failed getOverdueJobs launch", e)
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        val changed = _searchQuery.value != query
        _searchQuery.value = query
        if (changed) {
            _jobsLimit.value = 20
            appPreferences.clearDashboardScrollState()
        }
        _dashboardUiState.update { it.copy(searchQuery = query) }
    }

    fun onStatusFilterChange(status: String?) {
        val changed = _selectedStatusFilter.value != status
        _selectedStatusFilter.value = status
        if (changed) {
            _jobsLimit.value = 20
            appPreferences.clearDashboardScrollState()
        }
        _dashboardUiState.update { it.copy(selectedStatusFilter = status) }
    }

    private val _techMechEnquiryState = MutableStateFlow<TechMechEnquiryState?>(null)
    val techMechEnquiryState: StateFlow<TechMechEnquiryState?> = _techMechEnquiryState.asStateFlow()

    fun onJobCardLongClick(job: Job, labels: TechMechEnquiryMessage.Labels = TechMechEnquiryMessage.Labels()) {
        val status = JobStatus.fromString(job.rawStatus)
        val isChipLevel = status == JobStatus.CHIP_LEVEL ||
                status == JobStatus.SENT_OUT ||
                status == JobStatus.RETURNED_AWAITING_DELIVERY
        if (!isChipLevel) return

        launchSafe {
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

    fun loadMoreJobs() {
        _jobsLimit.value += 20
    }

    fun resetJobsLimit() {
        _jobsLimit.value = 20
    }

    fun calculateTechMechDeadline(customerDueDate: Long): Long {
        return customerDueDate - (2 * 24 * 60 * 60 * 1000L) // 2 days before
    }

    fun getDueDateStatus(dueDate: Long?): DueDateStatus {
        if (dueDate == null) return DueDateStatus.NONE
        
        // Normalize times to midnight to ignore time of day for "today" calculation
        val calDue = java.util.Calendar.getInstance().apply { 
            timeInMillis = dueDate
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val calToday = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        
        val daysUntilDue = kotlin.math.round((calDue.timeInMillis - calToday.timeInMillis).toDouble() / (24 * 60 * 60 * 1000L)).toLong()
        
        return when {
            daysUntilDue < 0 -> DueDateStatus.OVERDUE
            daysUntilDue == 0L -> DueDateStatus.TODAY
            daysUntilDue in 1..2 -> DueDateStatus.URGENT
            else -> DueDateStatus.NORMAL
        }
    }


    val lastSyncTime: StateFlow<Long?> = repository.lastSyncTime

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()
    private val activeSyncCount = java.util.concurrent.atomic.AtomicInteger(0)

    private val _syncResult = MutableStateFlow<SyncResult?>(null)
    val syncResult: StateFlow<SyncResult?> = _syncResult.asStateFlow()

    fun triggerManualSync() {
        launchSafe {
            val result = performSyncInternal()
            if (result.success) {
                runMigration2IfNeeded()
            }
        }
    }

    private suspend fun performSyncInternal(): SyncResult {
        activeSyncCount.incrementAndGet()
        _isSyncing.value = true
        return try {
            val result = try {
                repository.performManualSync()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                SyncResult(success = false, message = e.message ?: "Sync failed")
            }
            _syncResult.value = result
            _refreshTrigger.update { it + 1 }
            result
        } finally {
            if (activeSyncCount.decrementAndGet() <= 0) {
                activeSyncCount.set(0)
                _isSyncing.value = false
            }
        }
    }

    private suspend fun runMigration2IfNeeded() {
        if (notificationStateRepo.hasCompletedMigration(2)) return
        try {
            val legacyCount = repository.countLegacyVendorStatusJobs()
            android.util.Log.d("VENDOR_CLEANUP", "Legacy vendor status count: $legacyCount")

            // Use the actual delivery/return event date where available.
            val cutoff = System.currentTimeMillis() - (365L * 24 * 60 * 60 * 1000)
            repository.unarchiveRecentDelivered(cutoff)

            if (legacyCount > 0) {
                val jobs = repository.getAllJobs().first()
                jobs.filter { it.rawStatus.equals("Sent Out", ignoreCase = true) || it.rawStatus.equals("Returned - Awaiting Delivery", ignoreCase = true) }
                    .forEach { summaryJob ->
                        // Load full job with devicePassword so migrating status never clears stored credentials.
                        val fullJob = repository.getJobById(summaryJob.jobId) ?: return@forEach
                        val normalizedStatus = if (summaryJob.rawStatus.equals("Returned - Awaiting Delivery", ignoreCase = true)) {
                            // Device has already returned to the shop; do not classify it as still at TechMech.
                            JobStatus.READY to "Ready"
                        } else {
                            JobStatus.CHIP_LEVEL to "Chip-Level"
                        }
                        manageJobUseCase.updateJob(fullJob.copy(status = normalizedStatus.first, rawStatus = normalizedStatus.second))
                    }
            }
            notificationStateRepo.markMigrationComplete(2)
        } catch (e: Exception) {
            android.util.Log.e("JobViewModel", "Error in migration 2 cleanup", e)
        }
    }
    private val _jobFormUiState = MutableStateFlow(JobFormUiState())
    val jobFormUiState = _jobFormUiState.asStateFlow()

    private val coroutineExceptionHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
        android.util.Log.e("JobViewModel", "Unhandled coroutine error caught safely", throwable)
    }

    private fun launchSafe(
        context: kotlin.coroutines.CoroutineContext = kotlin.coroutines.EmptyCoroutineContext,
        block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit
    ) = viewModelScope.launch(coroutineExceptionHandler + context, block = block)

    init {
        // When DB is initially empty (e.g. fresh install, cleared storage), automatically sync from cloud
        // before running one-time Migration 2 so pulled legacy jobs are also migrated.
        viewModelScope.launch(dispatcher + coroutineExceptionHandler) {
            var initialSyncSucceeded = true
            try {
                val totalCount = repository.getTotalJobsCount().first()
                if (totalCount == 0) {
                    android.util.Log.d("JobViewModel", "Local DB is empty; initiating automatic initial sync from Firestore")
                    initialSyncSucceeded = performSyncInternal().success
                }
            } catch (e: Exception) {
                android.util.Log.e("JobViewModel", "Error checking total count on startup", e)
            }
            if (initialSyncSucceeded) {
                runMigration2IfNeeded()
            }
        }


        _jobFormUiState.map { it.customerPhone }
            .distinctUntilChanged()
            .debounce(500)
            .catch { e -> android.util.Log.e("JobViewModel", "customerPhone flow error", e) }
            .onEach { phone ->
                try {
                    val currentState = _jobFormUiState.value
                    if (currentState.isEditing || currentState.customerNameEdited) {
                        return@onEach
                    }
                    val norm = PhoneNormalizer.normalize(phone)
                    val resolvedName = if (norm is PhoneNormalizer.Result.Valid) {
                        repository.getCustomerByPhone(norm.stored)?.name ?: ""
                    } else {
                        ""
                    }
                    _jobFormUiState.update { state ->
                        if (state.isEditing || state.customerNameEdited || state.customerPhone != phone) state
                        else state.copy(customerName = resolvedName)
                    }
                } catch (e: Exception) {
                    android.util.Log.e("JobViewModel", "Error resolving customer by phone", e)
                }
            }.launchIn(viewModelScope)
            
        _jobFormUiState.map { it.jobIdInput }
            .distinctUntilChanged()
            .debounce(500)
            .catch { e -> android.util.Log.e("JobViewModel", "jobIdInput flow error", e) }
            .onEach { idStr ->
                try {
                    val currentState = _jobFormUiState.value
                    if (idStr.isNotBlank()) {
                        val id = parseDbJobId(idStr)
                        val isEditingSameId = currentState.isEditing && id != null && id == currentState.editingJobId
                        val errorMsg = if (id != null) {
                            when {
                                id <= 0L ->
                                    "Job ID must be greater than zero"
                                isEditingSameId -> null
                                repository.isPermanentlyDeleted(id) ->
                                    "This Job ID was permanently deleted and cannot be reused"
                                repository.getJobByIdIncludingDeleted(id) != null ->
                                    "Job ID already exists"
                                else -> null
                            }
                        } else if (repository.isDisplayJobIdTaken(idStr.trim(), excludeJobId = if (currentState.isEditing) currentState.editingJobId else null)) {
                            "Job number already exists"
                        } else null
                        // Guard against stale async lookup overwriting newer input or edit mode.
                        _jobFormUiState.update { latest ->
                            if (latest.isEditing == currentState.isEditing && latest.jobIdInput == idStr) {
                                latest.copy(jobIdError = errorMsg)
                            } else {
                                latest
                            }
                        }
                    } else {
                        _jobFormUiState.update { latest ->
                            if (latest.jobIdInput == idStr) latest.copy(jobIdError = null) else latest
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.e("JobViewModel", "Error checking duplicate jobId", e)
                }
            }.launchIn(viewModelScope)
    }

    
    private object UninitializedFormKey
    private var initializedFormKey: Any? = UninitializedFormKey

    fun ensureFormInitialized(jobId: Long?) {
        if (initializedFormKey == jobId) return
        initializedFormKey = jobId
        if (jobId != null) {
            loadJobForEditing(jobId)
        } else {
            resetForm()
        }
    }

    fun setQuickMode(enabled: Boolean) {
        _jobFormUiState.update { it.copy(isQuickMode = enabled) }
    }

    fun isFormValid(uiState: JobFormUiState = _jobFormUiState.value): Boolean {
        val phoneResult = PhoneNormalizer.normalize(uiState.customerPhone)
        val isOptionalContact = uiState.isQuickMode || (uiState.isEditing && uiState.originalPhoneWasBlank)
        val isContactValid = if (isOptionalContact) {
            phoneResult is PhoneNormalizer.Result.Blank || phoneResult is PhoneNormalizer.Result.Valid
        } else {
            phoneResult is PhoneNormalizer.Result.Valid && uiState.customerName.trim().isNotBlank()
        }
        return isContactValid && uiState.jobIdInput.isNotBlank() && uiState.jobIdError == null
    }

    private var initialFormState: JobFormUiState? = null

    fun hasUnsavedFormChanges(current: JobFormUiState = _jobFormUiState.value): Boolean {
        val initial = initialFormState
        if (initial == null) {
            return current.jobIdInput.isNotBlank() ||
                current.customerPhone.isNotBlank() ||
                current.customerName.isNotBlank() ||
                current.make.isNotBlank() ||
                current.model.isNotBlank() ||
                current.serialNumber.isNotBlank() ||
                current.devicePassword.isNotBlank() ||
                current.remarks.isNotBlank() ||
                current.pendingReason.isNotBlank() ||
                current.capturedImageUris.isNotEmpty() ||
                current.lineItems.isNotEmpty() ||
                current.serviceCharge > 0 ||
                current.finalCost > 0 ||
                current.preselectedComplaints.isNotEmpty() ||
                current.jobTypes.isNotEmpty() ||
                current.dueDate != null ||
                current.accessories.values.any { it }
        }
        return current.jobIdInput != initial.jobIdInput ||
            current.customerPhone != initial.customerPhone ||
            current.customerName != initial.customerName ||
            current.itemType != initial.itemType ||
            current.make != initial.make ||
            current.model != initial.model ||
            current.serialNumber != initial.serialNumber ||
            current.devicePassword != initial.devicePassword ||
            current.remarks != initial.remarks ||
            current.pendingReason != initial.pendingReason ||
            current.capturedImageUris != initial.capturedImageUris ||
            current.lineItems != initial.lineItems ||
            current.serviceCharge != initial.serviceCharge ||
            current.finalCost != initial.finalCost ||
            current.finalCostManualOverride != initial.finalCostManualOverride ||
            current.preselectedComplaints != initial.preselectedComplaints ||
            current.jobTypes != initial.jobTypes ||
            current.dueDate != initial.dueDate ||
            current.accessories != initial.accessories ||
            current.createdAtInput != initial.createdAtInput ||
            current.deliveredAtInput != initial.deliveredAtInput
    }

    fun onJobIdChange(id: String) {
        // Allow alphanumeric (digital ID format) or numeric
        _jobFormUiState.update { it.copy(jobIdInput = id, jobIdError = null) }
    }

    fun onCustomerPhoneChange(phone: String) {
        _jobFormUiState.update { it.copy(customerPhone = phone) }
    }

    fun onCustomerNameChange(name: String) {
        _jobFormUiState.update {
            it.copy(
                customerName = name,
                customerNameEdited = name.isNotBlank()
            )
        }
    }

    fun onMakeChange(text: String) {
        _jobFormUiState.update { it.copy(make = text) }
    }

    /**
     * Called whenever the user selects a new Item Type from the dropdown.
     * Resets the Make field so a stale brand from a different device type
     * is never accidentally saved.
     */
    fun onItemTypeChange(type: String) {
        _jobFormUiState.update { 
            it.copy(
                itemType = type,
                make = "",
                preselectedBrand = null,
                selectedBrand = null,
                showCustomBrand = false
            )
        }
    }

    fun onBrandChipSelect(brand: String) {
        _jobFormUiState.update {
            it.copy(
                selectedBrand = brand,
                showCustomBrand = brand == "Others",
                make = if (brand == "Others") "" else brand
            )
        }
    }

    fun onModelChange(text: String) {
        _jobFormUiState.update { it.copy(model = text) }
    }

    fun onSerialNumberChange(text: String) {
        _jobFormUiState.update { it.copy(serialNumber = text.uppercase(Locale.ROOT)) }
    }

    fun onDevicePasswordChange(text: String) {
        _jobFormUiState.update { it.copy(devicePassword = text) }
    }

    fun onRemarksChange(text: String) {
        _jobFormUiState.update { it.copy(remarks = text) }
    }

    fun onJobTypesChange(types: List<String>) {
        _jobFormUiState.update { it.copy(jobTypes = types) }
    }

    fun onDueDateChange(date: Long?) {
        _jobFormUiState.update { it.copy(dueDate = date) }
    }

    fun onCreatedAtChange(date: Long) {
        _jobFormUiState.update { it.copy(createdAtInput = date) }
    }

    fun onDeliveredAtChange(date: Long) {
        _jobFormUiState.update { it.copy(deliveredAtInput = date) }
    }

    fun onPendingReasonChange(reason: String) {
        _jobFormUiState.update { it.copy(pendingReason = reason) }
    }

    fun onFinalCostChange(cost: String) {
        val digits = cost.filter { ch -> ch.isDigit() }
        val parsedCost = if (digits.isEmpty()) {
            0
        } else {
            digits.toLongOrNull()?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt() ?: Int.MAX_VALUE
        }
        _jobFormUiState.update { state ->
            state.copy(
                finalCost = parsedCost,
                finalCostEdited = true,
                finalCostManualOverride = state.finalCostManualOverride || (state.hasTrackerRow && state.trackerFinalCost > 0)
            )
        }
    }

    fun setFinalCostManualOverride(enabled: Boolean) {
        _jobFormUiState.update { state ->
            if (enabled) {
                state.copy(
                    finalCostManualOverride = true,
                    finalCostEdited = true
                )
            } else {
                when {
                    state.hasTrackerRow && state.trackerFinalCost > 0 -> {
                        state.copy(
                            finalCost = state.trackerFinalCost,
                            finalCostManualOverride = false,
                            finalCostEdited = if (state.lineItems.isNotEmpty()) state.trackerFinalCost != state.itemTotal else true
                        )
                    }
                    state.hasAnyPricedItem -> {
                        state.copy(
                            finalCost = state.itemTotal,
                            finalCostManualOverride = false,
                            finalCostEdited = false
                        )
                    }
                    else -> {
                        state.copy(finalCostManualOverride = false)
                    }
                }
            }
        }
    }

    fun resetFinalCostToTotal() {
        _jobFormUiState.update { state ->
            state.copy(
                finalCost = state.itemTotal,
                finalCostEdited = false,
                finalCostManualOverride = false
            )
        }
    }

    fun addLineItem(item: com.example.jobsheetbook.domain.models.LineItem) {
        _jobFormUiState.update { state ->
            val newItems = state.lineItems + item
            val newServiceCharge = if (state.serviceChargeEdited) {
                state.serviceCharge
            } else {
                com.example.jobsheetbook.domain.catalog.LineItemMath.defaultServiceCharge(newItems)
            }
            val total = com.example.jobsheetbook.domain.catalog.LineItemMath.calculateTotalWithServiceCharge(
                newItems,
                newServiceCharge
            )
            state.copy(
                lineItems = newItems,
                serviceCharge = newServiceCharge,
                finalCost = if (state.shouldFinalCostFollowItems) total else state.finalCost
            )
        }
    }

    fun removeLineItem(index: Int) {
        _jobFormUiState.update { state ->
            if (index !in state.lineItems.indices) return@update state
            val newItems = state.lineItems.toMutableList().apply { removeAt(index) }
            val newServiceCharge = if (newItems.isEmpty() && !state.serviceChargeEdited) {
                0
            } else if (state.serviceChargeEdited) {
                state.serviceCharge
            } else {
                com.example.jobsheetbook.domain.catalog.LineItemMath.defaultServiceCharge(newItems)
            }
            val total = com.example.jobsheetbook.domain.catalog.LineItemMath.calculateTotalWithServiceCharge(
                newItems,
                newServiceCharge
            )
            state.copy(
                lineItems = newItems,
                serviceCharge = newServiceCharge,
                finalCost = if (state.shouldFinalCostFollowItems) total else state.finalCost
            )
        }
    }

    fun updateLineItem(index: Int, updated: com.example.jobsheetbook.domain.models.LineItem) {
        _jobFormUiState.update { state ->
            if (index !in state.lineItems.indices) return@update state
            val newItems = state.lineItems.toMutableList().apply { set(index, updated) }
            val newServiceCharge = if (state.serviceChargeEdited) {
                state.serviceCharge
            } else {
                com.example.jobsheetbook.domain.catalog.LineItemMath.defaultServiceCharge(newItems)
            }
            val total = com.example.jobsheetbook.domain.catalog.LineItemMath.calculateTotalWithServiceCharge(
                newItems,
                newServiceCharge
            )
            state.copy(
                lineItems = newItems,
                serviceCharge = newServiceCharge,
                finalCost = if (state.shouldFinalCostFollowItems) total else state.finalCost
            )
        }
    }

    fun onServiceChargeChange(charge: Int) {
        _jobFormUiState.update { state ->
            val newCharge = charge.coerceAtLeast(0)
            val total = com.example.jobsheetbook.domain.catalog.LineItemMath.calculateTotalWithServiceCharge(
                state.lineItems,
                newCharge
            )
            state.copy(
                serviceCharge = newCharge,
                serviceChargeEdited = true,
                finalCost = if (state.shouldFinalCostFollowItems) total else state.finalCost
            )
        }
    }

    fun addCapturedImage(uri: Uri) {
        _jobFormUiState.update { it.copy(capturedImageUris = it.capturedImageUris + uri) }
    }

    fun onAccessoriesChange(accessories: Map<String, Boolean>) {
        _jobFormUiState.update { it.copy(accessories = accessories) }
    }

    private var loadJobForEditingJob: kotlinx.coroutines.Job? = null

    fun loadJobForEditing(jobId: Long) {
        nextIdPreviewJob?.cancel()
        loadJobForEditingJob?.cancel()
        loadJobForEditingJob = viewModelScope.launch(dispatcher + coroutineExceptionHandler) {
            val job = repository.getJobById(jobId)
            if (job == null) {
                resetForm(fetchNextId = false)
                return@launch
            }
            run {
                val currentMakes = com.example.jobsheetbook.data.local.makesForItemType(job.itemType)
                val knownBrand = currentMakes.firstOrNull { it.equals(job.make, ignoreCase = true) && it != "Others" }
                val preBrand = knownBrand ?: if (job.make.isNotBlank()) "Others" else null

                val rawRemarks = job.remarks
                val pipeIndex = rawRemarks.indexOf(" | ")
                val complaints: Set<String>
                val customRem: String
                if (pipeIndex != -1) {
                    val chipPart = rawRemarks.substring(0, pipeIndex)
                    val freePart = rawRemarks.substring(pipeIndex + 3)
                    complaints = chipPart.split(",").map { it.trim() }
                        .filter { it in com.example.jobsheetbook.data.local.COMMON_COMPLAINTS }.toSet()
                    customRem = freePart
                } else {
                    val segments = rawRemarks.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    complaints = segments.filter { it in com.example.jobsheetbook.data.local.COMMON_COMPLAINTS }.toSet()
                    customRem = segments.filter { it !in com.example.jobsheetbook.data.local.COMMON_COMPLAINTS }.joinToString(", ")
                }

                val originalPhoneWasBlank = job.customerPhone.isBlank()
                val displayCustomerName = if (originalPhoneWasBlank && job.customerName == WALK_IN_NAME) "" else job.customerName
                val trackerInfo = chipLevelRepo.getChipLevelInfo(jobId)
                val hasTrackerRow = trackerInfo != null
                val trackerFinalCost = trackerInfo?.finalCost ?: 0
                val resolvedFinalCost = com.example.jobsheetbook.util.CostUtil.resolveFinalCost(
                    jobFinalCost = job.finalCost,
                    trackerFinalCost = trackerInfo?.finalCost,
                    isManualOverride = job.finalCostManualOverride
                )
                val isTerminal = job.rawStatus in listOf("Delivered", "Return")
                val isDelivered = job.status == JobStatus.DELIVERED
                val latestDeliveredAt = if (isDelivered) {
                    repository.getLatestDeliveredEvent(jobId)?.timestamp
                } else null
                val isChipLevel = job.status == JobStatus.CHIP_LEVEL ||
                    job.status == JobStatus.SENT_OUT ||
                    job.status == JobStatus.RETURNED_AWAITING_DELIVERY

                val scItem = job.lineItems.firstOrNull { it.kind == com.example.jobsheetbook.domain.models.LineItemKind.SERVICE_CHARGE }
                val regularLineItems = job.lineItems.filter { it.kind != com.example.jobsheetbook.domain.models.LineItemKind.SERVICE_CHARGE }
                val scAmount = scItem?.unitPrice ?: 0
                val total = com.example.jobsheetbook.domain.catalog.LineItemMath.calculateTotal(job.lineItems)

                val loadedItems: List<com.example.jobsheetbook.domain.models.LineItem>
                val loadedSc: Int
                val fcEdited: Boolean
                val scEdited: Boolean
                val freeText: String

                if (job.lineItems.isNotEmpty()) {
                    loadedItems = regularLineItems
                    loadedSc = scAmount
                    fcEdited = job.finalCostManualOverride || (hasTrackerRow && trackerFinalCost > 0) || (resolvedFinalCost != total)
                    scEdited = true
                    freeText = com.example.jobsheetbook.domain.catalog.RemarksBuilder.parseFreeText(
                        job.remarks,
                        hasLineItems = regularLineItems.isNotEmpty()
                    )
                } else {
                    loadedItems = emptyList()
                    loadedSc = 0
                    fcEdited = job.finalCostManualOverride || resolvedFinalCost > 0
                    scEdited = false
                    freeText = com.example.jobsheetbook.domain.catalog.RemarksBuilder.parseFreeText(job.remarks, hasLineItems = false)
                }

                _jobFormUiState.update { state ->
                    val loaded = state.copy(
                        isEditing = true,
                        editingJobId = jobId,
                        isQuickMode = false,
                        originalPhoneWasBlank = originalPhoneWasBlank,
                        hasTrackerRow = hasTrackerRow,
                        trackerFinalCost = trackerFinalCost,
                        isChipLevelStatus = isChipLevel,
                        isTerminalStatus = isTerminal,
                        jobIdInput = job.displayId,
                        jobIdError = null,
                        customerPhone = PhoneNormalizer.formatForDisplay(job.customerPhone),
                        customerName = displayCustomerName,
                        customerNameEdited = displayCustomerName.isNotBlank(),
                        itemType = job.itemType,
                        make = job.make,
                        model = job.model,
                        serialNumber = job.serialNumber,
                        devicePassword = job.devicePassword,
                        remarks = freeText,
                        preselectedBrand = preBrand,
                        selectedBrand = preBrand,
                        showCustomBrand = preBrand == "Others",
                        preselectedComplaints = complaints,
                        preselectedCustomRemarks = freeText,
                        accessories = job.accessories,
                        capturedImageUris = job.imagePaths.map { Uri.parse(it) },
                        jobTypes = job.jobTypes,
                        dueDate = job.dueDate,
                        pendingReason = job.pendingReason,
                        finalCost = resolvedFinalCost,
                        createdAtInput = job.createdAt,
                        isDeliveredStatus = isDelivered,
                        deliveredAtInput = latestDeliveredAt,
                        originalDeliveredAt = latestDeliveredAt,
                        lineItems = loadedItems,
                        serviceCharge = loadedSc,
                        finalCostEdited = fcEdited,
                        finalCostManualOverride = job.finalCostManualOverride,
                        serviceChargeEdited = scEdited
                    )
                    initialFormState = loaded
                    loaded
                }
            }
        }
    }

    fun deleteJob(jobId: Long, onComplete: () -> Unit = {}) {
        launchSafe {
            manageJobUseCase.deleteJob(jobId)
            _refreshTrigger.update { it + 1 }
            onComplete()
        }
    }

    fun getDeletedJobs(query: String): Flow<List<Job>> =
        repository.getDeletedJobs(PhoneNormalizer.normalizeSearchQuery(query))

    fun restoreDeletedJob(jobId: Long, onComplete: (Boolean) -> Unit = {}) {
        launchSafe {
            val restored = repository.restoreDeletedJob(jobId)
            if (restored) {
                chipLevelRepo.getTombstones().firstOrNull { it.jobId == jobId }?.let { tombstone ->
                    val restoredInfo = tombstone.copy(isDeleted = false)
                    repository.enqueueChipUpload(jobId)
                    chipLevelRepo.saveChipLevelInfo(restoredInfo)
                    val updatedInfo = chipLevelRepo.getChipLevelInfo(jobId) ?: restoredInfo
                    repository.uploadChipLevelInfo(updatedInfo)
                }
                _refreshTrigger.update { it + 1 }
            }
            onComplete(restored)
        }
    }

    fun permanentlyDeleteJob(jobId: Long, onComplete: (Boolean) -> Unit = {}) {
        launchSafe {
            val deleted = repository.permanentlyDeleteJob(jobId)
            if (deleted) {
                chipLevelRepo.permanentlyDeleteChipLevelInfo(jobId)
                partsOrderRepo.clearState(jobId)
                _refreshTrigger.update { it + 1 }
            }
            onComplete(deleted)
        }
    }

    suspend fun getJobById(jobId: Long): Job? {
        return repository.getJobById(jobId)
    }

    fun getJobByIdFlow(jobId: Long): Flow<Job?> {
        return repository.getJobByIdFlow(jobId)
    }

    fun getJobEvents(jobId: Long): Flow<List<JobEventEntity>> {
        return repository.getEventsForJob(jobId)
    }

    fun getJobPreviewUiState(jobId: Long): Flow<JobPreviewUiState> {
        return combine(
            getJobByIdFlow(jobId),
            getJobEvents(jobId),
            chipLevelRepo.chipLevelData,
            partsOrderRepo.partsData
        ) { job, events, chipData, partsData ->
            JobPreviewUiState(
                job = job,
                events = events,
                partsState = partsData[jobId],
                chipLevelInfo = chipData[jobId]
            )
        }
    }

    private val _pendingStatusTransition = MutableStateFlow<PendingStatusTransition?>(null)
    val pendingStatusTransition = _pendingStatusTransition.asStateFlow()

    private val _uiEvents = kotlinx.coroutines.channels.Channel<JobUiEvent>(kotlinx.coroutines.channels.Channel.BUFFERED)
    val uiEvents = _uiEvents.receiveAsFlow()

    fun updateJobStatus(job: Job, newStatus: String, note: String = "") {
        if (job.isDeleted) return
        val targetStatus = JobStatus.fromString(newStatus)
        if (targetStatus == JobStatus.UNKNOWN) {
            android.util.Log.w("JobViewModel", "Ignored transition to unknown status: '$newStatus'")
            return
        }
        if (targetStatus == job.status) {
            if (targetStatus == JobStatus.CHIP_LEVEL) {
                launchSafe(dispatcher) {
                    val existing = chipLevelRepo.getChipLevelInfo(job.jobId)
                    _uiEvents.send(resolveChipLevelPrefill(job, existing))
                }
            }
            return
        }
        launchSafe(dispatcher) {
            val chipInfo = chipLevelRepo.getChipLevelInfo(job.jobId)
            val result = transitionPolicy.evaluate(
                job = job,
                newStatus = targetStatus,
                trackerFinalCost = chipInfo?.finalCost
            )

            when (result) {
                is TransitionResult.Allowed -> {
                    executeJobStatusUpdate(job, newStatus, note, false)
                }
                is TransitionResult.Warn -> {
                    _pendingStatusTransition.value = PendingStatusTransition(
                        jobId = job.jobId,
                        from = job.status,
                        to = targetStatus,
                        level = result.level,
                        reasons = result.reasons,
                        note = note
                    )
                }
            }
        }
    }

    fun confirmStatusTransition() {
        val pending = _pendingStatusTransition.getAndUpdate { null } ?: return
        launchSafe(dispatcher) {
            val currentJob = repository.getJobById(pending.jobId)
            if (currentJob == null) {
                return@launchSafe
            }
            
            if (currentJob.status != pending.from) {
                // The status changed underneath us via sync, discard and re-evaluate
                updateJobStatus(currentJob, pending.to.value, pending.note)
                return@launchSafe
            }
            
            executeJobStatusUpdate(
                job = currentJob,
                newStatus = pending.to.value,
                note = pending.note,
                isOverride = pending.level == WarningLevel.STRONG
            )
        }
    }

    fun cancelStatusTransition() {
        _pendingStatusTransition.value = null
    }

    private suspend fun executeJobStatusUpdate(job: Job, newStatus: String, note: String, isOverride: Boolean) {
        if (job.isDeleted) return
        val statusEnum = JobStatus.fromString(newStatus)
        val isTerminal = statusEnum == JobStatus.DELIVERED || statusEnum == JobStatus.RETURN
        val updatedJob = job.copy(
            status = JobStatus.fromString(newStatus),
            rawStatus = newStatus,
            isArchived = if (isTerminal) job.isArchived else false
        )
        val baseMessage = when (newStatus) {
            "Received" -> "Received (Reception date & time)"
            "Work in-progress" -> "Work in-progress"
            "Chip-Level" -> "Chip-Level (Status change date & time)"
            "Ready" -> "Ready"
            "Pending" -> "Pending"
            "Delivered" -> "Delivered (Final handover date & time)"
            "Return" -> "Return"
            else -> "Status changed to '$newStatus'"
        }

        val eventDescriptionBase = if (note.isBlank()) {
            baseMessage
        } else {
            "$baseMessage. Note: $note"
        }

        val finalDescription = if (isOverride) {
            POLICY_OVERRIDE_PREFIX + eventDescriptionBase
        } else {
            eventDescriptionBase
        }

        val statusEvent = com.example.jobsheetbook.data.local.entities.JobEventEntity(
            jobId = job.jobId,
            eventType = "STATUS_CHANGE",
            description = finalDescription
        )

        val updated = manageJobUseCase.updateJobWithEvent(updatedJob, statusEvent)
        if (!updated) return
        notificationStateRepo.resetState(job.jobId)

        if (newStatus.equals("Delivered", ignoreCase = true)) {
            // Payment notifications were removed
        }
        if (statusEnum == JobStatus.CHIP_LEVEL) {
            val existing = chipLevelRepo.getChipLevelInfo(job.jobId)
            val now = System.currentTimeMillis()
            val info = if (existing == null) {
                com.example.jobsheetbook.data.repository.ChipLevelInfo(
                    jobId = job.jobId,
                    tmJobId = "",
                    tmCost = 0,
                    finalCost = 0,
                    workDone = "",
                    tmStatus = "Not Marked",
                    pickedUp = true,
                    pickedUpAt = now
                )
            } else {
                existing.copy(
                    pickedUp = true,
                    pickedUpAt = existing.pickedUpAt ?: now
                )
            }
            repository.enqueueChipUpload(job.jobId)
            val savedInfo = chipLevelRepo.saveChipLevelInfo(info)
            repository.uploadChipLevelInfo(savedInfo)
            _uiEvents.send(resolveChipLevelPrefill(job, savedInfo))
        }

        _refreshTrigger.update { it + 1 }
    }

    fun addManualNote(jobId: Long, note: String) {
        launchSafe {
            repository.insertEvent(
                JobEventEntity(
                    jobId = jobId,
                    eventType = "NOTE",
                    description = note
                )
            )
        }
    }

    private fun parseDbJobId(input: String): Long? {
        val trimmed = input.trim()
        return when {
            trimmed.all(Char::isDigit) -> trimmed.toLongOrNull()
            trimmed.matches(Regex("D-[0-9]+", RegexOption.IGNORE_CASE)) ->
                trimmed.substringAfter('-').toLongOrNull()
            else -> null
        }
    }

    fun saveJob(onComplete: (Long) -> Unit) {
        val uiState = _jobFormUiState.value
        if (uiState.isSaving || !isFormValid(uiState)) return
        val input = uiState.jobIdInput.trim()
        _jobFormUiState.update { it.copy(isSaving = true) }

        viewModelScope.launch(coroutineExceptionHandler) {
            try {
            // The visible job number may be a custom display ID (for example INV-123).
            // Only the built-in D-<digits> format or a bare number represents a database ID.
            val parsedId = parseDbJobId(input)
            if (parsedId != null && parsedId <= 0L) {
                _jobFormUiState.update { it.copy(jobIdError = "Job ID must be greater than zero") }
                return@launch
            }

            val editingId = uiState.editingJobId
            val finalJobId: Long = if (uiState.isEditing) {
                // A job's primary key is stable after creation. Editing its displayed number
                // must not delete/recreate the job and detach its events or tracker data.
                editingId ?: run {
                    _jobFormUiState.update { it.copy(jobIdError = "Unable to determine job ID for edit.") }
                    return@launch
                }
            } else {
                parsedId ?: repository.getNextJobId()
            }

            val existingTarget = repository.getJobByIdIncludingDeleted(finalJobId)
            val isEditingSameId = uiState.isEditing && finalJobId == editingId
            if (repository.isPermanentlyDeleted(finalJobId)) {
                _jobFormUiState.update { it.copy(jobIdError = "This Job ID was permanently deleted and cannot be reused") }
                return@launch
            }
            if (existingTarget != null && !isEditingSameId) {
                _jobFormUiState.update { it.copy(jobIdError = "Job ID already exists") }
                return@launch
            }
            if (uiState.isEditing && (existingTarget == null || existingTarget.isDeleted)) {
                _jobFormUiState.update { it.copy(jobIdError = "This job was deleted and cannot be updated.") }
                return@launch
            }
            if (uiState.isEditing && parsedId != null && parsedId != finalJobId) {
                if (repository.isPermanentlyDeleted(parsedId)) {
                    _jobFormUiState.update { it.copy(jobIdError = "This Job ID was permanently deleted and cannot be reused") }
                    return@launch
                }
                if (repository.getJobByIdIncludingDeleted(parsedId) != null) {
                    _jobFormUiState.update { it.copy(jobIdError = "Job ID already exists") }
                    return@launch
                }
            }
            if ((parsedId == null || (uiState.isEditing && parsedId != finalJobId)) &&
                repository.isDisplayJobIdTaken(input, excludeJobId = if (uiState.isEditing) editingId else null)
            ) {
                _jobFormUiState.update { it.copy(jobIdError = "Job number already exists") }
                return@launch
            }
            _jobFormUiState.update { it.copy(jobIdError = null) }

            val normalizedPhone = when (val res = PhoneNormalizer.normalize(uiState.customerPhone)) {
                is PhoneNormalizer.Result.Valid -> res.stored
                else -> ""
            }

            val existingJob = if (uiState.isEditing) existingTarget else null
            
            val isQuickSave = uiState.isQuickMode && !uiState.isEditing
            val rawStatusVal = when {
                isQuickSave -> "Delivered"
                uiState.isEditing -> existingJob?.rawStatus ?: "Received"
                else -> "Received"
            }
            val statusEnum = if (isQuickSave) JobStatus.DELIVERED else JobStatus.fromString(rawStatusVal)

            val persistedLineItems = uiState.lineItems + listOfNotNull(
                if (uiState.serviceCharge > 0) {
                    com.example.jobsheetbook.domain.models.LineItem(
                        catalogId = null,
                        name = "Service charge",
                        variant = null,
                        kind = com.example.jobsheetbook.domain.models.LineItemKind.SERVICE_CHARGE,
                        quantity = 1,
                        unitPrice = uiState.serviceCharge
                    )
                } else null
            )

            val finalRemarks = if (uiState.lineItems.isNotEmpty()) {
                com.example.jobsheetbook.domain.catalog.RemarksBuilder.buildRemarks(uiState.lineItems, uiState.remarks)
            } else {
                uiState.remarks
            }

            val resolvedDisplayJobId = if (uiState.isEditing) {
                if (parsedId == finalJobId) null else input
            } else {
                if (parsedId == null) input else null
            }

            val job = Job(
                jobId = finalJobId,
                customerPhone = normalizedPhone,
                customerName = uiState.customerName,
                createdAt = if (uiState.isEditing) (uiState.createdAtInput ?: existingJob?.createdAt ?: System.currentTimeMillis()) else System.currentTimeMillis(),
                itemType = uiState.itemType,
                make = uiState.make,
                model = uiState.model,
                serialNumber = uiState.serialNumber,
                devicePassword = uiState.devicePassword,
                remarks = finalRemarks,
                imagePaths = uiState.capturedImageUris.map { it.toString() },
                accessories = uiState.accessories,
                status = statusEnum,
                rawStatus = rawStatusVal,
                jobTypes = uiState.jobTypes,
                dueDate = uiState.dueDate,
                pendingReason = uiState.pendingReason,
                finalCost = uiState.finalCost,
                displayJobId = resolvedDisplayJobId,
                isArchived = if (rawStatusVal in listOf("Delivered", "Return")) existingJob?.isArchived ?: false else false,
                lastModified = existingJob?.lastModified ?: System.currentTimeMillis(),
                isDeleted = existingJob?.isDeleted ?: false,
                lineItems = persistedLineItems,
                finalCostManualOverride = uiState.finalCostManualOverride
            )
            
            var savedJobId = job.jobId
            try {
                if (uiState.isEditing) {
                    val updated = manageJobUseCase.updateJob(job)
                    if (updated) {
                        repository.insertEvent(JobEventEntity(jobId = job.jobId, eventType = "NOTE", description = "Job details updated"))
                    }
                    val newDeliveredAt = uiState.deliveredAtInput
                    if (uiState.isDeliveredStatus && newDeliveredAt != null && newDeliveredAt != uiState.originalDeliveredAt) {
                        val canUpdateDeliveryEvent = if (updated) {
                            true
                        } else {
                            // updateJob returns false both when no Job column changed and when the job was deleted.
                            val persistedJob = repository.getJobById(job.jobId)
                            persistedJob != null && !persistedJob.isDeleted && persistedJob.status == JobStatus.DELIVERED
                        }
                        if (canUpdateDeliveryEvent) {
                            val existingDeliveredEvent = repository.getLatestDeliveredEvent(job.jobId)
                            val updatedDeliveredEvent = existingDeliveredEvent?.copy(timestamp = newDeliveredAt)
                                ?: JobEventEntity(
                                    jobId = job.jobId,
                                    eventType = "STATUS_CHANGE",
                                    description = "Delivered (Final handover date & time)",
                                    timestamp = newDeliveredAt
                                )
                            repository.insertEvent(updatedDeliveredEvent)
                            val formattedDate = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault())
                                .format(java.util.Date(newDeliveredAt))
                            repository.insertEvent(
                                JobEventEntity(
                                    jobId = job.jobId,
                                    eventType = "NOTE",
                                    description = "Delivery date updated to $formattedDate"
                                )
                            )
                        }
                    }
                } else if (isQuickSave) {
                    savedJobId = manageJobUseCase.saveJob(job)
                    repository.insertEvent(
                        JobEventEntity(
                            jobId = savedJobId,
                            eventType = "STATUS_CHANGE",
                            description = "Job created (Quick job)"
                        )
                    )
                    repository.insertEvent(
                        JobEventEntity(
                            jobId = savedJobId,
                            eventType = "STATUS_CHANGE",
                            description = "Delivered (Final handover date & time)"
                        )
                    )
                } else {
                    savedJobId = manageJobUseCase.saveJob(job)
                    repository.insertEvent(JobEventEntity(jobId = savedJobId, eventType = "STATUS_CHANGE", description = "Job created with status 'Received'"))
                }
            } catch (e: JobIdConflictException) {
                _jobFormUiState.update { it.copy(jobIdError = "Job ID already exists. Please choose another ID.") }
                return@launch
            }
            if (!uiState.isEditing && resolvedDisplayJobId != null) {
                repository.recordDisplayJobIdUsed(resolvedDisplayJobId)
            }
            if (normalizedPhone.isNotBlank()) {
                repository.saveCustomer(
                    CustomerEntity(
                        phoneNumber = normalizedPhone,
                        name = uiState.customerName.trim()
                    )
                )
            }
            _refreshTrigger.update { it + 1 }
            resetForm(fetchNextId = false)
            _jobFormUiState.update { it.copy(isSaving = false) }
            onComplete(savedJobId)
            } finally {
                _jobFormUiState.update { it.copy(isSaving = false) }
            }
        }
    }

    private var nextIdPreviewJob: kotlinx.coroutines.Job? = null

    fun resetForm(fetchNextId: Boolean = true) {
        // Clear editing/terminal/tracker flags immediately. Waiting for the next ID query
        // left a previous delivered job's final-cost field read-only on a newly opened form.
        nextIdPreviewJob?.cancel()
        loadJobForEditingJob?.cancel()
        val blankState = JobFormUiState(originalPhoneWasBlank = false)
        _jobFormUiState.value = blankState
        initialFormState = blankState
        if (!fetchNextId) return
        nextIdPreviewJob = viewModelScope.launch(dispatcher + coroutineExceptionHandler) {
            try {
                val nextDisplayId = repository.peekNextDisplayJobId()
                _jobFormUiState.update { state ->
                    if (state.jobIdInput.isBlank() && !state.isEditing) {
                        val updated = state.copy(jobIdInput = nextDisplayId)
                        if (initialFormState?.jobIdInput?.isBlank() == true) {
                            initialFormState = initialFormState?.copy(jobIdInput = nextDisplayId)
                        }
                        updated
                    } else {
                        state
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.e("JobViewModel", "Error resetting form", e)
            }
        }
    }

    fun generateAndCopyDailyReport(context: android.content.Context, onComplete: () -> Unit) {
        launchSafe {
            val report = generateReportUseCase.generateDailyReport()
            val clipboard = context.getSystemService(
                android.content.Context.CLIPBOARD_SERVICE
            ) as android.content.ClipboardManager
            val clip = android.content.ClipData.newPlainText("Daily Report", report)
            clipboard.setPrimaryClip(clip)
            onComplete()
        }
    }

    fun generateAndCopyRangeReport(
        context: android.content.Context,
        startDate: Long,
        endDate: Long,
        onComplete: () -> Unit
    ) {
        launchSafe {
            val report = generateReportUseCase.generateRangeReport(startDate, endDate)
            val clipboard = context.getSystemService(
                android.content.Context.CLIPBOARD_SERVICE
            ) as android.content.ClipboardManager
            val clip = android.content.ClipData.newPlainText("Delivery Report", report)
            clipboard.setPrimaryClip(clip)
            onComplete()
        }
    }

    fun getPartsOrderState(jobId: Long): PartsOrderState? {
        return partsOrderRepo.getState(jobId)
    }

    fun markPartsOrdered(jobId: Long) {
        partsOrderRepo.markOrdered(jobId)
    }

    fun markPartsArrived(jobId: Long) {
        partsOrderRepo.markArrived(jobId)
    }

    fun confirmPartsOrder(jobId: Long) {
        partsOrderRepo.confirmOrder(jobId)
    }

    fun clearPartsState(jobId: Long) {
        partsOrderRepo.clearState(jobId)
    }

    fun getPartsStateFlow(jobId: Long): Flow<PartsOrderState?> {
        return partsOrderRepo.partsData
            .map { it[jobId] }
            .distinctUntilChanged()
    }

    override fun onCleared() {
        super.onCleared()
        chipLevelRepo.unregisterListener()
    }

    fun exportDatabase(scope: String, format: String, onComplete: (java.io.File) -> Unit, onError: (String) -> Unit) {
        launchSafe {
            activeSyncCount.incrementAndGet()
            _isSyncing.value = true
            try {
                val syncResult = performSyncInternal()
                if (!syncResult.success) {
                    withContext(kotlinx.coroutines.Dispatchers.Main) {
                        onError("Pre-export sync failed: ${syncResult.message}. Ensure internet connection to guarantee backup completeness.")
                    }
                    return@launchSafe
                }

                val exportScope = if (scope == "Active Only") ExportScope.ACTIVE_ONLY else ExportScope.FULL_HISTORY
                val exportFormat = if (format == "JSON") ExportFormat.JSON else ExportFormat.CSV
                val file = dataExportManager.exportDatabase(exportScope, exportFormat)
                withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onComplete(file)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onError("Export failed: ${e.message}")
                }
            } finally {
                if (activeSyncCount.decrementAndGet() <= 0) {
                    activeSyncCount.set(0)
                    _isSyncing.value = false
                }
            }
        }
    }

    fun restoreDatabaseFromBackup(file: java.io.File, onComplete: () -> Unit, onError: (String) -> Unit) {
        launchSafe {
            activeSyncCount.incrementAndGet()
            _isSyncing.value = true
            try {
                val backupScope = dataExportManager.readBackupScope(file)
                if (backupScope == ExportScope.ACTIVE_ONLY.name.lowercase(Locale.ROOT)) {
                    withContext(kotlinx.coroutines.Dispatchers.Main) {
                        onError("Cannot restore from an 'Active Only' backup because it would erase historical cloud jobs. Please select a Full History backup.")
                    }
                    return@launchSafe
                }
                repository.cancelPendingSyncWork()
                val restored = dataExportManager.restoreDatabase(file)
                if (restored) {
                    // Push restored records first without wiping cloud upfront, so a network failure
                    // or crash mid-restore can never leave Firestore empty.
                    val syncResult = try {
                        val result = repository.performFullResync()
                        _syncResult.value = result
                        _refreshTrigger.update { it + 1 }
                        result
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        SyncResult(success = false, message = e.message ?: "Resync failed")
                    }
                    withContext(kotlinx.coroutines.Dispatchers.Main) {
                        if (syncResult.success) {
                            onComplete()
                        } else {
                            onError("Restored locally, but cloud sync failed: ${syncResult.message}")
                        }
                    }
                } else {
                    withContext(kotlinx.coroutines.Dispatchers.Main) {
                        onError("Failed to parse or restore from the backup file. File might be corrupted.")
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onError("Restore error: ${e.message}")
                }
            } finally {
                if (activeSyncCount.decrementAndGet() <= 0) {
                    activeSyncCount.set(0)
                    _isSyncing.value = false
                }
            }
        }
    }

    fun exportCustomerList(
        scope: String,
        format: String,
        onComplete: (java.io.File) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        launchSafe {
            try {
                val customerScope = if (scope == "Active Customers") CustomerScope.ACTIVE_ONLY else CustomerScope.ALL
                val exportFormat = if (format == "JSON") ExportFormat.JSON else ExportFormat.CSV
                val file = dataExportManager.exportCustomerList(customerScope, exportFormat)
                withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onComplete(file)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("JobViewModel", "Customer export failed", e)
                withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onError("Customer export failed: ${e.message}")
                }
            }
        }
    }

    fun saveLocalSnapshotToDocuments(context: android.content.Context, onComplete: (String) -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val dbPath = dataExportManager.saveLocalDbSnapshot(context)
                withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onComplete(dbPath)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onError(e.localizedMessage ?: "Failed to save database snapshot")
                }
            }
        }
    }
    
    fun getLocalDbSize(context: android.content.Context): String {
        return dataExportManager.getLocalDbSize(context)
    }

    fun resolveChipLevelPrefill(job: Job, existingInfo: ChipLevelInfo?): JobUiEvent.OpenChipLevelDialog {
        val tmJobId = existingInfo?.tmJobId ?: ""
        val workDone = existingInfo?.workDone ?: ""
        val tmCost = existingInfo?.tmCost ?: 0
        val finalCost = if (job.finalCostManualOverride) {
            existingInfo?.finalCost ?: 0
        } else {
            when {
                existingInfo != null && existingInfo.finalCost > 0 -> existingInfo.finalCost
                job.finalCost > 0 -> job.finalCost
                else -> 0
            }
        }
        return JobUiEvent.OpenChipLevelDialog(
            jobId = job.jobId,
            tmJobId = tmJobId,
            workDone = workDone,
            tmCost = tmCost,
            finalCost = finalCost
        )
    }

    companion object {
        const val POLICY_OVERRIDE_PREFIX = "[Policy Override] "
    }
}

data class PendingStatusTransition(
    val jobId: Long,
    val from: com.example.jobsheetbook.domain.models.JobStatus,
    val to: com.example.jobsheetbook.domain.models.JobStatus,
    val level: com.example.jobsheetbook.domain.policy.WarningLevel,
    val reasons: List<com.example.jobsheetbook.domain.policy.WarningReason>,
    val note: String
)

sealed interface JobUiEvent {
    data class OpenChipLevelDialog(
        val jobId: Long,
        val tmJobId: String = "",
        val workDone: String = "",
        val tmCost: Int = 0,
        val finalCost: Int = 0
    ) : JobUiEvent
}
