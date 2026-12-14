package com.example.jobsheetbook.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import androidx.room.withTransaction
import com.example.jobsheetbook.data.local.AppDatabase
import com.example.jobsheetbook.data.local.dao.CustomerDao
import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.JobDeletionDao
import com.example.jobsheetbook.data.local.dao.JobEventDao
import com.example.jobsheetbook.data.local.dao.SyncOutboxDao
import com.example.jobsheetbook.data.local.DevicePasswordCrypto
import com.example.jobsheetbook.data.local.entities.CustomerEntity
import com.example.jobsheetbook.data.local.entities.JobEventEntity
import com.example.jobsheetbook.data.local.entities.JobEntity
import com.example.jobsheetbook.data.local.entities.JobDeletionEntity
import com.example.jobsheetbook.data.local.entities.SyncOutboxEntity
import android.database.sqlite.SQLiteConstraintException
import com.example.jobsheetbook.data.mappers.toDomain
import com.example.jobsheetbook.data.mappers.toEntity
import com.example.jobsheetbook.data.sync.FirestoreSyncManager
import com.example.jobsheetbook.data.sync.SyncResult
import com.example.jobsheetbook.domain.models.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import com.example.jobsheetbook.util.PhoneNormalizer

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext

class JobIdConflictException(cause: Throwable? = null) : IllegalStateException("Job ID already exists", cause)

