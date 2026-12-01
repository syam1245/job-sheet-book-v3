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
import com.example.jobsheetbook.data.local.dao.JobEventDao
import com.example.jobsheetbook.data.local.entities.JobEventEntity
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class ArchiveWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val jobDao: JobDao,
    private val jobEventDao: JobEventDao
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Archiving hides finished jobs from the active list; keep their records for search and sync.
        val now = System.currentTimeMillis()
        val sevenDaysAgo = now - (7L * 24 * 60 * 60 * 1000L)

        // Preserve pre-archive delivery/return timestamp for legacy jobs lacking a terminal event
        // before markAsArchived bumps lastModified for cloud sync.
        val legacyTerminal = jobDao.getTerminalJobsMissingEventBeforeArchive(sevenDaysAgo)
        if (legacyTerminal.isNotEmpty()) {
            jobEventDao.insertEvents(
                legacyTerminal.map { job ->
                    val desc = if (job.status == "Return") {
                        "Return"
                    } else {
                        "Delivered (Final handover date & time)"
                    }
                    JobEventEntity(
                        jobId = job.jobId,
                        timestamp = job.lastModified,
                        eventType = "STATUS_CHANGE",
                        description = desc,
                        lastModified = now
                    )
                }
            )
        }

        val archivedCount = jobDao.markAsArchived(sevenDaysAgo, now)
        if (archivedCount > 0) {
            val syncRequest = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setInputData(workDataOf("force_sync" to true))
                .build()
            androidx.work.WorkManager.getInstance(applicationContext).enqueueUniqueWork(
                "sync_after_archive",
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                syncRequest
            )
        }
        return Result.success()
    }
}
