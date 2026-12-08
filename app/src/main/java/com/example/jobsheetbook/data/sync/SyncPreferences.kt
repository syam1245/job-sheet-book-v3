package com.example.jobsheetbook.data.sync

import android.content.Context
import androidx.core.content.edit
import com.google.firebase.Timestamp
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists shared sync throttling timestamps and per-collection Firestore server-timestamp cursors.
 */
@Singleton
class SyncPreferences @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("sync_timestamps", Context.MODE_PRIVATE)

    fun getLastAutoSync(): Long = prefs.getLong(KEY_LAST_AUTO_SYNC, 0L)

    fun setLastAutoSync(timestamp: Long) {
        prefs.edit { putLong(KEY_LAST_AUTO_SYNC, timestamp) }
    }

    fun getCursor(collection: String): Timestamp? {
        val seconds = prefs.getLong(cursorSecondsKey(collection), -1L)
        if (seconds < 0L) return null
        val nanos = prefs.getInt(cursorNanosKey(collection), 0)
        return Timestamp(seconds, nanos)
    }

    fun setCursor(collection: String, timestamp: Timestamp) {
        val current = getCursor(collection)
        if (current != null && timestamp <= current) return
        prefs.edit {
            putLong(cursorSecondsKey(collection), timestamp.seconds)
            putInt(cursorNanosKey(collection), timestamp.nanoseconds)
        }
    }

    fun clearAllCursors() {
        prefs.edit {
            ALL_COLLECTIONS.forEach { collection ->
                remove(cursorSecondsKey(collection))
                remove(cursorNanosKey(collection))
            }
        }
    }

    private fun cursorSecondsKey(collection: String) = "cursor_${collection}_sec"
    private fun cursorNanosKey(collection: String) = "cursor_${collection}_ns"

    companion object {
        private const val KEY_LAST_AUTO_SYNC = "last_auto_sync"

        const val COLLECTION_JOBS = "jobs"
        const val COLLECTION_CUSTOMERS = "customers"
        const val COLLECTION_CHIP_LEVEL = "chiplevel_tracker"
        const val COLLECTION_EVENTS = "job_events"
        const val COLLECTION_DELETIONS = "job_deletions"

        private val ALL_COLLECTIONS = listOf(
            COLLECTION_JOBS,
            COLLECTION_CUSTOMERS,
            COLLECTION_CHIP_LEVEL,
            COLLECTION_EVENTS,
            COLLECTION_DELETIONS
        )
    }
}
