package com.example.jobsheetbook.data.repository

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.Keep
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Keep
data class JobNotificationState(
    @SerializedName("jobId") val jobId: Long,
    @SerializedName("notifyCount") val notifyCount: Int = 0,
    @SerializedName("snoozedUntil") val snoozedUntil: Long = 0L,
    @SerializedName("lastNotifiedAt") val lastNotifiedAt: Long = 0L
)

@Singleton
class NotificationStateRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("notification_state_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val lock = Any()

    fun getState(jobId: Long): JobNotificationState = synchronized(lock) {
        val json = prefs.getString("job_state_$jobId", null) ?: return JobNotificationState(jobId = jobId)
        return try {
            gson.fromJson(json, JobNotificationState::class.java) ?: JobNotificationState(jobId = jobId)
        } catch (e: Exception) {
            JobNotificationState(jobId = jobId)
        }
    }

    fun saveState(state: JobNotificationState) {
        synchronized(lock) {
            val json = gson.toJson(state)
            prefs.edit().putString("job_state_${state.jobId}", json).apply()
        }
    }

    fun resetState(jobId: Long) {
        synchronized(lock) {
            prefs.edit().remove("job_state_$jobId").apply()
        }
    }


    fun snooze(jobId: Long, weeks: Int) {
        synchronized(lock) {
            val current = getState(jobId)
            val snoozedUntil = System.currentTimeMillis() + weeks * 7L * 24 * 60 * 60 * 1000L
            saveState(current.copy(snoozedUntil = snoozedUntil, notifyCount = 0))
        }
    }

    fun isSnoozed(jobId: Long): Boolean {
        return getState(jobId).snoozedUntil > System.currentTimeMillis()
    }

    fun incrementCount(jobId: Long): Int = synchronized(lock) {
        val current = getState(jobId)
        val updated = current.copy(
            notifyCount = current.notifyCount + 1,
            lastNotifiedAt = System.currentTimeMillis()
        )
        saveState(updated)
        return updated.notifyCount
    }

    fun clearAllStates() {
        synchronized(lock) {
            val migrationVersion = prefs.getInt("migration_version", 0)
            prefs.edit().clear().apply()
            // Preserve the migration marker so completed migrations don't re-run
            if (migrationVersion > 0) {
                prefs.edit().putInt("migration_version", migrationVersion).apply()
            }
        }
    }

    fun hasCompletedMigration(version: Int): Boolean = synchronized(lock) {
        return prefs.getInt("migration_version", 0) >= version
    }

    fun markMigrationComplete(version: Int) {
        synchronized(lock) {
            prefs.edit().putInt("migration_version", version).apply()
        }
    }
}
