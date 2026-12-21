package com.example.jobsheetbook.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import androidx.room.withTransaction
import com.example.jobsheetbook.data.local.AppDatabase
import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.SyncOutboxDao
import com.example.jobsheetbook.data.local.entities.SyncOutboxEntity
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class ArchiveWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val appDatabase: AppDatabase,
    private val jobDao: JobDao,
    private val syncOutboxDao: SyncOutboxDao
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            // Archiving hides finished jobs from the active list; keep their records for search and sync.
            val now = System.currentTimeMillis()
            val sevenDaysAgo = now - (7L * 24 * 60 * 60 * 1000L)

            val archivedCount = appDatabase.withTransaction {
                val archiveIds = jobDao.getJobIdsEligibleForArchive(sevenDaysAgo)
                val count = jobDao.markJobsArchivedByIds(archiveIds, now)
                if (count > 0) {
                    syncOutboxDao.upsertAll(
                        archiveIds.map { jobId ->
                            SyncOutboxEntity(
                                outboxKey = SyncOutboxEntity.jobKey(jobId),
                                entityType = SyncOutboxEntity.TYPE_JOB,
                                entityId = jobId.toString(),
                                updatedAt = now
                            )
                        }
                    )
                }
                count
            }
            if (archivedCount > 0) {

                val syncRequest = OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    )
                    .setInputData(workDataOf("push_only" to true))
                    .build()
                androidx.work.WorkManager.getInstance(applicationContext).enqueueUniqueWork(
                    "sync_after_archive",
                    ExistingWorkPolicy.KEEP,
                    syncRequest
                )
            }
            Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("ArchiveWorker", "Archive pass failed", e)
            if (runAttemptCount >= 3) Result.failure() else Result.retry()
        }
    }
}
