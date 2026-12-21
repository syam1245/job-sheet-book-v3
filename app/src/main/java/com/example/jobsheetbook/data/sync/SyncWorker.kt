package com.example.jobsheetbook.data.sync

import android.content.Context
import android.util.Log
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

    private fun retryOrFail(reason: String, error: Throwable? = null): Result {
        if (error != null) {
            Log.w(TAG, "$reason (attempt $runAttemptCount/$MAX_RETRY_ATTEMPTS)", error)
        } else {
            Log.w(TAG, "$reason (attempt $runAttemptCount/$MAX_RETRY_ATTEMPTS)")
        }
        return if (runAttemptCount >= MAX_RETRY_ATTEMPTS) Result.failure() else Result.retry()
    }

    override suspend fun doWork(): Result {
        val pushOnly = inputData.getBoolean("push_only", false)
        if (pushOnly) {
            return try {
                val pushResult = syncManager.pushPendingChanges()
                if (pushResult.success) Result.success() else retryOrFail(pushResult.message)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                retryOrFail("Push-only sync threw", e)
            }
        }

        val lastAutoSync = syncPreferences.getLastAutoSync()
        val currentTime = System.currentTimeMillis()
        val forceSync = inputData.getBoolean("force_sync", false)

        // Throttle: Only run auto-sync if 15 minutes have passed since the last successful sync.
        // Guard against backward clock jumps (currentTime < lastAutoSync) so sync is never locked out.
        if (
            !forceSync &&
            lastAutoSync > 0L &&
            currentTime >= lastAutoSync &&
            currentTime - lastAutoSync < AUTO_SYNC_INTERVAL_MS
        ) {
            return Result.success()
        }

        return try {
            // Include pending local outbox changes and pull only incremental remote deltas.
            val syncResult = syncManager.performFullManualSync()
            if (!syncResult.success) return retryOrFail(syncResult.message)
            Result.success()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            retryOrFail("Auto-sync threw", e)
        }
    }

    companion object {
        private const val TAG = "SyncWorker"
        private const val AUTO_SYNC_INTERVAL_MS = 15 * 60 * 1000L
        private const val MAX_RETRY_ATTEMPTS = 5
    }
}
