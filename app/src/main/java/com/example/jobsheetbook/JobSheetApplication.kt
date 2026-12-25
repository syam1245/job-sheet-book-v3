package com.example.jobsheetbook

import android.app.Application
import android.content.pm.ApplicationInfo
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import coil.Coil
import coil.ImageLoader
import coil.memory.MemoryCache
import javax.inject.Inject

@HiltAndroidApp
class JobSheetApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var notificationStateRepo: com.example.jobsheetbook.data.repository.NotificationStateRepository

    @Inject
    lateinit var syncPreferences: com.example.jobsheetbook.data.sync.SyncPreferences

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
        
        // Global Uncaught Exception Handler — persist detailed stack traces only in debuggable builds
        val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                if (isDebuggable) {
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
                } else {
                    android.util.Log.e("CRASH_HANDLER", "Fatal crash (${throwable.javaClass.simpleName}) in thread [${thread.name}]")
                }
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
            // Prune stale restore temp files left behind if the app was killed mid-restore.
            Thread {
                try {
                    val cutoff = System.currentTimeMillis() - (60L * 60L * 1000L)
                    cacheDir.listFiles { file ->
                        file.isFile && file.name.startsWith("restore") && file.name.endsWith(".json")
                    }?.forEach { file ->
                        if (file.lastModified() < cutoff) file.delete()
                    }
                } catch (e: Exception) {
                    android.util.Log.w("JobSheetApp", "Stale restore temp cleanup warning", e)
                }
            }.start()

            // Enqueue one-time sync request only if outside the 15-minute throttle window
            // (guard against backward clock jumps so sync is never locked out).
            val lastAutoSync = if (::syncPreferences.isInitialized) syncPreferences.getLastAutoSync() else 0L
            val now = System.currentTimeMillis()
            val shouldSyncNow = lastAutoSync <= 0L || now < lastAutoSync || (now - lastAutoSync >= 15L * 60L * 1000L)
            if (shouldSyncNow) {
                val syncConstraints = androidx.work.Constraints.Builder()
                    .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                    .build()

                val syncRequest = androidx.work.OneTimeWorkRequestBuilder<com.example.jobsheetbook.data.sync.SyncWorker>()
                    .setConstraints(syncConstraints)
                    .build()

                androidx.work.WorkManager.getInstance(this).enqueueUniqueWork(
                    "sync_on_launch",
                    androidx.work.ExistingWorkPolicy.KEEP,
                    syncRequest
                )
            }

            val immediateNotificationRequest = androidx.work.OneTimeWorkRequestBuilder<com.example.jobsheetbook.data.sync.NotificationWorker>()
                .build()

            androidx.work.WorkManager.getInstance(this).enqueueUniqueWork(
                "notification_on_launch",
                androidx.work.ExistingWorkPolicy.KEEP,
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
            androidx.work.ExistingPeriodicWorkPolicy.KEEP,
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
            androidx.work.ExistingPeriodicWorkPolicy.KEEP,
            archiveRequest
        )
    }
}
