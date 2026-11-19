package com.example.jobsheetbook

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.example.jobsheetbook.data.sync.FirestoreSyncManager
import dagger.hilt.android.HiltAndroidApp
import coil.Coil
import coil.ImageLoader
import coil.memory.MemoryCache
import javax.inject.Inject

@HiltAndroidApp
class JobSheetApplication : Application(), Configuration.Provider {
    
    @Inject
    lateinit var syncManager: FirestoreSyncManager

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var notificationStateRepo: com.example.jobsheetbook.data.repository.NotificationStateRepository

    override val workManagerConfiguration: Configuration
        get() {
            val builder = Configuration.Builder()
            if (::workerFactory.isInitialized) {
                builder.setWorkerFactory(workerFactory)
            }
            return builder.build()
        }

    override fun onCreate() {
        super.onCreate()
        
        // Global Uncaught Exception Handler to capture and persist any unexpected crash
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = java.io.StringWriter()
                throwable.printStackTrace(java.io.PrintWriter(sw))
                val stackTrace = sw.toString()
                android.util.Log.e("CRASH_HANDLER", "FATAL CRASH in thread [${thread.name}]: $stackTrace")
                
                getSharedPreferences("crash_prefs", android.content.Context.MODE_PRIVATE)
                    .edit()
                    .putString("last_crash_trace", stackTrace)
                    .putString("last_crash_thread", thread.name)
                    .putLong("last_crash_time", System.currentTimeMillis())
                    .commit()
                    
                try {
                    filesDir.resolve("last_crash.txt").writeText(stackTrace)
                } catch (_: Exception) {}
            } catch (e: Exception) {
                android.util.Log.e("CRASH_HANDLER", "Failed to save crash log", e)
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
        
        try {
            // Manual Coil setup to reduce memory cache usage below standard 25% (Optimization)
            val imageLoader = ImageLoader.Builder(this)
                .memoryCache {
                    MemoryCache.Builder(this)
                        .maxSizePercent(0.15) // 15% RAM limit
                        .build()
                }
                .build()
            Coil.setImageLoader(imageLoader)
        } catch (e: Exception) {
            android.util.Log.w("JobSheetApp", "Coil image loader setup warning", e)
        }
        
        try {
            // Enqueue one-time sync request instead of real-time listener
            val syncConstraints = androidx.work.Constraints.Builder()
                .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                .build()

            val syncRequest = androidx.work.OneTimeWorkRequestBuilder<com.example.jobsheetbook.data.sync.SyncWorker>()
                .setConstraints(syncConstraints)
                .build()

            androidx.work.WorkManager.getInstance(this).enqueueUniqueWork(
                "sync_on_launch",
                androidx.work.ExistingWorkPolicy.REPLACE,
                syncRequest
            )

            val immediateNotificationRequest = androidx.work.OneTimeWorkRequestBuilder<com.example.jobsheetbook.data.sync.NotificationWorker>()
                .build()

            androidx.work.WorkManager.getInstance(this).enqueueUniqueWork(
                "notification_on_launch",
                androidx.work.ExistingWorkPolicy.REPLACE,
                immediateNotificationRequest
            )

            scheduleWorkers()
        } catch (e: Exception) {
            android.util.Log.e("JobSheetApp", "WorkManager startup scheduling error", e)
        }

        try {
            // One-time migration: clear corrupted notification counts
            // from before the incrementCount bug fix (migration version 1)
            if (::notificationStateRepo.isInitialized && !notificationStateRepo.hasCompletedMigration(1)) {
                notificationStateRepo.clearAllStates()
                notificationStateRepo.markMigrationComplete(1)
            }
        } catch (e: Exception) {
            android.util.Log.e("JobSheetApp", "Notification state migration warning", e)
        }
    }

    private fun scheduleWorkers() {
        val constraints = androidx.work.Constraints.Builder()
            .setRequiredNetworkType(androidx.work.NetworkType.NOT_REQUIRED)
            .build()

        val notificationRequest = androidx.work.PeriodicWorkRequestBuilder<com.example.jobsheetbook.data.sync.NotificationWorker>(1, java.util.concurrent.TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()

        androidx.work.WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "job_notification_worker",
            androidx.work.ExistingPeriodicWorkPolicy.UPDATE,
            notificationRequest
        )

        val calendar = java.util.Calendar.getInstance()
        calendar.set(java.util.Calendar.HOUR_OF_DAY, 23)
        calendar.set(java.util.Calendar.MINUTE, 0)
        calendar.set(java.util.Calendar.SECOND, 0)
        if (calendar.before(java.util.Calendar.getInstance())) {
            calendar.add(java.util.Calendar.HOUR_OF_DAY, 24)
        }
        val delay = calendar.timeInMillis - System.currentTimeMillis()

        val archiveRequest = androidx.work.PeriodicWorkRequestBuilder<com.example.jobsheetbook.data.sync.ArchiveWorker>(24, java.util.concurrent.TimeUnit.HOURS)
            .setInitialDelay(delay, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()

        androidx.work.WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "job_archive_worker",
            androidx.work.ExistingPeriodicWorkPolicy.UPDATE,
            archiveRequest
        )
    }
}
