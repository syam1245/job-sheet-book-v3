package com.example.jobsheetbook.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.example.jobsheetbook.data.local.AppDatabase
import com.example.jobsheetbook.data.local.dao.SyncOutboxDao
import com.example.jobsheetbook.data.local.dao.WorkDayDao
import com.example.jobsheetbook.data.local.entities.SyncOutboxEntity
import com.example.jobsheetbook.data.local.entities.WorkDayEntity
import com.example.jobsheetbook.data.sync.FirestoreSyncManager
import com.example.jobsheetbook.data.sync.MonotonicTimestamp
import com.example.jobsheetbook.domain.workday.WorkDayAnalyzer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorkDayRepository @Inject constructor(
    private val appDatabase: AppDatabase,
    private val workDayDao: WorkDayDao,
    private val syncOutboxDao: SyncOutboxDao,
    private val syncManager: FirestoreSyncManager
) {
    val activeWorkDays: Flow<List<WorkDayEntity>> = workDayDao.getActiveWorkDays()

    private fun requireValidDateKey(dateKey: String) {
        require(WorkDayAnalyzer.parseDateKey(dateKey) != null) { "Invalid dateKey: $dateKey" }
    }

    private suspend fun uploadSafely(operation: String, upload: suspend () -> Unit) {
        try {
            upload()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("WorkDayRepository", "$operation failed; local data is retained for a later sync", e)
        }
    }

    private suspend fun saveWorkDay(dateKey: String, status: String, note: String) {
        requireValidDateKey(dateKey)
        val entity = WorkDayEntity(
            dateKey = dateKey,
            status = status,
            note = note.trim(),
            updatedAt = MonotonicTimestamp.next(),
            isDeleted = false
        )
        appDatabase.withTransaction {
            workDayDao.upsertWorkDay(entity)
            syncOutboxDao.upsert(
                SyncOutboxEntity(
                    outboxKey = SyncOutboxEntity.workDayKey(entity.dateKey),
                    entityType = SyncOutboxEntity.TYPE_WORK_DAY,
                    entityId = entity.dateKey,
                    updatedAt = entity.updatedAt
                )
            )
        }
        uploadSafely("WorkDay upload") { syncManager.uploadWorkDay(entity) }
    }

    suspend fun getWorkDaysInRange(startKey: String, endKey: String): List<WorkDayEntity> {
        return workDayDao.getWorkDaysInRange(startKey, endKey)
    }

    suspend fun markLeave(dateKey: String, note: String = "") {
        saveWorkDay(dateKey, WorkDayEntity.STATUS_ON_LEAVE, note)
    }

    suspend fun markNoJobsWorking(dateKey: String, note: String = "") {
        saveWorkDay(dateKey, WorkDayEntity.STATUS_NO_JOBS_WORKING, note)
    }

    suspend fun markAllNoJobsWorking(dateKeys: List<String>) {
        if (dateKeys.isEmpty()) return
        val now = MonotonicTimestamp.next()
        val entities = dateKeys.distinct().map { key ->
            requireValidDateKey(key)
            WorkDayEntity(
                dateKey = key,
                status = WorkDayEntity.STATUS_NO_JOBS_WORKING,
                note = "",
                updatedAt = now,
                isDeleted = false
            )
        }
        appDatabase.withTransaction {
            workDayDao.upsertWorkDays(entities)
            syncOutboxDao.upsertAll(
                entities.map { entity ->
                    SyncOutboxEntity(
                        outboxKey = SyncOutboxEntity.workDayKey(entity.dateKey),
                        entityType = SyncOutboxEntity.TYPE_WORK_DAY,
                        entityId = entity.dateKey,
                        updatedAt = entity.updatedAt
                    )
                }
            )
        }
        entities.forEach { entity ->
            uploadSafely("WorkDay batch upload") { syncManager.uploadWorkDay(entity) }
        }
    }

    suspend fun markWorkedExtra(dateKey: String, note: String = "") {
        saveWorkDay(dateKey, WorkDayEntity.STATUS_WORKED_EXTRA, note)
    }

    suspend fun clearWorkDay(dateKey: String) {
        requireValidDateKey(dateKey)
        val now = MonotonicTimestamp.next()
        val deleted = appDatabase.withTransaction {
            val existing = workDayDao.getWorkDayByDateKey(dateKey)
            workDayDao.softDeleteWorkDay(dateKey, now)
            val entity = existing?.copy(isDeleted = true, updatedAt = now)
            if (entity != null) {
                syncOutboxDao.upsert(
                    SyncOutboxEntity(
                        outboxKey = SyncOutboxEntity.workDayKey(entity.dateKey),
                        entityType = SyncOutboxEntity.TYPE_WORK_DAY,
                        entityId = entity.dateKey,
                        updatedAt = entity.updatedAt
                    )
                )
            }
            entity
        }
        if (deleted != null) {
            uploadSafely("WorkDay deletion upload") { syncManager.uploadWorkDay(deleted) }
        }
    }
}
