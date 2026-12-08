package com.example.jobsheetbook.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val syncManager: FirestoreSyncManager,
    private val syncPreferences: SyncPreferences
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val pushOnly = inputData.getBoolean("push_only", false)
        if (pushOnly) {
            return try {
                val pushResult = syncManager.pushPendingChanges()
                if (pushResult.success) Result.success() else Result.retry()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Result.retry()
            }
        }

        val lastAutoSync = syncPreferences.getLastAutoSync()
        val currentTime = System.currentTimeMillis()
        val forceSync = inputData.getBoolean("force_sync", false)

        // Throttle: Only run auto-sync if 15 minutes have passed since the last successful sync.
        // Never throttle initial sync if auto-sync has never succeeded yet.
        if (!forceSync && lastAutoSync > 0L && currentTime - lastAutoSync < 15 * 60 * 1000L) {
            return Result.success()
        }

        return try {
            // Include pending local outbox changes and pull only incremental remote deltas.
            val syncResult = syncManager.performFullManualSync()
            if (!syncResult.success) return Result.retry()
            Result.success()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.retry()
        }
    }
}
