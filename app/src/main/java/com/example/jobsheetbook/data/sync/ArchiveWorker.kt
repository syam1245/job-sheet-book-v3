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
import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.SyncOutboxDao
import com.example.jobsheetbook.data.local.entities.SyncOutboxEntity
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class ArchiveWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val jobDao: JobDao,
    private val syncOutboxDao: SyncOutboxDao
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Archiving hides finished jobs from the active list; keep their records for search and sync.
        val now = System.currentTimeMillis()
        val sevenDaysAgo = now - (7L * 24 * 60 * 60 * 1000L)

        val archiveIds = jobDao.getJobIdsEligibleForArchive(sevenDaysAgo)
        val archivedCount = jobDao.markJobsArchivedByIds(archiveIds, now)
        if (archivedCount > 0) {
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
                ExistingWorkPolicy.REPLACE,
                syncRequest
            )
        }
        return Result.success()
    }
}
