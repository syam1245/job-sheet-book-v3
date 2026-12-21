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

    fun getReservedJobIdBlock(): Pair<Long, Long>? {
        val start = prefs.getLong(KEY_JOB_ID_BLOCK_START, -1L)
        val end = prefs.getLong(KEY_JOB_ID_BLOCK_END, -1L)
        return if (start > 0L && end >= start) start to end else null
    }

    fun setReservedJobIdBlock(start: Long, end: Long) {
        if (start <= 0L || end < start) return
        prefs.edit {
            putLong(KEY_JOB_ID_BLOCK_START, start)
            putLong(KEY_JOB_ID_BLOCK_END, end)
        }
    }

    fun clearReservedJobIdBlock() {
        prefs.edit {
            remove(KEY_JOB_ID_BLOCK_START)
            remove(KEY_JOB_ID_BLOCK_END)
        }
    }

    fun getDisplayJobSequence(year: Int): Int {
        val storedYear = prefs.getInt(KEY_DISPLAY_JOB_SEQ_YEAR, -1)
        return if (storedYear == year) prefs.getInt(KEY_DISPLAY_JOB_SEQ_LAST, 0).coerceAtLeast(0) else 0
    }

    fun getRawDisplayJobSequence(): Pair<Int, Int>? {
        val storedYear = prefs.getInt(KEY_DISPLAY_JOB_SEQ_YEAR, -1)
        val storedLast = prefs.getInt(KEY_DISPLAY_JOB_SEQ_LAST, 0)
        return if (storedYear > 0 && storedLast >= 0) storedYear to storedLast else null
    }

    fun setDisplayJobSequence(year: Int, lastSerial: Int) {
        if (year <= 0 || lastSerial < 0) return
        val currentYear = prefs.getInt(KEY_DISPLAY_JOB_SEQ_YEAR, -1)
        val currentLast = prefs.getInt(KEY_DISPLAY_JOB_SEQ_LAST, 0)
        // Never move the counter backwards within the same year or revert to an older year.
        if (year < currentYear) return
        if (year == currentYear && lastSerial < currentLast) return
        prefs.edit {
            putInt(KEY_DISPLAY_JOB_SEQ_YEAR, year)
            putInt(KEY_DISPLAY_JOB_SEQ_LAST, lastSerial)
        }
    }

    private fun cursorSecondsKey(collection: String) = "cursor_${collection}_sec"
    private fun cursorNanosKey(collection: String) = "cursor_${collection}_ns"

    companion object {
        private const val KEY_LAST_AUTO_SYNC = "last_auto_sync"
        private const val KEY_JOB_ID_BLOCK_START = "job_id_block_start"
        private const val KEY_JOB_ID_BLOCK_END = "job_id_block_end"
        private const val KEY_DISPLAY_JOB_SEQ_YEAR = "display_job_seq_year"
        private const val KEY_DISPLAY_JOB_SEQ_LAST = "display_job_seq_last"

        const val COLLECTION_JOBS = "jobs"
        const val COLLECTION_CUSTOMERS = "customers"
        const val COLLECTION_CHIP_LEVEL = "chiplevel_tracker"
        const val COLLECTION_EVENTS = "job_events"
        const val COLLECTION_DELETIONS = "job_deletions"
        const val COLLECTION_RATES = "component_rates"
        const val COLLECTION_WORK_DAYS = "work_days"

        private val ALL_COLLECTIONS = listOf(
            COLLECTION_JOBS,
            COLLECTION_CUSTOMERS,
            COLLECTION_CHIP_LEVEL,
            COLLECTION_EVENTS,
            COLLECTION_DELETIONS,
            COLLECTION_RATES,
            COLLECTION_WORK_DAYS
        )
    }
}
