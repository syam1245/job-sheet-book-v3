package com.example.jobsheetbook.data.sync

import android.util.Log
import com.example.jobsheetbook.data.local.dao.CustomerDao
import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.JobDeletionDao
import com.example.jobsheetbook.data.local.dao.JobEventDao
import com.example.jobsheetbook.data.local.entities.CustomerEntity
import com.example.jobsheetbook.data.local.entities.JobDeletionEntity
import com.example.jobsheetbook.data.local.entities.JobEntity
import com.example.jobsheetbook.data.local.entities.JobEventEntity
import com.example.jobsheetbook.data.repository.ChipLevelInfo
import com.example.jobsheetbook.data.repository.ChipLevelRepository
import com.example.jobsheetbook.data.repository.PartsOrderRepository
import com.example.jobsheetbook.domain.models.JobStatus
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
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
    val message: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Singleton
class FirestoreSyncManager @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val jobDao: JobDao,
    private val jobDeletionDao: JobDeletionDao,
    private val customerDao: CustomerDao,
    private val jobEventDao: JobEventDao,
    private val chipLevelRepo: ChipLevelRepository,
    private val partsOrderRepo: PartsOrderRepository
) {
    private val TAG = "FirestoreSyncManager"
    private val syncMutex = Mutex()
    private val _lastSyncTime = MutableStateFlow<Long?>(null)
    val lastSyncTime: StateFlow<Long?> = _lastSyncTime.asStateFlow()

    /**
     * Merge durable deletion markers before syncing jobs. The marker is authoritative even
     * when another device still has an old local copy of the deleted job.
     */
    private suspend fun reconcilePermanentDeletions(): Set<Long> {
        val localTombstones = jobDeletionDao.getAll().associateBy { it.jobId }
        val remoteSnapshot = firestore.collection("job_deletions").get().await()
        val remoteTombstones = remoteSnapshot.documents.mapNotNull { document ->
            val data = document.data ?: emptyMap()
            JobDeletionEntity.fromMap(data, document.id)
        }.associateBy { it.jobId }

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

        if (merged.isNotEmpty()) {
            jobDeletionDao.upsertAll(merged.values.toList())
        }

        val tombstonesToUpload = merged.values.filter { tombstone ->
            val remote = remoteTombstones[tombstone.jobId]
            remote == null || tombstone.deletedAt > remote.deletedAt
        }
        tombstonesToUpload.chunked(450).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { tombstone ->
                batch.set(
                    firestore.collection("job_deletions").document(tombstone.jobId.toString()),
                    tombstone.toMap(),
                    SetOptions.merge()
                )
            }
            batch.commit().await()
        }

        val jobIds = merged.keys.toList()
        val localChipIds = chipLevelRepo.getAllRecords().asSequence()
            .map { it.jobId }
            .filter { it in merged }
            .distinct()
            .toList()
        val localPartsIds = partsOrderRepo.partsData.value.keys.filter { it in merged }
        jobIds.chunked(450).forEach { chunk ->
            val existingJobs = jobDao.getExistingJobIds(chunk)
            if (existingJobs.isNotEmpty()) jobDao.deleteJobsPermanently(existingJobs)
            val existingEventJobs = jobEventDao.getExistingEventJobIds(chunk)
            if (existingEventJobs.isNotEmpty()) jobEventDao.deleteEventsForJobsPermanently(existingEventJobs)
        }
        localChipIds.forEach(chipLevelRepo::permanentlyDeleteChipLevelInfo)
        localPartsIds.forEach(partsOrderRepo::clearState)
        return merged.keys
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
        documents.chunked(450).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { document ->
                batch.update(document, "devicePassword", FieldValue.delete())
            }
            batch.commit().await()
        }
    }

    suspend fun syncOnce() = syncMutex.withLock {
        performInitialCatchUp()
    }

    private suspend fun performInitialCatchUp() {
        try {
            val permanentlyDeletedIds = reconcilePermanentDeletions()
            // ── Jobs ─────────────────────────────────────────────────────────
            Log.d(TAG, "CatchUp: localJobCount=${jobDao.getMaxJobId() ?: 0}")

            // A maximum local timestamp is not a safe remote cursor: another record may
            // have an older timestamp (or a device clock may be ahead). Pull the complete
            // collection and resolve each document by its own version instead.
            val remoteJobs = firestore.collection("jobs").get().await()

            Log.d(TAG, "CatchUp: remoteJobsFetched=${remoteJobs.documents.size}")

            val localJobsMap = jobDao.getAllJobsList().associateBy { it.jobId }
            val jobsToInsert = mutableListOf<JobEntity>()
            val deletedRemoteJobs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
            val legacyPasswordJobs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
            for (doc in remoteJobs.documents) {
                val data = doc.data ?: continue
                try {
                    if (data.containsKey("devicePassword")) legacyPasswordJobs.add(doc.reference)
                    val remoteJob = normalizeRemoteJob(JobEntity.fromMap(data))
                    if (remoteJob.jobId in permanentlyDeletedIds) {
                        deletedRemoteJobs.add(doc.reference)
                        continue
                    }
                    val localJob = localJobsMap[remoteJob.jobId]
                    if (localJob == null || remoteJob.lastModified > localJob.lastModified) {
                        jobsToInsert.add(remoteJob.copy(devicePassword = localJob?.devicePassword.orEmpty()))
                    }
                } catch (e: Exception) { Log.e(TAG, "Job Sync Parse Error: ${doc.id}", e) }
            }
            removeLegacyCloudPasswords(legacyPasswordJobs)
            deleteCloudDocuments(deletedRemoteJobs)
            val latestDeletedIdsAfterJobs = jobDeletionDao.getAll().map { it.jobId }.toSet()
            val safeJobsToInsert = jobsToInsert.filter { candidate ->
                if (candidate.jobId in latestDeletedIdsAfterJobs) return@filter false
                val latestLocal = jobDao.getJobByIdIncludingDeleted(candidate.jobId)
                latestLocal == null || candidate.lastModified > latestLocal.lastModified
            }
            if (safeJobsToInsert.isNotEmpty()) {
                jobDao.insertJobs(safeJobsToInsert)
            }
            Log.d(TAG, "CatchUp: jobsInserted=${safeJobsToInsert.size}")

            // ── Customers ────────────────────────────────────────────────────
            val remoteCustomers = firestore.collection("customers").get().await()

            Log.d(TAG, "CatchUp: remoteCustomersFetched=${remoteCustomers.documents.size}")

            val localCustomersMap = customerDao.getAllCustomersList().associateBy { it.phoneNumber }
            val customersToInsert = mutableListOf<CustomerEntity>()
            for (doc in remoteCustomers.documents) {
                val data = doc.data ?: continue
                try {
                    val remoteCustomer = CustomerEntity.fromMap(data)
                    if (remoteCustomer.phoneNumber.isBlank()) continue
                    val localCustomer = localCustomersMap[remoteCustomer.phoneNumber]
                    if (localCustomer == null || remoteCustomer.lastModified > localCustomer.lastModified) {
                        customersToInsert.add(remoteCustomer)
                    }
                } catch (e: Exception) { Log.e(TAG, "Customer Sync Parse Error: ${doc.id}", e) }
            }
            if (customersToInsert.isNotEmpty()) {
                customerDao.insertCustomers(customersToInsert)
            }

            // ── ChipLevel ────────────────────────────────────────────────────
            val remoteChipLevel = firestore.collection("chiplevel_tracker").get().await()
            val localChipLevel = chipLevelRepo.getAllRecords().associateBy { it.jobId }
            val deletedRemoteChipRecords = mutableListOf<com.google.firebase.firestore.DocumentReference>()

            for (doc in remoteChipLevel.documents) {
                val data = doc.data ?: continue
                try {
                    val remoteInfo = ChipLevelInfo.fromMap(data)
                    if (remoteInfo.jobId in permanentlyDeletedIds || jobDeletionDao.isPermanentlyDeleted(remoteInfo.jobId)) {
                        deletedRemoteChipRecords.add(doc.reference)
                        continue
                    }
                    val localInfo = localChipLevel[remoteInfo.jobId]
                    if (localInfo == null || remoteInfo.lastSyncUpdate > localInfo.lastSyncUpdate) {
                        if (remoteInfo.isDeleted) {
                            chipLevelRepo.applyRemoteDeletion(remoteInfo)
                        } else {
                            chipLevelRepo.saveChipLevelInfo(remoteInfo, preserveLastModified = true)
                        }
                    }
                } catch (e: Exception) { Log.e(TAG, "ChipLevel Sync Error: ${doc.id}", e) }
            }
            deleteCloudDocuments(deletedRemoteChipRecords)

            // ── Job Events ───────────────────────────────────────────────────
            try {
                val remoteEvents = firestore.collectionGroup("job_events").get().await()
                val localEventsMap = jobEventDao.getAllEventsList().associateBy { it.eventId }
                val latestDeletedIdsForEvents = jobDeletionDao.getAll().map { it.jobId }.toSet()
                val bestRemoteByEventId = mutableMapOf<String, Pair<JobEventEntity, com.google.firebase.firestore.DocumentReference>>()
                val deletedRemoteEvents = mutableListOf<com.google.firebase.firestore.DocumentReference>()

                for (doc in remoteEvents.documents) {
                    val data = doc.data ?: continue
                    try {
                        val remoteEvent = JobEventEntity.fromMap(data)
                        if (remoteEvent.jobId in permanentlyDeletedIds || remoteEvent.jobId in latestDeletedIdsForEvents) {
                            deletedRemoteEvents.add(doc.reference)
                            continue
                        }
                        val existing = bestRemoteByEventId[remoteEvent.eventId]
                        if (existing == null) {
                            bestRemoteByEventId[remoteEvent.eventId] = remoteEvent to doc.reference
                        } else if (remoteEvent.lastModified > existing.first.lastModified) {
                            deletedRemoteEvents.add(existing.second)
                            bestRemoteByEventId[remoteEvent.eventId] = remoteEvent to doc.reference
                        } else {
                            deletedRemoteEvents.add(doc.reference)
                        }
                    } catch (e: Exception) { Log.e(TAG, "Event Sync Error: ${doc.id}", e) }
                }
                val eventsToInsert = mutableListOf<JobEventEntity>()
                for ((eventId, pair) in bestRemoteByEventId) {
                    val remoteEvent = pair.first
                    if (jobDeletionDao.isPermanentlyDeleted(remoteEvent.jobId)) continue
                    val localEvent = localEventsMap[eventId]
                    if (localEvent == null || remoteEvent.lastModified > localEvent.lastModified) {
                        eventsToInsert.add(remoteEvent)
                    }
                }
                deleteCloudDocuments(deletedRemoteEvents)
                if (eventsToInsert.isNotEmpty()) {
                    jobEventDao.insertEvents(eventsToInsert)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "Event catch-up skipped (index may not be ready or offline)", e)
            }

            // Update lastSyncTime so the Dashboard "Last synced" indicator reflects
            // the automatic catch-up — not only manual syncs.
            _lastSyncTime.value = System.currentTimeMillis()

        } catch (e: Exception) {
            Log.e(TAG, "Catch-up failed", e)
            throw e
        }
    }

    /**
     * Full Bidirectional Manual Sync:
     * 1. Fetches all remote records and compares lastModified against local Room DB.
     * 2. Pushes newer/missing local jobs and customers to Firestore.
     * 3. Pulls newer/missing remote jobs and customers to local Room DB.
     * 4. Syncs Chip-Level outsource details to/from Firestore 'chiplevel_tracker'.
     */
    // Full bidirectional sync is used by both the background worker and manual action.
    // It is intended for current data volumes (<5000 jobs).
    // Add cursor-based pagination before the dataset grows beyond that scale.
    suspend fun performFullManualSync(): SyncResult = syncMutex.withLock {
        withContext(Dispatchers.IO) {
        try {
            var jobsUpdatedLocally = 0
            var jobsUploadedToCloud = 0
            var customersSynced = 0
            var chipLevelSynced = 0

            Log.d(TAG, "ManualSync: Starting full bidirectional sync")
            val permanentlyDeletedIds = reconcilePermanentDeletions()

            // 1. Sync Jobs
            val remoteJobsSnapshots = firestore.collection("jobs").get().await()
            val remoteJobsMap = mutableMapOf<Long, JobEntity>()
            val deletedRemoteJobs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
            val legacyPasswordJobs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
            for (doc in remoteJobsSnapshots.documents) {
                val data = doc.data ?: continue
                try {
                    if (data.containsKey("devicePassword")) legacyPasswordJobs.add(doc.reference)
                    val remoteJob = normalizeRemoteJob(JobEntity.fromMap(data))
                    if (remoteJob.jobId in permanentlyDeletedIds) {
                        deletedRemoteJobs.add(doc.reference)
                        continue
                    }
                    remoteJobsMap[remoteJob.jobId] = remoteJob
                } catch (e: Exception) {
                    Log.e(TAG, "Error parsing remote job: ${doc.id}", e)
                }
            }
            removeLegacyCloudPasswords(legacyPasswordJobs)
            deleteCloudDocuments(deletedRemoteJobs)

            val localJobsList = jobDao.getAllJobsList()
            val localJobsMap = localJobsList.associateBy { it.jobId }
            val jobsToInsert = mutableListOf<JobEntity>()

            for ((jobId, remoteJob) in remoteJobsMap) {
                val localJob = localJobsMap[jobId]
                if (localJob == null || remoteJob.lastModified > localJob.lastModified) {
                    jobsToInsert.add(remoteJob.copy(devicePassword = localJob?.devicePassword.orEmpty()))
                    jobsUpdatedLocally++
                } else if (localJob.lastModified > remoteJob.lastModified) {
                    uploadJob(localJob)
                    jobsUploadedToCloud++
                }
            }

            val latestDeletedIdsAfterJobs = jobDeletionDao.getAll().map { it.jobId }.toSet()
            val safeJobsToInsert = jobsToInsert.filter { candidate ->
                if (candidate.jobId in latestDeletedIdsAfterJobs) return@filter false
                val latestLocal = jobDao.getJobByIdIncludingDeleted(candidate.jobId)
                latestLocal == null || candidate.lastModified > latestLocal.lastModified
            }
            if (safeJobsToInsert.isNotEmpty()) {
                jobDao.insertJobs(safeJobsToInsert)
            }

            for (localJob in localJobsList) {
                if (!remoteJobsMap.containsKey(localJob.jobId) && localJob.jobId !in latestDeletedIdsAfterJobs) {
                    uploadJob(localJob)
                    jobsUploadedToCloud++
                }
            }

            // 2. Sync Customers
            val remoteCustomersSnapshots = firestore.collection("customers").get().await()
            val remoteCustomersMap = mutableMapOf<String, CustomerEntity>()
            for (doc in remoteCustomersSnapshots.documents) {
                val data = doc.data ?: continue
                try {
                    val remoteCustomer = CustomerEntity.fromMap(data)
                    if (remoteCustomer.phoneNumber.isBlank()) continue
                    remoteCustomersMap[remoteCustomer.phoneNumber] = remoteCustomer
                } catch (e: Exception) {
                    Log.e(TAG, "Error parsing remote customer: ${doc.id}", e)
                }
            }

            val localCustomersList = customerDao.getAllCustomersList()
            val localCustomersMap = localCustomersList.associateBy { it.phoneNumber }
            val customersToInsert = mutableListOf<CustomerEntity>()

            for ((phone, remoteCustomer) in remoteCustomersMap) {
                val localCustomer = localCustomersMap[phone]
                if (localCustomer == null || remoteCustomer.lastModified > localCustomer.lastModified) {
                    customersToInsert.add(remoteCustomer)
                    customersSynced++
                } else if (localCustomer.lastModified > remoteCustomer.lastModified) {
                    uploadCustomer(localCustomer)
                    customersSynced++
                }
            }

            if (customersToInsert.isNotEmpty()) {
                customerDao.insertCustomers(customersToInsert)
            }

            for (localCustomer in localCustomersList) {
                if (localCustomer.phoneNumber.isNotBlank() && !remoteCustomersMap.containsKey(localCustomer.phoneNumber)) {
                    uploadCustomer(localCustomer)
                    customersSynced++
                }
            }

            // 3. Sync Chip-Level Outsource Tracking Details
            try {
                val remoteChipSnapshots = firestore.collection("chiplevel_tracker").get().await()
                val remoteChipMap = mutableMapOf<Long, ChipLevelInfo>()
                val localChipMap = chipLevelRepo.getAllRecords().associateBy { it.jobId }
                val deletedRemoteChipRecords = mutableListOf<com.google.firebase.firestore.DocumentReference>()
                for (doc in remoteChipSnapshots.documents) {
                    val data = doc.data ?: continue
                    try {
                        val remoteInfo = ChipLevelInfo.fromMap(data)
                        if (remoteInfo.jobId in permanentlyDeletedIds || jobDeletionDao.isPermanentlyDeleted(remoteInfo.jobId)) {
                            deletedRemoteChipRecords.add(doc.reference)
                            continue
                        }
                        remoteChipMap[remoteInfo.jobId] = remoteInfo
                        val localInfo = localChipMap[remoteInfo.jobId]
                        if (localInfo == null || remoteInfo.lastSyncUpdate > localInfo.lastSyncUpdate) {
                            if (remoteInfo.isDeleted) {
                                chipLevelRepo.applyRemoteDeletion(remoteInfo)
                            } else {
                                chipLevelRepo.saveChipLevelInfo(remoteInfo, preserveLastModified = true)
                            }
                            chipLevelSynced++
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error parsing remote chip-level info: ${doc.id}", e)
                    }
                }
                deleteCloudDocuments(deletedRemoteChipRecords)

                val latestDeletedIdsAfterChips = jobDeletionDao.getAll().map { it.jobId }.toSet()
                val localModifiedChips = chipLevelRepo.getAllRecords()
                for (localInfo in localModifiedChips) {
                    if (localInfo.jobId in latestDeletedIdsAfterChips) continue
                    val remoteInfo = remoteChipMap[localInfo.jobId]
                    if (remoteInfo == null || localInfo.lastSyncUpdate > remoteInfo.lastSyncUpdate) {
                        uploadChipLevel(localInfo)
                        chipLevelSynced++
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "Chip-level sync warning", e)
            }

            // 4. Sync Job Events (pull from Firestore)
            try {
                val remoteEventsSnap = firestore.collectionGroup("job_events").get().await()
                val localEventsList = jobEventDao.getAllEventsList()
                val localEventsMap = localEventsList.associateBy { it.eventId }
                val latestDeletedIdsForEvents = jobDeletionDao.getAll().map { it.jobId }.toSet()
                val remoteEventsMap = mutableMapOf<String, JobEventEntity>()
                val remoteRefByEventId = mutableMapOf<String, com.google.firebase.firestore.DocumentReference>()
                val eventsToInsert = mutableListOf<JobEventEntity>()
                val deletedRemoteEvents = mutableListOf<com.google.firebase.firestore.DocumentReference>()
                var eventsSynced = 0

                for (doc in remoteEventsSnap.documents) {
                    val data = doc.data ?: continue
                    try {
                        val remoteEvent = JobEventEntity.fromMap(data)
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
                        } else {
                            deletedRemoteEvents.add(doc.reference)
                        }
                    } catch (e: Exception) { Log.e(TAG, "Event Sync Error", e) }
                }
                for ((eventId, remoteEvent) in remoteEventsMap) {
                    if (jobDeletionDao.isPermanentlyDeleted(remoteEvent.jobId)) continue
                    val localEvent = localEventsMap[eventId]
                    if (localEvent == null || remoteEvent.lastModified > localEvent.lastModified) {
                        eventsToInsert.add(remoteEvent)
                        eventsSynced++
                    }
                }
                deleteCloudDocuments(deletedRemoteEvents)

                val safeEventsToInsert = eventsToInsert.filter { !jobDeletionDao.isPermanentlyDeleted(it.jobId) }
                if (safeEventsToInsert.isNotEmpty()) {
                    jobEventDao.insertEvents(safeEventsToInsert)
                }

                for (localEvent in localEventsList) {
                    if (jobDeletionDao.isPermanentlyDeleted(localEvent.jobId)) continue
                    val remoteEvent = remoteEventsMap[localEvent.eventId]
                    if (remoteEvent == null || localEvent.lastModified > remoteEvent.lastModified) {
                        uploadEvent(localEvent)
                    }
                }
                Log.d(TAG, "FullSync: eventsSynced=$eventsSynced")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "Event full-sync skipped (index may not be ready or network offline)", e)
            }

            val syncCompletedAt = System.currentTimeMillis()
            _lastSyncTime.value = syncCompletedAt

            SyncResult(
                success = true,
                jobsUpdatedLocally = jobsUpdatedLocally,
                jobsUploadedToCloud = jobsUploadedToCloud,
                customersSynced = customersSynced,
                chipLevelSynced = chipLevelSynced,
                message = "Synchronization completed successfully.",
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
                
            } catch (e: Exception) {
                Log.e(TAG, "Failed to wipe cloud data", e)
                throw e
            }
        }
    }

    suspend fun uploadJob(job: JobEntity) {
        if (jobDeletionDao.isPermanentlyDeleted(job.jobId)) {
            // A stale editor or queued upload must not resurrect a permanently deleted job.
            jobDao.deleteJobPermanently(job.jobId)
            jobEventDao.deleteEventsForJobPermanently(job.jobId)
            return
        }
        try {
            firestore.collection("jobs").document(job.jobId.toString())
                .set(
                    job.toMap() + ("devicePassword" to FieldValue.delete()),
                    SetOptions.merge()
                ).await()
        } catch (e: Exception) {
            Log.e(TAG, "Upload Job Fail", e)
            throw e
        }
    }

    suspend fun uploadCustomer(customer: CustomerEntity) {
        if (customer.phoneNumber.isBlank()) return
        try {
            firestore.collection("customers").document(customer.phoneNumber)
                .set(customer.toMap(), SetOptions.merge()).await()
        } catch (e: Exception) {
            Log.e(TAG, "Upload Customer Fail", e)
            throw e
        }
    }

    suspend fun migrateJobEventsCustomerPhone(
        oldCustomerPhone: String,
        newCustomerPhone: String,
        events: List<JobEventEntity>
    ) {
        val oldDocId = oldCustomerPhone.takeIf { it.isNotBlank() } ?: "orphans"
        val newDocId = newCustomerPhone.takeIf { it.isNotBlank() } ?: "orphans"
        if (oldDocId == newDocId || events.isEmpty()) return
        withContext(Dispatchers.IO) {
            try {
                events.chunked(200).forEach { chunk ->
                    val batch = firestore.batch()
                    chunk.forEach { event ->
                        if (!jobDeletionDao.isPermanentlyDeleted(event.jobId)) {
                            val newRef = firestore.collection("customers").document(newDocId)
                                .collection("job_events").document(event.eventId)
                            batch.set(newRef, event.toMap(), SetOptions.merge())
                            val oldRef = firestore.collection("customers").document(oldDocId)
                                .collection("job_events").document(event.eventId)
                            batch.delete(oldRef)
                        }
                    }
                    batch.commit().await()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Event phone migration fail", e)
                throw e
            }
        }
    }

    suspend fun uploadEvent(event: JobEventEntity) {
        withContext(Dispatchers.IO) {
            if (jobDeletionDao.isPermanentlyDeleted(event.jobId)) {
                jobEventDao.deleteEventsForJobPermanently(event.jobId)
                return@withContext
            }
            try {
                // Include soft-deleted jobs so event tombstones stay in the same
                // customer subcollection as their original cloud records.
                val job = jobDao.getJobByIdIncludingDeleted(event.jobId)
                val customerPhone = job?.customerPhone?.takeIf { it.isNotBlank() } ?: "orphans"
                firestore.collection("customers").document(customerPhone)
                    .collection("job_events").document(event.eventId)
                    .set(event.toMap(), SetOptions.merge()).await()
            } catch (e: Exception) {
                Log.e(TAG, "Upload Event Fail", e)
                throw e
            }
        }
    }

    suspend fun uploadChipLevel(info: ChipLevelInfo) {
        if (jobDeletionDao.isPermanentlyDeleted(info.jobId)) return
        try {
            firestore.collection("chiplevel_tracker").document(info.jobId.toString())
                .set(info.toMap(), SetOptions.merge()).await()
        } catch (e: Exception) {
            Log.e(TAG, "Upload ChipLevel Fail", e)
            throw e
        }
    }

    suspend fun deleteChipLevel(jobId: Long) {
        try {
            // Soft-delete: set isDeleted=true so other devices see the tombstone on next sync
            // and skip the record, instead of re-inserting it from their local copy.
            firestore.collection("chiplevel_tracker").document(jobId.toString())
                .set(
                    mapOf(
                        "isDeleted" to true,
                        "lastModified" to System.currentTimeMillis(),
                        "lastSyncUpdate" to System.currentTimeMillis()
                    ),
                    SetOptions.merge()
                ).await()
        } catch (e: Exception) {
            Log.e(TAG, "Delete ChipLevel Fail", e)
            throw e
        }
    }

    suspend fun deleteJobPermanentlyFromCloud(jobId: Long, deletedAt: Long) {
        try {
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
                JobDeletionEntity(jobId = jobId, deletedAt = deletedAt).toMap(),
                SetOptions.merge()
            )
            batch.delete(firestore.collection("jobs").document(jobId.toString()))
            batch.delete(firestore.collection("chiplevel_tracker").document(jobId.toString()))
            batch.commit().await()
        } catch (e: Exception) {
            Log.e(TAG, "Delete Job Permanently Fail", e)
            throw e
        }
    }
}
