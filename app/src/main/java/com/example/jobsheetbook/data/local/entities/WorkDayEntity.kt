package com.example.jobsheetbook.data.local.entities

import androidx.annotation.Keep
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.google.gson.annotations.SerializedName

/**
 * Tracks explicit per-day attendance/leave status for a calendar date (`dateKey` = `YYYY-MM-DD`).
 * Status values:
 * - [STATUS_ON_LEAVE]: User took leave / shop was closed on a working day.
 * - [STATUS_NO_JOBS_WORKING]: Shop was open on a working day, 0 jobs came in (suppresses re-prompting).
 * - [STATUS_WORKED_EXTRA]: Optional override when user worked on a Sunday.
 */
@Keep
@Entity(
    tableName = "work_days",
    indices = [
        Index(value = ["isDeleted", "dateKey"])
    ]
)
data class WorkDayEntity(
    @PrimaryKey
    @SerializedName("dateKey")
    val dateKey: String,
    @SerializedName("status")
    val status: String,
    @SerializedName("note")
    val note: String = "",
    @SerializedName("updatedAt")
    val updatedAt: Long = System.currentTimeMillis(),
    @SerializedName("isDeleted")
    val isDeleted: Boolean = false
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "dateKey" to dateKey,
        "status" to status,
        "note" to note,
        "updatedAt" to updatedAt,
        "isDeleted" to isDeleted
    )

    companion object {
        const val STATUS_ON_LEAVE = "ON_LEAVE"
        const val STATUS_NO_JOBS_WORKING = "NO_JOBS_WORKING"
        const val STATUS_WORKED_EXTRA = "WORKED_EXTRA"

        private val DATE_KEY_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

        fun fromMap(map: Map<String, Any?>, documentId: String? = null): WorkDayEntity {
            val dateKey = (map["dateKey"] as? String)?.takeIf { it.isNotBlank() }
                ?: documentId?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("WorkDay missing dateKey")
            if (!DATE_KEY_REGEX.matches(dateKey)) {
                throw IllegalArgumentException("WorkDay invalid dateKey: $dateKey")
            }
            val status = (map["status"] as? String)?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("WorkDay $dateKey missing status")
            return WorkDayEntity(
                dateKey = dateKey,
                status = status,
                note = (map["note"] as? String).orEmpty(),
                updatedAt = (map["updatedAt"] as? Number)?.toLong() ?: 0L,
                isDeleted = (map["isDeleted"] as? Boolean) ?: false
            )
        }
    }
}