@Singleton
class JobRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appDatabase: AppDatabase,
    private val customerDao: CustomerDao,
    private val jobDao: JobDao,
    private val jobDeletionDao: JobDeletionDao,
    private val jobEventDao: JobEventDao,
    private val syncOutboxDao: SyncOutboxDao,
    private val syncManager: FirestoreSyncManager
) {
    private fun urgentDateBounds(): Pair<Long, Long> {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, 1)
        }
        val tomorrowStart = calendar.timeInMillis
        calendar.add(Calendar.DAY_OF_YEAR, 2)
        return tomorrowStart to calendar.timeInMillis
    }

    private suspend fun uploadSafely(operation: String, upload: suspend () -> Unit) {
        try {
            upload()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("JobRepository", "$operation failed; local data is retained for a later sync", e)
        }
    }

    private val _oneMonthCutoff: Long
        get() = System.currentTimeMillis() - (30L * 24 * 60 * 60 * 1000)

    fun getOneMonthCutoff(): Long = _oneMonthCutoff

    fun getJobsFromDateOrActive(cutoffMs: Long): Flow<List<Job>> =
        jobDao.getAllJobsFromDateOrActive(cutoffMs).map { list -> list.map { it.toDomain() } }

    fun getPagedActiveJobs(): Flow<PagingData<Job>> {
        return Pager(
            config = PagingConfig(pageSize = 20, prefetchDistance = 5, enablePlaceholders = false, maxSize = 100),
            pagingSourceFactory = { jobDao.getActiveJobsPaging() }
        ).flow.map { pagingData -> pagingData.map { it.toDomain() } }
    }

    private fun currentDayFlow(): Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            val nextMidnight = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 1)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val delayMs = (nextMidnight - System.currentTimeMillis()).coerceAtLeast(1_000L)
            kotlinx.coroutines.delay(delayMs)
        }
    }

    private fun startOfTodayMillis(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun ninetyDaysAgoMillis(): Long =
        System.currentTimeMillis() - 90L * 24 * 60 * 60 * 1000

    fun getPagedJobs(query: String = "", status: String? = null, cutoff: Long = 0L): Flow<PagingData<Job>> {
        return Pager(
            config = PagingConfig(
                pageSize = 20,
                enablePlaceholders = false,
                prefetchDistance = 5,
                maxSize = 100
            ),
            pagingSourceFactory = {
                val ninetyDaysAgo = ninetyDaysAgoMillis()
                val (tomorrowStart, thirdDayStart) = urgentDateBounds()
                if (query.isNotBlank()) {
                    jobDao.searchAllJobsWithQuery(query)
                } else if (status == "Urgent") {
                    jobDao.getUrgentJobsPaging(tomorrowStart, thirdDayStart)
                } else if (status != null) {
                    jobDao.searchJobsByCategoryPaging("", status, ninetyDaysAgo)
                } else {
                    jobDao.getAllNonDeletedJobsPaging()
                }
            }
        ).flow.map { pagingData -> pagingData.map { it.toDomain() } }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getDashboardSummaryCounts(): Flow<com.example.jobsheetbook.data.local.dao.DashboardSummaryCounts> =
        currentDayFlow().flatMapLatest {
            jobDao.getDashboardSummaryCounts(ninetyDaysAgoMillis())
        }

    fun getStatusCount(status: String): Flow<Int> = jobDao.getStatusCount(status)
    fun getTotalJobsCount(): Flow<Int> = jobDao.getTotalJobsCount()
    fun getActiveJobsCount(): Flow<Int> = jobDao.getActiveJobsCount()
    fun getAllJobs(): Flow<List<Job>> = jobDao.getAllJobs().map { list -> list.map { it.toDomain() } }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getJobsWithLimit(query: String = "", status: String? = null, limit: Int = 20): Flow<List<Job>> =
        currentDayFlow().flatMapLatest {
            val trimmedQuery = query.trim()
            val effectiveStatus = if (trimmedQuery.isNotEmpty()) null else status
            val ninetyDaysAgo = ninetyDaysAgoMillis()
            val (tomorrowStart, thirdDayStart) = urgentDateBounds()
            jobDao.getJobsWithLimit(trimmedQuery, effectiveStatus, limit, ninetyDaysAgo, tomorrowStart, thirdDayStart)
                .map { list -> list.map { it.toDomain() } }
        }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getFilteredJobsCount(query: String = "", status: String? = null): Flow<Int> =
        currentDayFlow().flatMapLatest {
            val trimmedQuery = query.trim()
            val effectiveStatus = if (trimmedQuery.isNotEmpty()) null else status
            val ninetyDaysAgo = ninetyDaysAgoMillis()
            val (tomorrowStart, thirdDayStart) = urgentDateBounds()
            jobDao.getFilteredJobsCount(trimmedQuery, effectiveStatus, ninetyDaysAgo, tomorrowStart, thirdDayStart)
        }

    fun getNewestJobsCount(): Flow<Int> = jobDao.getNewestJobsCount()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getOldJobsCount(): Flow<Int> =
        currentDayFlow().flatMapLatest {
            jobDao.getOldJobsCount(ninetyDaysAgoMillis())
        }

    suspend fun unarchiveRecentDelivered(cutoff: Long) =
        jobDao.unarchiveRecentDelivered(cutoff, System.currentTimeMillis())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getOverdueJobs(): Flow<List<Job>> =
        currentDayFlow().flatMapLatest {
            jobDao.getOverdueJobs(startOfTodayMillis()).map { list -> list.map { it.toDomain() } }
        }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getUrgentJobs(): Flow<List<Job>> =
        currentDayFlow().flatMapLatest {
            val (tomorrowStart, thirdDayStart) = urgentDateBounds()
            jobDao.getUrgentJobs(tomorrowStart, thirdDayStart).map { list -> list.map { it.toDomain() } }
        }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getUrgentJobCount(): Flow<Int> =
        currentDayFlow().flatMapLatest {
            val (tomorrowStart, thirdDayStart) = urgentDateBounds()
            jobDao.getUrgentJobCount(tomorrowStart, thirdDayStart)
        }

    suspend fun getCustomerByPhone(phone: String): CustomerEntity? {
        val normalized = when (val res = PhoneNormalizer.normalize(phone)) {
            is PhoneNormalizer.Result.Valid -> res.stored
            else -> phone
        }
        return customerDao.getCustomerByPhone(normalized)
    }

    suspend fun saveCustomer(customer: CustomerEntity) {
        if (customer.phoneNumber.isBlank()) return
        val updatedCustomer = appDatabase.withTransaction {
            val existingCustomer = customerDao.getCustomerByPhone(customer.phoneNumber)
            val shouldSave = existingCustomer == null ||
                (customer.name.isNotBlank() && existingCustomer.name != customer.name)
            if (!shouldSave) return@withTransaction null

            val updated = customer.copy(lastModified = System.currentTimeMillis())
            customerDao.insertCustomer(updated)
            syncOutboxDao.upsert(
                SyncOutboxEntity(
                    outboxKey = SyncOutboxEntity.customerKey(updated.phoneNumber),
                    entityType = SyncOutboxEntity.TYPE_CUSTOMER,
                    entityId = updated.phoneNumber,
                    updatedAt = updated.lastModified
                )
            )
            updated
        }
        if (updatedCustomer != null) {
            uploadSafely("Customer upload") { syncManager.uploadCustomer(updatedCustomer) }
        }
    }

    suspend fun saveCustomer(phone: String, name: String) {
        saveCustomer(CustomerEntity(phoneNumber = phone, name = name))
    }

    suspend fun saveJob(job: Job): Long {
        val jobEntity = job.toEntity()
        val now = System.currentTimeMillis()
        val updatedJob = jobEntity.copy(lastModified = now)
        val insertedId = appDatabase.withTransaction {
            val id = try {
                jobDao.insertJob(updatedJob)
            } catch (e: SQLiteConstraintException) {
                throw JobIdConflictException(e)
            }
            syncOutboxDao.upsert(
                SyncOutboxEntity(
                    outboxKey = SyncOutboxEntity.jobKey(updatedJob.jobId),
                    entityType = SyncOutboxEntity.TYPE_JOB,
                    entityId = updatedJob.jobId.toString(),
                    updatedAt = updatedJob.lastModified
                )
            )
            id
        }
        uploadSafely("Job upload") { syncManager.uploadJob(updatedJob) }
        return insertedId
    }

    suspend fun updateJob(job: Job): Boolean {
        val jobEntity = job.toEntity()
        val normalizedJob = if (jobEntity.status !in listOf("Delivered", "Return")) {
            jobEntity.copy(isArchived = false)
        } else jobEntity

        data class UpdateResult(
            val updatedJob: JobEntity,
            val oldPhone: String?,
            val eventsToMigrate: List<JobEventEntity>
        )

        val result = appDatabase.withTransaction {
            if (jobDeletionDao.isPermanentlyDeleted(job.jobId)) {
                return@withTransaction null
            }
            val existingJob = jobDao.getJobByIdIncludingDeleted(jobEntity.jobId)
            if (existingJob != null) {
                if (existingJob.isDeleted && !normalizedJob.isDeleted) {
                    return@withTransaction null
                }
                val existingForComparison = existingJob.copy(
                    devicePassword = DevicePasswordCrypto.decrypt(existingJob.devicePassword),
                    lastModified = 0L
                )
                val normalizedForComparison = normalizedJob.copy(
                    devicePassword = job.devicePassword,
                    lastModified = 0L
                )
                if (existingForComparison == normalizedForComparison) {
                    return@withTransaction null
                }
            }

            val updatedJob = normalizedJob.copy(lastModified = System.currentTimeMillis())
            jobDao.updateJob(updatedJob)
            syncOutboxDao.upsert(
                SyncOutboxEntity(
                    outboxKey = SyncOutboxEntity.jobKey(updatedJob.jobId),
                    entityType = SyncOutboxEntity.TYPE_JOB,
                    entityId = updatedJob.jobId.toString(),
                    updatedAt = updatedJob.lastModified
                )
            )
            val eventsToMigrate = if (existingJob != null && existingJob.customerPhone != updatedJob.customerPhone) {
                jobEventDao.getAllEventsForJobIncludingDeleted(updatedJob.jobId)
            } else {
                emptyList()
            }
            UpdateResult(updatedJob, existingJob?.customerPhone, eventsToMigrate)
        } ?: return false

        uploadSafely("Job upload") { syncManager.uploadJob(result.updatedJob) }

        if (result.oldPhone != null && result.eventsToMigrate.isNotEmpty()) {
            uploadSafely("Event phone migration") {
                syncManager.migrateJobEventsCustomerPhone(
                    oldCustomerPhone = result.oldPhone,
                    newCustomerPhone = result.updatedJob.customerPhone,
                    events = result.eventsToMigrate
                )
            }
        }
        return true
    }

    suspend fun deleteJob(jobId: Long) {
        val timestamp = System.currentTimeMillis()
        val (jobToSync, deletedEvents) = appDatabase.withTransaction {
            val existingJob = jobDao.getJobByIdIncludingDeleted(jobId)
            val events = jobEventDao.getAllEventsForJobIncludingDeleted(jobId)
            jobDao.softDeleteJob(jobId, timestamp)
            jobEventDao.softDeleteEventsForJob(jobId, timestamp)

            val jobRecord = (existingJob ?: jobDao.getJobByIdIncludingDeleted(jobId))
                ?.copy(isDeleted = true, lastModified = timestamp)
                ?: JobEntity(
                    jobId = jobId,
                    customerPhone = "",
                    customerName = "",
                    itemType = "",
                    make = "",
                    model = "",
                    serialNumber = "",
                    devicePassword = "",
                    remarks = "",
                    isDeleted = true,
                    lastModified = timestamp
                )
            val deletedEventRecords = events.map { it.copy(isDeleted = true, lastModified = timestamp) }
            syncOutboxDao.upsert(
                SyncOutboxEntity(
                    outboxKey = SyncOutboxEntity.jobKey(jobRecord.jobId),
                    entityType = SyncOutboxEntity.TYPE_JOB,
                    entityId = jobRecord.jobId.toString(),
                    updatedAt = jobRecord.lastModified
                )
            )
            if (deletedEventRecords.isNotEmpty()) {
                syncOutboxDao.upsertAll(
                    deletedEventRecords.map { event ->
                        SyncOutboxEntity(
                            outboxKey = SyncOutboxEntity.eventKey(event.eventId),
                            entityType = SyncOutboxEntity.TYPE_EVENT,
                            entityId = event.eventId,
                            updatedAt = event.lastModified
                        )
                    }
                )
            }
            jobRecord to deletedEventRecords
        }
        uploadSafely("Job deletion upload") { syncManager.uploadJob(jobToSync) }
        deletedEvents.forEach { deletedEvent ->
            uploadSafely("Job event deletion upload") { syncManager.uploadEvent(deletedEvent) }
        }
    }


    suspend fun countLegacyVendorStatusJobs(): Int {
        return jobDao.countLegacyVendorStatusJobs()
    }

    suspend fun getJobById(jobId: Long): Job? {
        return jobDao.getJobById(jobId)?.toDomain()
    }

    suspend fun getJobByIdIncludingDeleted(jobId: Long): Job? {
        return jobDao.getJobByIdIncludingDeleted(jobId)?.toDomain()
    }

    suspend fun isPermanentlyDeleted(jobId: Long): Boolean =
        jobDeletionDao.isPermanentlyDeleted(jobId)

    fun getDeletedJobs(query: String): Flow<List<Job>> =
        jobDao.searchDeletedJobs(query.trim()).map { jobs -> jobs.map { it.toDomain() } }

    suspend fun restoreDeletedJob(jobId: Long): Boolean {
        val timestamp = System.currentTimeMillis()
        val (restoredJob, restoredEvents) = appDatabase.withTransaction {
            if (jobDeletionDao.isPermanentlyDeleted(jobId)) return@withTransaction null
            val job = jobDao.getJobByIdIncludingDeleted(jobId)?.takeIf { it.isDeleted } ?: return@withTransaction null
            val restored = job.copy(isDeleted = false, isArchived = false, lastModified = timestamp)
            val events = jobEventDao.getAllEventsForJobIncludingDeleted(jobId)

            jobDao.updateJob(restored)
            jobEventDao.restoreEventsForJob(jobId, timestamp)

            val restoredEventList = events.map { it.copy(isDeleted = false, lastModified = timestamp) }
            syncOutboxDao.upsert(
                SyncOutboxEntity(
                    outboxKey = SyncOutboxEntity.jobKey(restored.jobId),
                    entityType = SyncOutboxEntity.TYPE_JOB,
                    entityId = restored.jobId.toString(),
                    updatedAt = restored.lastModified
                )
            )
            if (restoredEventList.isNotEmpty()) {
                syncOutboxDao.upsertAll(
                    restoredEventList.map { event ->
                        SyncOutboxEntity(
                            outboxKey = SyncOutboxEntity.eventKey(event.eventId),
                            entityType = SyncOutboxEntity.TYPE_EVENT,
                            entityId = event.eventId,
                            updatedAt = event.lastModified
                        )
                    }
                )
            }
            restored to restoredEventList
        } ?: return false

        uploadSafely("Restored job upload") { syncManager.uploadJob(restoredJob) }
        restoredEvents.forEach { restoredEvent ->
            uploadSafely("Restored job event upload") { syncManager.uploadEvent(restoredEvent) }
        }
        return true
    }

    suspend fun permanentlyDeleteJob(jobId: Long): Boolean {
        // Persist the tombstone before removing local rows. It remains available to sync
        // even if the process stops or Firestore is unavailable during deletion.
        val deletedAt = System.currentTimeMillis()
        appDatabase.withTransaction {
            jobDeletionDao.upsert(JobDeletionEntity(jobId = jobId, deletedAt = deletedAt))
            jobDao.deleteJobPermanently(jobId)
            jobEventDao.deleteEventsForJobPermanently(jobId)
            syncOutboxDao.deleteJobRelatedEntries(jobId.toString())
            syncOutboxDao.upsert(
                SyncOutboxEntity(
                    outboxKey = SyncOutboxEntity.jobPermDeleteKey(jobId),
                    entityType = SyncOutboxEntity.TYPE_JOB_PERM_DELETE,
                    entityId = jobId.toString(),
                    updatedAt = deletedAt
                )
            )
        }

        try {
            syncManager.deleteJobPermanentlyFromCloud(jobId, deletedAt)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("JobRepository", "Permanent deletion queued for cloud sync", e)
        }
        return true
    }

    fun getJobByIdFlow(jobId: Long): Flow<Job?> {
        return jobDao.getJobByIdFlow(jobId).map { it?.toDomain() }
    }

    suspend fun peekNextJobId(): Long {
        return jobDao.peekNextJobId()
    }

    suspend fun getNextJobId(): Long {
        return jobDao.allocateNextJobId()
    }

    fun getEventsForJob(jobId: Long): Flow<List<JobEventEntity>> {
        return jobEventDao.getEventsForJob(jobId)
    }

    suspend fun getLatestDeliveredEvent(jobId: Long): JobEventEntity? {
        return jobEventDao.getLatestDeliveredEvent(jobId)
    }

    suspend fun insertEvent(event: JobEventEntity) {
        val updatedEvent = event.copy(lastModified = System.currentTimeMillis())
        appDatabase.withTransaction {
            jobEventDao.insertEvent(updatedEvent)
            syncOutboxDao.upsert(
                SyncOutboxEntity(
                    outboxKey = SyncOutboxEntity.eventKey(updatedEvent.eventId),
                    entityType = SyncOutboxEntity.TYPE_EVENT,
                    entityId = updatedEvent.eventId,
                    updatedAt = updatedEvent.lastModified
                )
            )
        }
        uploadSafely("Job event upload") { syncManager.uploadEvent(updatedEvent) }
    }

    val lastSyncTime: StateFlow<Long?> = syncManager.lastSyncTime

    suspend fun wipeCloudData() {
        syncManager.wipeCloudData()
    }

    suspend fun performManualSync(): SyncResult {
        return syncManager.performFullManualSync()
    }

    suspend fun performFullResync(): SyncResult {
        return syncManager.performFullManualSync(forceFullSync = true)
    }

    suspend fun uploadChipLevelInfo(info: ChipLevelInfo) {
        syncOutboxDao.upsert(
            SyncOutboxEntity(
                outboxKey = SyncOutboxEntity.chipKey(info.jobId),
                entityType = SyncOutboxEntity.TYPE_CHIP,
                entityId = info.jobId.toString(),
                updatedAt = info.lastSyncUpdate
            )
        )
        uploadSafely("Chip-level upload") { syncManager.uploadChipLevel(info) }
    }
}
