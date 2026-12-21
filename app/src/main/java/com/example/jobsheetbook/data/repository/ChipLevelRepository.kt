package com.example.jobsheetbook.data.repository

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.Keep
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Keep
data class ChipLevelInfo(
    @SerializedName("jobId") val jobId: Long,
    @SerializedName("tmJobId") val tmJobId: String,
    @SerializedName("tmCost") val tmCost: Int = 0,
    @SerializedName("finalCost") val finalCost: Int = 0,
    @SerializedName("workDone") val workDone: String,
    @SerializedName("tmStatus") val tmStatus: String = "Not Marked", // "Not Marked", "In Hand", "Delivered"
    @SerializedName("pickedUp") val pickedUp: Boolean = false,        // Has TechMech physically collected the device?
    @SerializedName("pickedUpAt") val pickedUpAt: Long? = null,         // Timestamp when marked picked up
    @SerializedName("lastModified") val lastModified: Long = System.currentTimeMillis(),
    @SerializedName("lastSyncUpdate") val lastSyncUpdate: Long = System.currentTimeMillis(),
    // Soft-delete tombstone: set to true when deleted so Firestore sync won't re-insert it
    @SerializedName("isDeleted") val isDeleted: Boolean = false
) {
    val profit: Int get() = if (finalCost > 0) finalCost - tmCost else 0

    fun toMap(): Map<String, Any?> {
        return mapOf(
            "jobId" to jobId,
            "tmJobId" to tmJobId,
            "tmCost" to tmCost,
            "finalCost" to finalCost,
            "workDone" to workDone,
            "tmStatus" to tmStatus,
            "pickedUp" to pickedUp,
            "pickedUpAt" to pickedUpAt,
            "lastModified" to lastModified,
            "lastSyncUpdate" to lastSyncUpdate,
            "isDeleted" to isDeleted
        )
    }

    companion object {
        fun fromMap(map: Map<String, Any?>): ChipLevelInfo {
            // Default missing sync timestamps to 0L so incomplete remote records never overwrite newer local edits.
            val parsedLastModified = (map["lastModified"] as? Number)?.toLong() ?: 0L
            val parsedLastSyncUpdate = (map["lastSyncUpdate"] as? Number)?.toLong() ?: parsedLastModified
            return ChipLevelInfo(
                jobId = (map["jobId"] as? Number)?.toLong() ?: 0L,
                tmJobId = (map["tmJobId"] as? String) ?: "",
                tmCost = (map["tmCost"] as? Number)?.toInt() ?: (map["cost"] as? Number)?.toInt() ?: 0,
                finalCost = (map["finalCost"] as? Number)?.toInt() ?: 0,
                workDone = (map["workDone"] as? String) ?: "",
                tmStatus = (map["tmStatus"] as? String) ?: "Not Marked",
                // Default to false for records predating the pickedUp feature (safe migration)
                pickedUp = (map["pickedUp"] as? Boolean) ?: false,
                pickedUpAt = (map["pickedUpAt"] as? Number)?.toLong(),
                lastModified = parsedLastModified,
                lastSyncUpdate = parsedLastSyncUpdate,
                isDeleted = (map["isDeleted"] as? Boolean) ?: false
            )
        }
    }
}


