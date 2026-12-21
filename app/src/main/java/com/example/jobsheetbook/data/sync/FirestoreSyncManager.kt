package com.example.jobsheetbook.data.sync

import android.util.Log
import androidx.room.withTransaction
import com.example.jobsheetbook.data.local.AppDatabase
import com.example.jobsheetbook.data.local.dao.ComponentRateDao
import com.example.jobsheetbook.data.local.dao.CustomerDao
import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.JobDeletionDao
import com.example.jobsheetbook.data.local.dao.JobEventDao
import com.example.jobsheetbook.data.local.dao.SyncOutboxDao
import com.example.jobsheetbook.data.local.dao.WorkDayDao
import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import com.example.jobsheetbook.data.local.entities.CustomerEntity
import com.example.jobsheetbook.data.local.entities.JobDeletionEntity
import com.example.jobsheetbook.data.local.entities.JobEntity
import com.example.jobsheetbook.data.local.entities.JobEventEntity
import com.example.jobsheetbook.data.local.entities.SyncOutboxEntity
import com.example.jobsheetbook.data.local.entities.WorkDayEntity
import com.example.jobsheetbook.data.repository.ChipLevelInfo
import com.example.jobsheetbook.data.repository.ChipLevelRepository
import com.example.jobsheetbook.data.repository.PartsOrderRepository
import com.example.jobsheetbook.domain.models.JobStatus
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