@Singleton
class ChipLevelRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val prefs: SharedPreferences = context.getSharedPreferences("chiplevel_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val lock = Any()
    private val tombstonesById = mutableMapOf<Long, ChipLevelInfo>()
    @Volatile
    private var isLoaded = false

    private val _chipLevelData = MutableStateFlow<Map<Long, ChipLevelInfo>>(emptyMap())
    private val chipLevelDataReadOnly: StateFlow<Map<Long, ChipLevelInfo>> = _chipLevelData.asStateFlow()
    val chipLevelData: StateFlow<Map<Long, ChipLevelInfo>>
        get() {
            ensureLoaded()
            return chipLevelDataReadOnly
        }

    /**
     * Loads persisted chip-level records lazily on first access instead of synchronously
     * in the @Singleton constructor, keeping DI graph creation and cold startup non-blocking.
     */
    private fun ensureLoaded() {
        if (isLoaded) return
        synchronized(lock) {
            if (isLoaded) return
            _chipLevelData.value = loadAllData()
            isLoaded = true
        }
    }

    // NOTE: We do NOT use OnSharedPreferenceChangeListener here.
    // saveChipLevelInfo() already updates _chipLevelData in-memory directly (O(1)),
    // so a listener that calls loadAllData() — O(N) JSON parsing — would be pure overhead
    // and cause UI stutter when editing tracker fields with a large dataset.

    fun unregisterListener() {
        // No-op: listener was removed as part of the O(N) parsing bottleneck fix.
        // Kept for API compatibility in case callers invoke it (e.g. onCleared in ViewModel).
    }

    private fun loadAllData(): Map<Long, ChipLevelInfo> {
        val map = mutableMapOf<Long, ChipLevelInfo>()
        tombstonesById.clear()
        prefs.all.forEach { (key, value) ->
            if (value is String) {
                try {
                    val info = gson.fromJson(value, ChipLevelInfo::class.java)
                    val id = key.toLongOrNull() ?: return@forEach
                    if (info != null) {
                        if (info.isDeleted) {
                            tombstonesById[id] = info
                        } else {
                            map[id] = info
                        }
                    }
                } catch (e: Exception) {
                    // Ignore malformed JSON
                }
            }
        }
        return map
    }

    fun saveChipLevelInfo(info: ChipLevelInfo, preserveLastModified: Boolean = false): ChipLevelInfo {
        ensureLoaded()
        synchronized(lock) {
            val updatedInfo = if (preserveLastModified) {
                com.example.jobsheetbook.data.sync.MonotonicTimestamp.observe(info.lastSyncUpdate)
                // Keep the cloud version when importing. This timestamp is used for
                // conflict resolution, so replacing it with the local receipt time
                // can make an older payload appear newer than a real remote edit.
                info
            } else {
                val now = com.example.jobsheetbook.data.sync.MonotonicTimestamp.next()
                info.copy(lastModified = now, lastSyncUpdate = now)
            }
            val json = gson.toJson(updatedInfo)
            prefs.edit().putString(updatedInfo.jobId.toString(), json).apply()
            val currentMap = _chipLevelData.value.toMutableMap()
            if (updatedInfo.isDeleted) {
                currentMap.remove(updatedInfo.jobId)
                tombstonesById[updatedInfo.jobId] = updatedInfo
            } else {
                currentMap[updatedInfo.jobId] = updatedInfo
                tombstonesById.remove(updatedInfo.jobId)
            }
            _chipLevelData.value = currentMap
            return updatedInfo
        }
    }

    fun getChipLevelInfo(jobId: Long): ChipLevelInfo? {
        ensureLoaded()
        return _chipLevelData.value[jobId]
    }

    fun deleteAllRecords() {
        synchronized(lock) {
            prefs.edit().clear().apply()
            tombstonesById.clear()
            _chipLevelData.value = emptyMap()
            isLoaded = true
        }
    }

    fun deleteChipLevelInfo(jobId: Long) {
        ensureLoaded()
        synchronized(lock) {
            // Write a tombstone to SharedPreferences so uploadChipLevel() can push isDeleted=true
            // to Firestore. This prevents the record from being re-inserted during the next sync.
            val now = com.example.jobsheetbook.data.sync.MonotonicTimestamp.next()
            val existing = _chipLevelData.value[jobId] ?: tombstonesById[jobId] ?: readStoredRecord(jobId)
            val tombstone = (existing ?: ChipLevelInfo(jobId = jobId, tmJobId = "", workDone = ""))
                .copy(isDeleted = true, lastModified = now, lastSyncUpdate = now)
            val json = gson.toJson(tombstone)
            prefs.edit().putString(jobId.toString(), json).apply()
            // Remove from the in-memory active map and track in tombstone cache
            tombstonesById[jobId] = tombstone
            val currentMap = _chipLevelData.value.toMutableMap()
            currentMap.remove(jobId)
            _chipLevelData.value = currentMap
        }
    }

    /**
     * Applies a remote soft-deletion tombstone while preserving remote timestamps and
     * any existing metadata so sync does not re-stamp or re-upload a blanked record.
     */
    fun applyRemoteDeletion(remoteInfo: ChipLevelInfo) {
        ensureLoaded()
        synchronized(lock) {
            com.example.jobsheetbook.data.sync.MonotonicTimestamp.observe(remoteInfo.lastSyncUpdate)
            val existing = _chipLevelData.value[remoteInfo.jobId] ?: tombstonesById[remoteInfo.jobId] ?: readStoredRecord(remoteInfo.jobId)
            val tombstone = (existing ?: remoteInfo).copy(
                tmJobId = remoteInfo.tmJobId.ifBlank { existing?.tmJobId ?: "" },
                workDone = remoteInfo.workDone.ifBlank { existing?.workDone ?: "" },
                tmCost = if (remoteInfo.tmCost > 0) remoteInfo.tmCost else (existing?.tmCost ?: 0),
                finalCost = if (remoteInfo.finalCost > 0) remoteInfo.finalCost else (existing?.finalCost ?: 0),
                tmStatus = if (remoteInfo.tmStatus != "Not Marked") remoteInfo.tmStatus else (existing?.tmStatus ?: remoteInfo.tmStatus),
                pickedUp = remoteInfo.pickedUp || (existing?.pickedUp == true),
                pickedUpAt = remoteInfo.pickedUpAt ?: existing?.pickedUpAt,
                isDeleted = true,
                lastModified = remoteInfo.lastModified,
                lastSyncUpdate = remoteInfo.lastSyncUpdate
            )
            prefs.edit().putString(remoteInfo.jobId.toString(), gson.toJson(tombstone)).apply()
            tombstonesById[remoteInfo.jobId] = tombstone
            val currentMap = _chipLevelData.value.toMutableMap()
            currentMap.remove(remoteInfo.jobId)
            _chipLevelData.value = currentMap
        }
    }

    private fun readStoredRecord(jobId: Long): ChipLevelInfo? {
        val raw = prefs.getString(jobId.toString(), null) ?: return null
        return try {
            gson.fromJson(raw, ChipLevelInfo::class.java)
        } catch (_: Exception) {
            null
        }
    }

    fun permanentlyDeleteChipLevelInfo(jobId: Long) {
        ensureLoaded()
        synchronized(lock) {
            prefs.edit().remove(jobId.toString()).apply()
            tombstonesById.remove(jobId)
            val currentMap = _chipLevelData.value.toMutableMap()
            currentMap.remove(jobId)
            _chipLevelData.value = currentMap
        }
    }

    /**
     * Returns soft-deleted (tombstone) records from the in-memory cache (no disk/JSON scan).
     * Used by FirestoreSyncManager during manual sync to ensure deletion
     * tombstones are uploaded even if the original deleteChipLevel() call
     * failed (e.g. due to no network at deletion time).
     */
    fun getTombstones(): List<ChipLevelInfo> {
        ensureLoaded()
        return synchronized(lock) {
            tombstonesById.values.toList()
        }
    }

    /**
     * Returns the highest lastModified timestamp among all chip records (including tombstones).
     * Used by syncOnce() to query only modified chip records.
     */
    fun getMaxLastModified(): Long {
        ensureLoaded()
        return synchronized(lock) {
            val activeMax = _chipLevelData.value.values.maxOfOrNull { it.lastModified } ?: 0L
            val tombstoneMax = tombstonesById.values.maxOfOrNull { it.lastModified } ?: 0L
            maxOf(activeMax, tombstoneMax)
        }
    }

    /**
     * Returns all chip records (including soft-delete tombstones) modified after the given timestamp.
     * Used by performFullManualSync() to only upload locally modified records.
     */
    fun getChipRecordsModifiedSince(since: Long): List<ChipLevelInfo> {
        ensureLoaded()
        return synchronized(lock) {
            val active = _chipLevelData.value.values.filter { it.lastModified > since }
            val tombstones = tombstonesById.values.filter { it.lastModified > since }
            active + tombstones
        }
    }

    /** Returns every local record, including tombstones, for a full integrity sync. */
    fun getAllRecords(): List<ChipLevelInfo> {
        ensureLoaded()
        return synchronized(lock) {
            _chipLevelData.value.values.toList() + tombstonesById.values.toList()
        }
    }
}