data class SyncResult(
    val success: Boolean,
    val jobsUpdatedLocally: Int = 0,
    val jobsUploadedToCloud: Int = 0,
    val customersSynced: Int = 0,
    val chipLevelSynced: Int = 0,
    val eventsSynced: Int = 0,
    val ratesSynced: Int = 0,
    val workDaysSynced: Int = 0,
    val skippedRecords: Int = 0,
    val message: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Singleton
class FirestoreSyncManager @Inject constructor(
    private val appDatabase: AppDatabase,
    private val firestore: FirebaseFirestore,
    private val authManager: FirebaseAuthManager,
    private val jobDao: JobDao,
    private val jobDeletionDao: JobDeletionDao,
    private val customerDao: CustomerDao,
    private val jobEventDao: JobEventDao,
    private val componentRateDao: ComponentRateDao,
    private val workDayDao: WorkDayDao,
    private val syncOutboxDao: SyncOutboxDao,
    private val syncPreferences: SyncPreferences,
    private val chipLevelRepo: ChipLevelRepository,
    private val partsOrderRepo: PartsOrderRepository
) {
    private val TAG = "FirestoreSyncManager"
    private val syncMutex = Mutex()
    private val _lastSyncTime = MutableStateFlow<Long?>(null)
    val lastSyncTime: StateFlow<Long?> = _lastSyncTime.asStateFlow()

    private fun queryWithCursor(query: Query, cursor: Timestamp?): Query {
        if (cursor == null) return query
        val overlapSeconds = maxOf(0L, cursor.seconds - CURSOR_OVERLAP_SECONDS)
        return query.whereGreaterThanOrEqualTo(FIELD_CLOUD_UPDATED_AT, Timestamp(overlapSeconds, 0))
    }

    private fun advanceCursor(
        collection: String,
        previousCursor: Timestamp?,
        docs: List<DocumentSnapshot>,
        hasParseFailure: Boolean = false,
        earliestFailedTimestamp: Timestamp? = null
    ) {
        if (hasParseFailure && earliestFailedTimestamp == null) {
            // A failed document lacked cloudUpdatedAt; hold the cursor so it is retried.
            return
        }
        var maxTs: Timestamp? = null
        for (doc in docs) {
            val ts = doc.getTimestamp(FIELD_CLOUD_UPDATED_AT) ?: continue
            if (hasParseFailure && earliestFailedTimestamp != null && ts >= earliestFailedTimestamp) {
                continue
            }
            if (maxTs == null || ts > maxTs) maxTs = ts
        }
        if (maxTs != null && (previousCursor == null || maxTs > previousCursor)) {
            syncPreferences.setCursor(collection, maxTs)
        }
    }

    private fun minTimestamp(current: Timestamp?, candidate: Timestamp?): Timestamp? {
        if (candidate == null) return current
        return if (current == null || candidate < current) candidate else current
    }

    private data class PushStats(
        val jobsUploaded: Int = 0,
        val customersUploaded: Int = 0,
        val chipsUploaded: Int = 0,
        val eventsUploaded: Int = 0,
        val ratesUploaded: Int = 0,
        val workDaysUploaded: Int = 0,
        val failedItems: Int = 0
    )

    /**
     * Pushes all queued local mutations without reading remote collections.
     */
    suspend fun pushPendingChanges(): SyncResult = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                authManager.ensureSignedIn()
                val stats = pushPendingChangesInternal()
                val ok = stats.failedItems == 0
                SyncResult(
                    success = ok,
                    jobsUploadedToCloud = stats.jobsUploaded,
                    customersSynced = stats.customersUploaded,
                    chipLevelSynced = stats.chipsUploaded,
                    eventsSynced = stats.eventsUploaded,
                    ratesSynced = stats.ratesUploaded,
                    workDaysSynced = stats.workDaysUploaded,
                    message = if (ok) "Pending local changes pushed." else "${stats.failedItems} queued item(s) failed to push and will be retried."
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Push pending changes failed", e)
                SyncResult(
                    success = false,
                    message = e.localizedMessage ?: "Failed to push pending changes."
                )
            }
        }
    }

    private suspend fun pushPendingChangesInternal(): PushStats {
        val pending = syncOutboxDao.getAll()
        if (pending.isEmpty()) return PushStats()

        // Process permanent deletions before any other entity uploads for the same jobId.
        val ordered = pending.sortedWith(
            compareBy<SyncOutboxEntity> { it.entityType != SyncOutboxEntity.TYPE_JOB_PERM_DELETE }
                .thenBy { it.updatedAt }
        )
        var jobsUploaded = 0
        var customersUploaded = 0
        var chipsUploaded = 0
        var eventsUploaded = 0
        var ratesUploaded = 0
        var workDaysUploaded = 0
        var failedItems = 0

        for (item in ordered) {
            try {
                when (item.entityType) {
                    SyncOutboxEntity.TYPE_JOB_PERM_DELETE -> {
                        val jobId = item.entityId.toLongOrNull()
                        if (jobId != null) {
                            deleteJobPermanentlyFromCloudInternal(jobId, item.updatedAt)
                        } else {
                            syncOutboxDao.deleteByKey(item.outboxKey)
                        }
                    }
                    SyncOutboxEntity.TYPE_JOB -> {
                        val jobId = item.entityId.toLongOrNull()
                        val job = if (jobId != null) jobDao.getJobByIdIncludingDeleted(jobId) else null
                        if (job != null) {
                            uploadJobInternal(job)
                            jobsUploaded++
                        } else {
                            syncOutboxDao.deleteByKey(item.outboxKey)
                        }
                    }
                    SyncOutboxEntity.TYPE_CUSTOMER -> {
                        val customer = customerDao.getCustomerByPhoneIncludingDeleted(item.entityId)
                        if (customer != null) {
                            uploadCustomerInternal(customer)
                            customersUploaded++
                        } else {
                            syncOutboxDao.deleteByKey(item.outboxKey)
                        }
                    }
                    SyncOutboxEntity.TYPE_EVENT -> {
                        val event = jobEventDao.getEventById(item.entityId)
                        if (event != null) {
                            uploadEventInternal(event)
                            eventsUploaded++
                        } else {
                            syncOutboxDao.deleteByKey(item.outboxKey)
                        }
                    }
                    SyncOutboxEntity.TYPE_CHIP -> {
                        val jobId = item.entityId.toLongOrNull()
                        val info = if (jobId != null) chipLevelRepo.getChipLevelInfo(jobId) else null
                        if (info != null) {
                            uploadChipLevelInternal(info)
                            chipsUploaded++
                        } else {
                            syncOutboxDao.deleteByKey(item.outboxKey)
                        }
                    }
                    SyncOutboxEntity.TYPE_CHIP_DELETE -> {
                        val jobId = item.entityId.toLongOrNull()
                        if (jobId != null) {
                            deleteChipLevelInternal(jobId, enqueueOutbox = false, deletedAt = item.updatedAt)
                        } else {
                            syncOutboxDao.deleteByKey(item.outboxKey)
                        }
                    }
                    SyncOutboxEntity.TYPE_RATE -> {
                        val rate = componentRateDao.getRateById(item.entityId)
                        if (rate != null) {
                            uploadRateInternal(rate)
                            ratesUploaded++
                        } else {
                            syncOutboxDao.deleteByKey(item.outboxKey)
                        }
                    }
                    SyncOutboxEntity.TYPE_WORK_DAY -> {
                        val workDay = workDayDao.getWorkDayByDateKey(item.entityId)
                        if (workDay != null) {
                            uploadWorkDayInternal(workDay)
                            workDaysUploaded++
                        } else {
                            syncOutboxDao.deleteByKey(item.outboxKey)
                        }
                    }
                    else -> syncOutboxDao.deleteByKey(item.outboxKey)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failedItems++
                Log.e(TAG, "Outbox push failed for ${item.outboxKey}; continuing queue", e)
            }
        }
        return PushStats(jobsUploaded, customersUploaded, chipsUploaded, eventsUploaded, ratesUploaded, workDaysUploaded, failedItems)
    }

    /**
     * Merge durable deletion markers before syncing jobs. Uses incremental cursor
     * queries after initial catch-up so growing tombstones are not re-read every sync.
     */
    private data class DeletionReconcileResult(
        val deletedIds: Set<Long>,
        val parseFailures: Int
    )

    private suspend fun reconcilePermanentDeletions(forceFullSync: Boolean): DeletionReconcileResult {
        val localTombstones = jobDeletionDao.getAll().associateBy { it.jobId }
        val cursor = if (forceFullSync) null else syncPreferences.getCursor(SyncPreferences.COLLECTION_DELETIONS)
        val remoteSnapshot = queryWithCursor(firestore.collection("job_deletions"), cursor).get().await()
        val remoteTombstones = mutableMapOf<Long, JobDeletionEntity>()
        var parseFailures = 0
        var earliestFailedTs: Timestamp? = null
        for (document in remoteSnapshot.documents) {
            try {
                val data = document.data ?: continue
                val tombstone = JobDeletionEntity.fromMap(data, document.id)
                if (tombstone != null) {
                    remoteTombstones[tombstone.jobId] = tombstone
                } else {
                    parseFailures++
                    earliestFailedTs = minTimestamp(earliestFailedTs, document.getTimestamp(FIELD_CLOUD_UPDATED_AT))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                parseFailures++
                earliestFailedTs = minTimestamp(earliestFailedTs, document.getTimestamp(FIELD_CLOUD_UPDATED_AT))
                Log.e(TAG, "Error parsing remote tombstone: ${document.id}", e)
            }
        }

        val merged = (localTombstones.keys + remoteTombstones.keys).associateWith { jobId ->
            val local = localTombstones[jobId]
            val remote = remoteTombstones[jobId]
            when {
                local == null -> remote!!
                remote == null -> local
                remote.deletedAt > local.deletedAt -> remote
                else -> local
            }
        }

        if (remoteTombstones.isNotEmpty()) {
            val tombstonesToSaveLocally = remoteTombstones.values.filter { remote ->
                val local = localTombstones[remote.jobId]
                local == null || remote.deletedAt > local.deletedAt
            }
            if (tombstonesToSaveLocally.isNotEmpty()) {
                jobDeletionDao.upsertAll(tombstonesToSaveLocally)
            }
        }

        // Only backfill missing local tombstones during a full (cursor == null) scan;
        // incremental deletions are pushed through sync_outbox.
        if (cursor == null) {
            val tombstonesToUpload = merged.values.filter { tombstone ->
                val remote = remoteTombstones[tombstone.jobId]
                remote == null || tombstone.deletedAt > remote.deletedAt
            }
            tombstonesToUpload.chunked(450).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { tombstone ->
                    batch.set(
                        firestore.collection("job_deletions").document(tombstone.jobId.toString()),
                        tombstone.toMap() + (FIELD_CLOUD_UPDATED_AT to FieldValue.serverTimestamp()),
                        SetOptions.merge()
                    )
                }
                batch.commit().await()
            }
        }

        val idsToPurge = if (cursor == null) merged.keys else remoteTombstones.keys
        if (idsToPurge.isNotEmpty()) {
            val jobIds = idsToPurge.toList()
            val localChipIds = chipLevelRepo.getAllRecords().asSequence()
                .map { it.jobId }
                .filter { it in idsToPurge }
                .distinct()
                .toList()
            val localPartsIds = partsOrderRepo.partsData.value.keys.filter { it in idsToPurge }
            jobIds.chunked(450).forEach { chunk ->
                val existingJobs = jobDao.getExistingJobIds(chunk)
                if (existingJobs.isNotEmpty()) jobDao.deleteJobsPermanently(existingJobs)
                val existingEventJobs = jobEventDao.getExistingEventJobIds(chunk)
                if (existingEventJobs.isNotEmpty()) jobEventDao.deleteEventsForJobsPermanently(existingEventJobs)
            }
            localChipIds.forEach(chipLevelRepo::permanentlyDeleteChipLevelInfo)
            localPartsIds.forEach(partsOrderRepo::clearState)
        }

        advanceCursor(
            collection = SyncPreferences.COLLECTION_DELETIONS,
            previousCursor = cursor,
            docs = remoteSnapshot.documents,
            hasParseFailure = parseFailures > 0,
            earliestFailedTimestamp = earliestFailedTs
        )
        return DeletionReconcileResult(deletedIds = merged.keys, parseFailures = parseFailures)
    }

    private fun normalizeRemoteJob(remoteJob: JobEntity): JobEntity {
        val status = JobStatus.fromString(remoteJob.status)
        val isTerminal = status == JobStatus.DELIVERED || status == JobStatus.RETURN
        return if (!isTerminal && remoteJob.isArchived) {
            remoteJob.copy(isArchived = false)
        } else {
            remoteJob
        }
    }

    private suspend fun deleteCloudDocuments(
        documents: List<com.google.firebase.firestore.DocumentReference>
    ) {
        documents.chunked(450).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { document -> batch.delete(document) }
            batch.commit().await()
        }
    }

    private suspend fun removeLegacyCloudPasswords(
        documents: List<com.google.firebase.firestore.DocumentReference>
    ) {
        if (documents.isEmpty()) return
        documents.chunked(450).forEach { chunk ->
            try {
                val batch = firestore.batch()
                chunk.forEach { document ->
                    batch.update(document, "devicePassword", FieldValue.delete())
                }
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Ignore NOT_FOUND if a document was deleted between query and batch commit.
                Log.w(TAG, "Legacy password cleanup batch partially skipped", e)
            }
        }
    }

    /**
     * Bidirectional Incremental Sync (with initial/forced full catch-up when cursors are unset):
     * 1. Flushes durable local outbox mutations (jobs, customers, chip-level, events, deletions).
     * 2. Reconciles permanent deletion tombstones incrementally via cloudUpdatedAt cursor.
     * 3. Pulls only remote documents modified since each collection's saved server cursor.
     */
    suspend fun performFullManualSync(forceFullSync: Boolean = false): SyncResult = syncMutex.withLock {
        withContext(Dispatchers.IO) {
        try {
            authManager.ensureSignedIn()
            if (forceFullSync) {
                syncPreferences.clearAllCursors()
            }

            Log.d(TAG, "Sync: Starting bidirectional sync (forceFullSync=$forceFullSync)")
            val deletionReconcile = reconcilePermanentDeletions(forceFullSync)
            val permanentlyDeletedIds = deletionReconcile.deletedIds
            val deletionsParseFailures = deletionReconcile.parseFailures

            val pushStats = pushPendingChangesInternal()
            var jobsUpdatedLocally = 0
            var jobsUploadedToCloud = pushStats.jobsUploaded
            var customersSynced = pushStats.customersUploaded
            var chipLevelSynced = pushStats.chipsUploaded
            var eventsSynced = pushStats.eventsUploaded
            var ratesSynced = pushStats.ratesUploaded
            var workDaysSynced = pushStats.workDaysUploaded

            // 1. Sync Jobs
            val jobsCursor = if (forceFullSync) null else syncPreferences.getCursor(SyncPreferences.COLLECTION_JOBS)
            val remoteJobsSnapshots = queryWithCursor(firestore.collection("jobs"), jobsCursor).get().await()
            val remoteJobsMap = mutableMapOf<Long, JobEntity>()
            val deletedRemoteJobs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
            val legacyPasswordJobs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
            var jobsParseFailures = 0
            var earliestFailedJobTs: Timestamp? = null
            for (doc in remoteJobsSnapshots.documents) {
                val data = doc.data ?: continue
                try {
                    if (data.containsKey("devicePassword")) legacyPasswordJobs.add(doc.reference)
                    val remoteJob = normalizeRemoteJob(JobEntity.fromMap(data))
                    if (remoteJob.jobId <= 0L) {
                        throw IllegalArgumentException("Invalid remote jobId for document ${doc.id}")
                    }
                    if (remoteJob.jobId in permanentlyDeletedIds) {
                        deletedRemoteJobs.add(doc.reference)
                        continue
                    }
                    MonotonicTimestamp.observe(remoteJob.lastModified)
                    remoteJobsMap[remoteJob.jobId] = remoteJob
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    jobsParseFailures++
                    earliestFailedJobTs = minTimestamp(earliestFailedJobTs, doc.getTimestamp(FIELD_CLOUD_UPDATED_AT))
                    Log.e(TAG, "Error parsing remote job: ${doc.id}", e)
                }
            }
            removeLegacyCloudPasswords(legacyPasswordJobs)
            deleteCloudDocuments(deletedRemoteJobs)

            val jobsToInsert = mutableListOf<JobEntity>()
            if (jobsCursor == null) {
                val localJobsList = jobDao.getAllJobsList()
                val localJobsMap = localJobsList.associateBy { it.jobId }
                for ((jobId, remoteJob) in remoteJobsMap) {
                    val localJob = localJobsMap[jobId]
                    if (localJob == null || remoteJob.lastModified > localJob.lastModified) {
                        jobsToInsert.add(remoteJob.copy(devicePassword = localJob?.devicePassword.orEmpty()))
                        jobsUpdatedLocally++
                    } else if (localJob.lastModified > remoteJob.lastModified) {
                        uploadJobInternal(localJob)
                        jobsUploadedToCloud++
                    }
                }
                val latestDeletedIdsAfterJobs = jobDeletionDao.getAll().map { it.jobId }.toSet()
                for (localJob in localJobsList) {
                    if (!remoteJobsMap.containsKey(localJob.jobId) && localJob.jobId !in latestDeletedIdsAfterJobs) {
                        uploadJobInternal(localJob)
                        jobsUploadedToCloud++
                    }
                }
            } else {
                for ((jobId, remoteJob) in remoteJobsMap) {
                    val localJob = jobDao.getJobByIdIncludingDeleted(jobId)
                    if (localJob == null || remoteJob.lastModified > localJob.lastModified) {
                        jobsToInsert.add(remoteJob.copy(devicePassword = localJob?.devicePassword.orEmpty()))
                        jobsUpdatedLocally++
                    } else if (localJob.lastModified > remoteJob.lastModified) {
                        uploadJobInternal(localJob)
                        jobsUploadedToCloud++
                    }
                }
            }

            appDatabase.withTransaction {
                val latestDeletedIdsAfterJobs = jobDeletionDao.getAll().map { it.jobId }.toSet()
                val safeJobsToInsert = jobsToInsert.filter { candidate ->
                    if (candidate.jobId in latestDeletedIdsAfterJobs) return@filter false
                    val latestLocal = jobDao.getJobByIdIncludingDeleted(candidate.jobId)
                    latestLocal == null || candidate.lastModified > latestLocal.lastModified
                }
                if (safeJobsToInsert.isNotEmpty()) {
                    jobDao.insertJobs(safeJobsToInsert)
                }
            }
            advanceCursor(
                collection = SyncPreferences.COLLECTION_JOBS,
                previousCursor = jobsCursor,
                docs = remoteJobsSnapshots.documents,
                hasParseFailure = jobsParseFailures > 0,
                earliestFailedTimestamp = earliestFailedJobTs
            )

            // 2. Sync Customers
            val customersCursor = if (forceFullSync) null else syncPreferences.getCursor(SyncPreferences.COLLECTION_CUSTOMERS)
            val remoteCustomersSnapshots = queryWithCursor(firestore.collection("customers"), customersCursor).get().await()
            val remoteCustomersMap = mutableMapOf<String, CustomerEntity>()
            var customersParseFailures = 0
            var earliestFailedCustomerTs: Timestamp? = null
            for (doc in remoteCustomersSnapshots.documents) {
                val data = doc.data ?: continue
                try {
                    val remoteCustomer = CustomerEntity.fromMap(data)
                    if (remoteCustomer.phoneNumber.isBlank()) continue
                    MonotonicTimestamp.observe(remoteCustomer.lastModified)
                    remoteCustomersMap[remoteCustomer.phoneNumber] = remoteCustomer
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    customersParseFailures++
                    earliestFailedCustomerTs = minTimestamp(earliestFailedCustomerTs, doc.getTimestamp(FIELD_CLOUD_UPDATED_AT))
                    Log.e(TAG, "Error parsing remote customer: ${doc.id}", e)
                }
            }

            val customersToInsert = mutableListOf<CustomerEntity>()
            if (customersCursor == null) {
                val localCustomersList = customerDao.getAllCustomersList()
                val localCustomersMap = localCustomersList.associateBy { it.phoneNumber }
                for ((phone, remoteCustomer) in remoteCustomersMap) {
                    val localCustomer = localCustomersMap[phone]
                    if (localCustomer == null || remoteCustomer.lastModified > localCustomer.lastModified) {
                        customersToInsert.add(remoteCustomer)
                        customersSynced++
                    } else if (localCustomer.lastModified > remoteCustomer.lastModified) {
                        uploadCustomerInternal(localCustomer)
                        customersSynced++
                    }
                }
                for (localCustomer in localCustomersList) {
                    if (localCustomer.phoneNumber.isNotBlank() && !remoteCustomersMap.containsKey(localCustomer.phoneNumber)) {
                        uploadCustomerInternal(localCustomer)
                        customersSynced++
                    }
                }
            } else {
                for ((phone, remoteCustomer) in remoteCustomersMap) {
                    val localCustomer = customerDao.getCustomerByPhoneIncludingDeleted(phone)
                    if (localCustomer == null || remoteCustomer.lastModified > localCustomer.lastModified) {
                        customersToInsert.add(remoteCustomer)
                        customersSynced++
                    } else if (localCustomer.lastModified > remoteCustomer.lastModified) {
                        uploadCustomerInternal(localCustomer)
                        customersSynced++
                    }
                }
            }

            if (customersToInsert.isNotEmpty()) {
                appDatabase.withTransaction {
                    val safeCustomers = customersToInsert.filter { candidate ->
                        val latestLocal = customerDao.getCustomerByPhoneIncludingDeleted(candidate.phoneNumber)
                        latestLocal == null || candidate.lastModified > latestLocal.lastModified
                    }
                    if (safeCustomers.isNotEmpty()) {
                        customerDao.insertCustomers(safeCustomers)
                    }
                }
            }
            advanceCursor(
                collection = SyncPreferences.COLLECTION_CUSTOMERS,
                previousCursor = customersCursor,
                docs = remoteCustomersSnapshots.documents,
                hasParseFailure = customersParseFailures > 0,
                earliestFailedTimestamp = earliestFailedCustomerTs
            )

            // 3. Sync Chip-Level Outsource Tracking Details
            var chipParseFailures = 0
            val failedCollections = mutableListOf<String>()
            try {
                val chipCursor = if (forceFullSync) null else syncPreferences.getCursor(SyncPreferences.COLLECTION_CHIP_LEVEL)
                val remoteChipSnapshots = queryWithCursor(firestore.collection("chiplevel_tracker"), chipCursor).get().await()
                val remoteChipMap = mutableMapOf<Long, ChipLevelInfo>()
                val localChipMap = chipLevelRepo.getAllRecords().associateBy { it.jobId }
                val deletedRemoteChipRecords = mutableListOf<com.google.firebase.firestore.DocumentReference>()
                var earliestFailedChipTs: Timestamp? = null
                for (doc in remoteChipSnapshots.documents) {
                    val data = doc.data ?: continue
                    try {
                        val remoteInfo = ChipLevelInfo.fromMap(data)
                        if (remoteInfo.jobId in permanentlyDeletedIds || jobDeletionDao.isPermanentlyDeleted(remoteInfo.jobId)) {
                            deletedRemoteChipRecords.add(doc.reference)
                            continue
                        }
                        MonotonicTimestamp.observe(remoteInfo.lastSyncUpdate)
                        remoteChipMap[remoteInfo.jobId] = remoteInfo
                        val localInfo = localChipMap[remoteInfo.jobId]
                        if (localInfo == null || remoteInfo.lastSyncUpdate > localInfo.lastSyncUpdate) {
                            if (remoteInfo.isDeleted) {
                                chipLevelRepo.applyRemoteDeletion(remoteInfo)
                            } else {
                                chipLevelRepo.saveChipLevelInfo(remoteInfo, preserveLastModified = true)
                            }
                            chipLevelSynced++
                        } else if (chipCursor != null && localInfo.lastSyncUpdate > remoteInfo.lastSyncUpdate) {
                            uploadChipLevelInternal(localInfo)
                            chipLevelSynced++
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        chipParseFailures++
                        earliestFailedChipTs = minTimestamp(earliestFailedChipTs, doc.getTimestamp(FIELD_CLOUD_UPDATED_AT))
                        Log.e(TAG, "Error parsing remote chip-level info: ${doc.id}", e)
                    }
                }
                deleteCloudDocuments(deletedRemoteChipRecords)

                if (chipCursor == null) {
                    val latestDeletedIdsAfterChips = jobDeletionDao.getAll().map { it.jobId }.toSet()
                    val localModifiedChips = chipLevelRepo.getAllRecords()
                    for (localInfo in localModifiedChips) {
                        if (localInfo.jobId in latestDeletedIdsAfterChips) continue
                        val remoteInfo = remoteChipMap[localInfo.jobId]
                        if (remoteInfo == null || localInfo.lastSyncUpdate > remoteInfo.lastSyncUpdate) {
                            uploadChipLevelInternal(localInfo)
                            chipLevelSynced++
                        }
                    }
                }
                advanceCursor(
                    collection = SyncPreferences.COLLECTION_CHIP_LEVEL,
                    previousCursor = chipCursor,
                    docs = remoteChipSnapshots.documents,
                    hasParseFailure = chipParseFailures > 0,
                    earliestFailedTimestamp = earliestFailedChipTs
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                failedCollections.add("chip-level")
                Log.w(TAG, "Chip-level sync warning", e)
            }

            // 4. Sync Job Events
            var eventsParseFailures = 0
            try {
                val eventsCursor = if (forceFullSync) null else syncPreferences.getCursor(SyncPreferences.COLLECTION_EVENTS)
                var usedFallbackFullScan = false
                val remoteEventsSnap = try {
                    queryWithCursor(firestore.collectionGroup("job_events"), eventsCursor).get().await()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (eventsCursor != null && isMissingIndexException(e)) {
                        Log.e(TAG, "Incremental job_events query requires collection-group index on cloudUpdatedAt; falling back to full scan (deploy Firestore index to avoid quota blowup)", e)
                        usedFallbackFullScan = true
                        firestore.collectionGroup("job_events").get().await()
                    } else {
                        throw e
                    }
                }

                val isFullEventsPass = eventsCursor == null || usedFallbackFullScan
                val localEventsList = if (isFullEventsPass) jobEventDao.getAllEventsList() else emptyList()
                val localEventsMap = if (isFullEventsPass) localEventsList.associateBy { it.eventId } else emptyMap()
                val latestDeletedIdsForEvents = jobDeletionDao.getAll().map { it.jobId }.toSet()
                val remoteEventsMap = mutableMapOf<String, JobEventEntity>()
                val remoteRefByEventId = mutableMapOf<String, com.google.firebase.firestore.DocumentReference>()
                val eventsToInsert = mutableListOf<JobEventEntity>()
                val deletedRemoteEvents = mutableListOf<com.google.firebase.firestore.DocumentReference>()
                val jobPhoneCache = mutableMapOf<Long, String>()
                var earliestFailedEventTs: Timestamp? = null

                for (doc in remoteEventsSnap.documents) {
                    val data = doc.data ?: continue
                    try {
                        val remoteEvent = JobEventEntity.fromMap(data, doc.id)
                        MonotonicTimestamp.observe(remoteEvent.lastModified)
                        if (remoteEvent.jobId in permanentlyDeletedIds || remoteEvent.jobId in latestDeletedIdsForEvents) {
                            deletedRemoteEvents.add(doc.reference)
                            continue
                        }
                        val existing = remoteEventsMap[remoteEvent.eventId]
                        if (existing == null) {
                            remoteEventsMap[remoteEvent.eventId] = remoteEvent
                            remoteRefByEventId[remoteEvent.eventId] = doc.reference
                        } else if (remoteEvent.lastModified > existing.lastModified) {
                            remoteRefByEventId[remoteEvent.eventId]?.let { deletedRemoteEvents.add(it) }
                            remoteEventsMap[remoteEvent.eventId] = remoteEvent
                            remoteRefByEventId[remoteEvent.eventId] = doc.reference
                        } else if (remoteEvent.lastModified == existing.lastModified) {
                            // Prefer the copy under the job's current customer phone subcollection on ties.
                            val jobPhone = jobPhoneCache.getOrPut(remoteEvent.jobId) {
                                jobDao.getJobByIdIncludingDeleted(remoteEvent.jobId)
                                    ?.customerPhone?.takeIf { isValidFirestoreDocId(it) } ?: "orphans"
                            }
                            val currentParent = doc.reference.parent?.parent?.id
                            if (currentParent == jobPhone) {
                                remoteRefByEventId[remoteEvent.eventId]?.let { deletedRemoteEvents.add(it) }
                                remoteEventsMap[remoteEvent.eventId] = remoteEvent
                                remoteRefByEventId[remoteEvent.eventId] = doc.reference
                            } else {
                                deletedRemoteEvents.add(doc.reference)
                            }
                        } else {
                            deletedRemoteEvents.add(doc.reference)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        eventsParseFailures++
                        earliestFailedEventTs = minTimestamp(earliestFailedEventTs, doc.getTimestamp(FIELD_CLOUD_UPDATED_AT))
                        Log.e(TAG, "Event Sync Error: ${doc.id}", e)
                    }
                }
                for ((eventId, remoteEvent) in remoteEventsMap) {
                    if (jobDeletionDao.isPermanentlyDeleted(remoteEvent.jobId)) continue
                    val localEvent = if (isFullEventsPass) localEventsMap[eventId] else jobEventDao.getEventById(eventId)
                    if (localEvent == null || remoteEvent.lastModified > localEvent.lastModified) {
                        eventsToInsert.add(remoteEvent)
                        eventsSynced++
                    } else if (!isFullEventsPass && localEvent.lastModified > remoteEvent.lastModified) {
                        uploadEventInternal(localEvent)
                    }
                }
                deleteCloudDocuments(deletedRemoteEvents)

                if (eventsToInsert.isNotEmpty()) {
                    appDatabase.withTransaction {
                        val safeEventsToInsert = eventsToInsert.filter { candidate ->
                            if (jobDeletionDao.isPermanentlyDeleted(candidate.jobId)) return@filter false
                            val latestLocal = jobEventDao.getEventById(candidate.eventId)
                            latestLocal == null || candidate.lastModified > latestLocal.lastModified
                        }
                        if (safeEventsToInsert.isNotEmpty()) {
                            jobEventDao.insertEvents(safeEventsToInsert)
                        }
                    }
                }

                if (isFullEventsPass) {
                    for (localEvent in localEventsList) {
                        if (jobDeletionDao.isPermanentlyDeleted(localEvent.jobId)) continue
                        val remoteEvent = remoteEventsMap[localEvent.eventId]
                        if (remoteEvent == null || localEvent.lastModified > remoteEvent.lastModified) {
                            uploadEventInternal(localEvent)
                        }
                    }
                }
                advanceCursor(
                    collection = SyncPreferences.COLLECTION_EVENTS,
                    previousCursor = eventsCursor,
                    docs = remoteEventsSnap.documents,
                    hasParseFailure = eventsParseFailures > 0,
                    earliestFailedTimestamp = earliestFailedEventTs
                )
                Log.d(TAG, "Sync: eventsSynced=$eventsSynced (incremental=${!isFullEventsPass})")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                failedCollections.add("events")
                Log.w(TAG, "Event sync skipped (index may not be ready or network offline)", e)
            }

            // 5. Sync Rate Book (component_rates)
            var ratesParseFailures = 0
            try {
                val ratesCursor = if (forceFullSync) null else syncPreferences.getCursor(SyncPreferences.COLLECTION_RATES)
                val remoteRatesSnap = queryWithCursor(firestore.collection("component_rates"), ratesCursor).get().await()
                val remoteRatesMap = mutableMapOf<String, ComponentRateEntity>()
                var earliestFailedRateTs: Timestamp? = null
                for (doc in remoteRatesSnap.documents) {
                    val data = doc.data ?: continue
                    try {
                        val remoteRate = ComponentRateEntity.fromMap(data, doc.id)
                        MonotonicTimestamp.observe(remoteRate.updatedAt)
                        remoteRatesMap[remoteRate.id] = remoteRate
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ratesParseFailures++
                        earliestFailedRateTs = minTimestamp(earliestFailedRateTs, doc.getTimestamp(FIELD_CLOUD_UPDATED_AT))
                        Log.e(TAG, "Error parsing remote component rate: ${doc.id}", e)
                    }
                }

                val ratesToInsert = mutableListOf<ComponentRateEntity>()
                if (ratesCursor == null) {
                    val localRatesList = componentRateDao.getAllRatesList()
                    val localRatesMap = localRatesList.associateBy { it.id }
                    for ((id, remoteRate) in remoteRatesMap) {
                        val localRate = localRatesMap[id]
                        if (localRate == null || remoteRate.updatedAt > localRate.updatedAt) {
                            ratesToInsert.add(remoteRate)
                            ratesSynced++
                        } else if (localRate.updatedAt > remoteRate.updatedAt) {
                            uploadRateInternal(localRate)
                            ratesSynced++
                        }
                    }
                    for (localRate in localRatesList) {
                        if (!remoteRatesMap.containsKey(localRate.id)) {
                            uploadRateInternal(localRate)
                            ratesSynced++
                        }
                    }
                } else {
                    for ((id, remoteRate) in remoteRatesMap) {
                        val localRate = componentRateDao.getRateById(id)
                        if (localRate == null || remoteRate.updatedAt > localRate.updatedAt) {
                            ratesToInsert.add(remoteRate)
                            ratesSynced++
                        } else if (localRate.updatedAt > remoteRate.updatedAt) {
                            uploadRateInternal(localRate)
                            ratesSynced++
                        }
                    }
                }
                if (ratesToInsert.isNotEmpty()) {
                    appDatabase.withTransaction {
                        val safeRates = ratesToInsert.filter { candidate ->
                            val latestLocal = componentRateDao.getRateById(candidate.id)
                            latestLocal == null || candidate.updatedAt > latestLocal.updatedAt
                        }
                        if (safeRates.isNotEmpty()) {
                            componentRateDao.upsertRates(safeRates)
                        }
                    }
                }
                advanceCursor(
                    collection = SyncPreferences.COLLECTION_RATES,
                    previousCursor = ratesCursor,
                    docs = remoteRatesSnap.documents,
                    hasParseFailure = ratesParseFailures > 0,
                    earliestFailedTimestamp = earliestFailedRateTs
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                failedCollections.add("rate-book")
                Log.w(TAG, "Rate book sync warning", e)
            }

            // 6. Sync Work Days (work_days)
            var workDaysParseFailures = 0
            try {
                val workDaysCursor = if (forceFullSync) null else syncPreferences.getCursor(SyncPreferences.COLLECTION_WORK_DAYS)
                val remoteWorkDaysSnap = queryWithCursor(firestore.collection("work_days"), workDaysCursor).get().await()
                val remoteWorkDaysMap = mutableMapOf<String, WorkDayEntity>()
                var earliestFailedWorkDayTs: Timestamp? = null
                for (doc in remoteWorkDaysSnap.documents) {
                    val data = doc.data ?: continue
                    try {
                        val remoteWorkDay = WorkDayEntity.fromMap(data, doc.id)
                        MonotonicTimestamp.observe(remoteWorkDay.updatedAt)
                        remoteWorkDaysMap[remoteWorkDay.dateKey] = remoteWorkDay
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        workDaysParseFailures++
                        earliestFailedWorkDayTs = minTimestamp(earliestFailedWorkDayTs, doc.getTimestamp(FIELD_CLOUD_UPDATED_AT))
                        Log.e(TAG, "Error parsing remote work day: ${doc.id}", e)
                    }
                }

                val workDaysToInsert = mutableListOf<WorkDayEntity>()
                if (workDaysCursor == null) {
                    val localWorkDaysList = workDayDao.getAllWorkDaysList()
                    val localWorkDaysMap = localWorkDaysList.associateBy { it.dateKey }
                    for ((dateKey, remoteWorkDay) in remoteWorkDaysMap) {
                        val localWorkDay = localWorkDaysMap[dateKey]
                        if (localWorkDay == null || remoteWorkDay.updatedAt > localWorkDay.updatedAt) {
                            workDaysToInsert.add(remoteWorkDay)
                            workDaysSynced++
                        } else if (localWorkDay.updatedAt > remoteWorkDay.updatedAt) {
                            uploadWorkDayInternal(localWorkDay)
                            workDaysSynced++
                        }
                    }
                    for (localWorkDay in localWorkDaysList) {
                        if (!remoteWorkDaysMap.containsKey(localWorkDay.dateKey)) {
                            uploadWorkDayInternal(localWorkDay)
                            workDaysSynced++
                        }
                    }
                } else {
                    for ((dateKey, remoteWorkDay) in remoteWorkDaysMap) {
                        val localWorkDay = workDayDao.getWorkDayByDateKey(dateKey)
                        if (localWorkDay == null || remoteWorkDay.updatedAt > localWorkDay.updatedAt) {
                            workDaysToInsert.add(remoteWorkDay)
                            workDaysSynced++
                        } else if (localWorkDay.updatedAt > remoteWorkDay.updatedAt) {
                            uploadWorkDayInternal(localWorkDay)
                            workDaysSynced++
                        }
                    }
                }
                if (workDaysToInsert.isNotEmpty()) {
                    appDatabase.withTransaction {
                        val safeWorkDays = workDaysToInsert.filter { candidate ->
                            val latestLocal = workDayDao.getWorkDayByDateKey(candidate.dateKey)
                            latestLocal == null || candidate.updatedAt > latestLocal.updatedAt
                        }
                        if (safeWorkDays.isNotEmpty()) {
                            workDayDao.upsertWorkDays(safeWorkDays)
                        }
                    }
                }
                advanceCursor(
                    collection = SyncPreferences.COLLECTION_WORK_DAYS,
                    previousCursor = workDaysCursor,
                    docs = remoteWorkDaysSnap.documents,
                    hasParseFailure = workDaysParseFailures > 0,
                    earliestFailedTimestamp = earliestFailedWorkDayTs
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                failedCollections.add("work-days")
                Log.w(TAG, "Work days sync warning", e)
            }

            val totalParseFailures = deletionsParseFailures + jobsParseFailures + customersParseFailures + chipParseFailures + eventsParseFailures + ratesParseFailures + workDaysParseFailures
            val hasPartialFailure = totalParseFailures > 0 || failedCollections.isNotEmpty() || pushStats.failedItems > 0

            // Ensure this device has an exclusive cloud-reserved jobId block so offline creations never collide.
            if (syncPreferences.getReservedJobIdBlock() == null) {
                try {
                    reserveJobIdBlockInternal(jobDao.peekNextJobId(), JOB_ID_BLOCK_SIZE)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Job ID block reservation deferred until next online sync", e)
                }
            }
            val syncCompletedAt = System.currentTimeMillis()
            if (!hasPartialFailure) {
                _lastSyncTime.value = syncCompletedAt
                syncPreferences.setLastAutoSync(syncCompletedAt)
            }

            val statusMessage = when {
                !hasPartialFailure -> "Synchronization completed successfully."
                totalParseFailures > 0 && failedCollections.isNotEmpty() ->
                    "Sync incomplete: $totalParseFailures invalid record(s) skipped; failed collections: ${failedCollections.joinToString(", ")}."
                totalParseFailures > 0 ->
                    "Sync completed with $totalParseFailures invalid remote record(s) skipped."
                pushStats.failedItems > 0 && failedCollections.isEmpty() ->
                    "Sync incomplete: ${pushStats.failedItems} queued upload(s) failed."
                else ->
                    "Sync incomplete: failed collections: ${failedCollections.joinToString(", ")}."
            }

            SyncResult(
                success = !hasPartialFailure,
                jobsUpdatedLocally = jobsUpdatedLocally,
                jobsUploadedToCloud = jobsUploadedToCloud,
                customersSynced = customersSynced,
                chipLevelSynced = chipLevelSynced,
                eventsSynced = eventsSynced,
                ratesSynced = ratesSynced,
                workDaysSynced = workDaysSynced,
                skippedRecords = totalParseFailures,
                message = statusMessage,
                timestamp = syncCompletedAt
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Manual Sync Failed", e)
            SyncResult(
                success = false,
                message = e.localizedMessage ?: "Sync failed. Please check your internet connection."
            )
        }
        }
    }

    suspend fun wipeCloudData() = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                authManager.ensureSignedIn()
                // Delete Jobs
                val jobs = firestore.collection("jobs").get().await()
                deleteCloudDocuments(jobs.documents.map { it.reference })
                
                // Delete Customers
                val customers = firestore.collection("customers").get().await()
                deleteCloudDocuments(customers.documents.map { it.reference })
                
                // Delete ChipLevel
                val chipLevels = firestore.collection("chiplevel_tracker").get().await()
                deleteCloudDocuments(chipLevels.documents.map { it.reference })
                
                // Delete Job Events
                val events = firestore.collectionGroup("job_events").get().await()
                deleteCloudDocuments(events.documents.map { it.reference })

                // Delete Permanent Deletion Tombstones so restored jobs are not immediately purged
                val deletions = firestore.collection("job_deletions").get().await()
                deleteCloudDocuments(deletions.documents.map { it.reference })

                // Delete Rate Book entries
                val rates = firestore.collection("component_rates").get().await()
                deleteCloudDocuments(rates.documents.map { it.reference })

                // Delete Work Days entries
                val workDays = firestore.collection("work_days").get().await()
                deleteCloudDocuments(workDays.documents.map { it.reference })

                syncPreferences.clearAllCursors()
                syncOutboxDao.clearAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to wipe cloud data", e)
                throw e
            }
        }
    }

    /**
     * Conditionally writes [payload] to [docRef] inside a Firestore transaction only when
     * the remote document does not already carry a strictly newer [timestampField].
     * Returns true if written, false if skipped because cloud data is newer.
     */
    private suspend fun writeIfNotOlder(
        docRef: com.google.firebase.firestore.DocumentReference,
        timestampField: String,
        localTimestamp: Long,
        payload: Map<String, Any?>
    ): Boolean {
        return firestore.runTransaction { tx ->
            val snapshot = tx.get(docRef)
            val remoteTs = if (snapshot.exists()) {
                (snapshot.get(timestampField) as? Number)?.toLong() ?: Long.MIN_VALUE
            } else {
                Long.MIN_VALUE
            }
            if (remoteTs != Long.MIN_VALUE) {
                MonotonicTimestamp.observe(remoteTs)
            }
            if (remoteTs > localTimestamp) {
                return@runTransaction false
            }
            tx.set(docRef, payload, SetOptions.merge())
            true
        }.await()
    }

    suspend fun uploadJob(job: JobEntity) = syncMutex.withLock {
        uploadJobInternal(job)
    }

    private suspend fun uploadJobInternal(job: JobEntity) {
        if (jobDeletionDao.isPermanentlyDeleted(job.jobId)) {
            // A stale editor or queued upload must not resurrect a permanently deleted job.
            jobDao.deleteJobPermanently(job.jobId)
            jobEventDao.deleteEventsForJobPermanently(job.jobId)
            syncOutboxDao.deleteJobRelatedEntries(job.jobId.toString())
            return
        }
        try {
            authManager.ensureSignedIn()
            val docRef = firestore.collection("jobs").document(job.jobId.toString())
            val wrote = writeIfNotOlder(
                docRef = docRef,
                timestampField = "lastModified",
                localTimestamp = job.lastModified,
                payload = job.toMap() +
                    ("devicePassword" to FieldValue.delete()) +
                    (FIELD_CLOUD_UPDATED_AT to FieldValue.serverTimestamp())
            )
            if (!wrote) {
                Log.d(TAG, "Skipped stale upload for job ${job.jobId}; cloud version is newer")
            }
            syncOutboxDao.deleteIfNotNewer(SyncOutboxEntity.jobKey(job.jobId), job.lastModified)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Upload Job Fail", e)
            throw e
        }
    }

    private fun isValidFirestoreDocId(id: String): Boolean {
        if (id.isBlank() || id == "." || id == ".." || id.contains('/')) return false
        return id.toByteArray(Charsets.UTF_8).size <= 1500
    }

    private fun safeCustomerDocId(phone: String?): String =
        phone?.takeIf { isValidFirestoreDocId(it) } ?: "orphans"

    suspend fun uploadCustomer(customer: CustomerEntity) = syncMutex.withLock {
        uploadCustomerInternal(customer)
    }

    private suspend fun uploadCustomerInternal(customer: CustomerEntity) {
        if (!isValidFirestoreDocId(customer.phoneNumber)) {
            Log.w(TAG, "Skipping customer upload with invalid Firestore document ID")
            syncOutboxDao.deleteIfNotNewer(SyncOutboxEntity.customerKey(customer.phoneNumber), customer.lastModified)
            return
        }
        try {
            authManager.ensureSignedIn()
            val docRef = firestore.collection("customers").document(customer.phoneNumber)
            val wrote = writeIfNotOlder(
                docRef = docRef,
                timestampField = "lastModified",
                localTimestamp = customer.lastModified,
                payload = customer.toMap() + (FIELD_CLOUD_UPDATED_AT to FieldValue.serverTimestamp())
            )
            if (!wrote) {
                Log.d(TAG, "Skipped stale upload for customer ${customer.phoneNumber}; cloud version is newer")
            }
            syncOutboxDao.deleteIfNotNewer(SyncOutboxEntity.customerKey(customer.phoneNumber), customer.lastModified)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Upload Customer Fail", e)
            throw e
        }
    }

    suspend fun migrateJobEventsCustomerPhone(
        oldCustomerPhone: String,
        newCustomerPhone: String,
        events: List<JobEventEntity>
    ) = syncMutex.withLock {
        val oldDocId = safeCustomerDocId(oldCustomerPhone)
        val newDocId = safeCustomerDocId(newCustomerPhone)
        if (oldDocId == newDocId || events.isEmpty()) return@withLock
        withContext(Dispatchers.IO) {
            try {
                authManager.ensureSignedIn()
                val oldRefsToDelete = mutableListOf<com.google.firebase.firestore.DocumentReference>()
                for (event in events) {
                    if (jobDeletionDao.isPermanentlyDeleted(event.jobId)) continue
                    val newRef = firestore.collection("customers").document(newDocId)
                        .collection("job_events").document(event.eventId)
                    // Conditionally write so an older local event cannot overwrite a newer cloud copy.
                    writeIfNotOlder(
                        docRef = newRef,
                        timestampField = "lastModified",
                        localTimestamp = event.lastModified,
                        payload = event.toMap() + (FIELD_CLOUD_UPDATED_AT to FieldValue.serverTimestamp())
                    )
                    val oldRef = firestore.collection("customers").document(oldDocId)
                        .collection("job_events").document(event.eventId)
                    oldRefsToDelete.add(oldRef)
                }
                deleteCloudDocuments(oldRefsToDelete)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Event phone migration fail", e)
                throw e
            }
        }
    }

    suspend fun uploadEvent(event: JobEventEntity) = syncMutex.withLock {
        uploadEventInternal(event)
    }

    private suspend fun uploadEventInternal(event: JobEventEntity) {
        withContext(Dispatchers.IO) {
            if (jobDeletionDao.isPermanentlyDeleted(event.jobId)) {
                jobEventDao.deleteEventsForJobPermanently(event.jobId)
                syncOutboxDao.deleteByKey(SyncOutboxEntity.eventKey(event.eventId))
                return@withContext
            }
            try {
                authManager.ensureSignedIn()
                // Include soft-deleted jobs so event tombstones stay in the same
                // customer subcollection as their original cloud records.
                val job = jobDao.getJobByIdIncludingDeleted(event.jobId)
                val customerPhone = safeCustomerDocId(job?.customerPhone)
                val docRef = firestore.collection("customers").document(customerPhone)
                    .collection("job_events").document(event.eventId)
                writeIfNotOlder(
                    docRef = docRef,
                    timestampField = "lastModified",
                    localTimestamp = event.lastModified,
                    payload = event.toMap() + (FIELD_CLOUD_UPDATED_AT to FieldValue.serverTimestamp())
                )
                syncOutboxDao.deleteIfNotNewer(SyncOutboxEntity.eventKey(event.eventId), event.lastModified)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Upload Event Fail", e)
                throw e
            }
        }
    }

    suspend fun uploadChipLevel(info: ChipLevelInfo) = syncMutex.withLock {
        uploadChipLevelInternal(info)
    }

    private suspend fun uploadChipLevelInternal(info: ChipLevelInfo) {
        if (jobDeletionDao.isPermanentlyDeleted(info.jobId)) {
            syncOutboxDao.deleteByKey(SyncOutboxEntity.chipKey(info.jobId))
            return
        }
        try {
            authManager.ensureSignedIn()
            val docRef = firestore.collection("chiplevel_tracker").document(info.jobId.toString())
            writeIfNotOlder(
                docRef = docRef,
                timestampField = "lastSyncUpdate",
                localTimestamp = info.lastSyncUpdate,
                payload = info.toMap() + (FIELD_CLOUD_UPDATED_AT to FieldValue.serverTimestamp())
            )
            syncOutboxDao.deleteIfNotNewer(SyncOutboxEntity.chipKey(info.jobId), info.lastSyncUpdate)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Upload ChipLevel Fail", e)
            throw e
        }
    }

    suspend fun uploadRate(rate: ComponentRateEntity) = syncMutex.withLock {
        uploadRateInternal(rate)
    }

    private suspend fun uploadRateInternal(rate: ComponentRateEntity) {
        if (rate.id.isBlank()) return
        try {
            authManager.ensureSignedIn()
            val docRef = firestore.collection("component_rates").document(rate.id)
            writeIfNotOlder(
                docRef = docRef,
                timestampField = "updatedAt",
                localTimestamp = rate.updatedAt,
                payload = rate.toMap() + (FIELD_CLOUD_UPDATED_AT to FieldValue.serverTimestamp())
            )
            syncOutboxDao.deleteIfNotNewer(SyncOutboxEntity.rateKey(rate.id), rate.updatedAt)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Upload Rate Fail", e)
            throw e
        }
    }

    suspend fun uploadWorkDay(workDay: WorkDayEntity) = syncMutex.withLock {
        uploadWorkDayInternal(workDay)
    }

    private suspend fun uploadWorkDayInternal(workDay: WorkDayEntity) {
        if (workDay.dateKey.isBlank()) return
        try {
            authManager.ensureSignedIn()
            val docRef = firestore.collection("work_days").document(workDay.dateKey)
            writeIfNotOlder(
                docRef = docRef,
                timestampField = "updatedAt",
                localTimestamp = workDay.updatedAt,
                payload = workDay.toMap() + (FIELD_CLOUD_UPDATED_AT to FieldValue.serverTimestamp())
            )
            syncOutboxDao.deleteIfNotNewer(SyncOutboxEntity.workDayKey(workDay.dateKey), workDay.updatedAt)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Upload WorkDay Fail", e)
            throw e
        }
    }

    suspend fun deleteChipLevel(
        jobId: Long,
        enqueueOutbox: Boolean = true,
        deletedAt: Long = System.currentTimeMillis()
    ) = syncMutex.withLock {
        deleteChipLevelInternal(jobId, enqueueOutbox, deletedAt)
    }

    private suspend fun deleteChipLevelInternal(
        jobId: Long,
        enqueueOutbox: Boolean = true,
        deletedAt: Long = System.currentTimeMillis()
    ) {
        if (enqueueOutbox) {
            syncOutboxDao.upsert(
                SyncOutboxEntity(
                    outboxKey = SyncOutboxEntity.chipDeleteKey(jobId),
                    entityType = SyncOutboxEntity.TYPE_CHIP_DELETE,
                    entityId = jobId.toString(),
                    updatedAt = deletedAt
                )
            )
        }
        try {
            authManager.ensureSignedIn()
            // Soft-delete conditionally so a delayed/retried tombstone cannot overwrite a newer remote edit.
            val docRef = firestore.collection("chiplevel_tracker").document(jobId.toString())
            val wrote = writeIfNotOlder(
                docRef = docRef,
                timestampField = "lastSyncUpdate",
                localTimestamp = deletedAt,
                payload = mapOf(
                    "jobId" to jobId,
                    "isDeleted" to true,
                    "lastModified" to deletedAt,
                    "lastSyncUpdate" to deletedAt,
                    FIELD_CLOUD_UPDATED_AT to FieldValue.serverTimestamp()
                )
            )
            if (!wrote) {
                Log.d(TAG, "Skipped stale chip-level delete for job $jobId; cloud version is newer")
            }
            syncOutboxDao.deleteIfNotNewer(SyncOutboxEntity.chipDeleteKey(jobId), deletedAt)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Delete ChipLevel Fail", e)
            throw e
        }
    }

    suspend fun deleteJobPermanentlyFromCloud(jobId: Long, deletedAt: Long) = syncMutex.withLock {
        deleteJobPermanentlyFromCloudInternal(jobId, deletedAt)
    }

    private suspend fun deleteJobPermanentlyFromCloudInternal(jobId: Long, deletedAt: Long) {
        try {
            authManager.ensureSignedIn()
            // Events live in customer subcollections, so deleting the job document does
            // not remove them. Try to remove the history, but do not let collection-group
            // query permissions/index availability block deletion of the job itself.
            try {
                val remoteEvents = firestore.collectionGroup("job_events")
                    .whereEqualTo("jobId", jobId)
                    .get()
                    .await()

                deleteCloudDocuments(remoteEvents.documents.map { it.reference })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Event cleanup skipped for permanently deleted job $jobId", e)
            }

            val batch = firestore.batch()
            batch.set(
                firestore.collection("job_deletions").document(jobId.toString()),
                JobDeletionEntity(jobId = jobId, deletedAt = deletedAt).toMap() +
                    (FIELD_CLOUD_UPDATED_AT to FieldValue.serverTimestamp()),
                SetOptions.merge()
            )
            batch.delete(firestore.collection("jobs").document(jobId.toString()))
            batch.delete(firestore.collection("chiplevel_tracker").document(jobId.toString()))
            batch.commit().await()
            syncOutboxDao.deleteByKey(SyncOutboxEntity.jobPermDeleteKey(jobId))
            syncOutboxDao.deleteJobRelatedEntries(jobId.toString())
        } catch (e: Exception) {
            Log.e(TAG, "Delete Job Permanently Fail", e)
            throw e
        }
    }

    private fun isMissingIndexException(e: Exception): Boolean {
        if (e is FirebaseFirestoreException) {
            return e.code == FirebaseFirestoreException.Code.FAILED_PRECONDITION
        }
        val msg = e.message.orEmpty()
        return msg.contains("FAILED_PRECONDITION", ignoreCase = true) ||
            msg.contains("requires an index", ignoreCase = true)
    }

    /**
     * Atomically reserves an exclusive [blockSize]-wide jobId range from Firestore so offline
     * job creation across multiple devices can never allocate overlapping integer IDs.
     */
    suspend fun reserveJobIdBlock(
        localMinNextId: Long,
        blockSize: Long = JOB_ID_BLOCK_SIZE
    ): Pair<Long, Long> = withContext(Dispatchers.IO) {
        authManager.ensureSignedIn()
        reserveJobIdBlockInternal(localMinNextId, blockSize)
    }

    private suspend fun reserveJobIdBlockInternal(
        localMinNextId: Long,
        blockSize: Long
    ): Pair<Long, Long> {
        val counterRef = firestore.collection("metadata").document("job_id_counter")
        val block = firestore.runTransaction { tx ->
            val snapshot = tx.get(counterRef)
            val remoteNext = (snapshot.get("nextBlockStart") as? Number)?.toLong() ?: 0L
            val blockStart = maxOf(
                remoteNext,
                localMinNextId,
                com.example.jobsheetbook.data.local.entities.JobIdSequenceEntity.FIRST_JOB_ID
            )
            val blockEnd = blockStart + blockSize - 1L
            tx.set(
                counterRef,
                mapOf(
                    "nextBlockStart" to (blockEnd + 1L),
                    FIELD_CLOUD_UPDATED_AT to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            )
            blockStart to blockEnd
        }.await()
        syncPreferences.setReservedJobIdBlock(block.first, block.second)
        Log.d(TAG, "Reserved jobId block [${block.first}, ${block.second}]")
        return block
    }

    companion object {
        private const val FIELD_CLOUD_UPDATED_AT = "cloudUpdatedAt"
        private const val CURSOR_OVERLAP_SECONDS = 5L
        const val JOB_ID_BLOCK_SIZE = 1000L
    }
}
