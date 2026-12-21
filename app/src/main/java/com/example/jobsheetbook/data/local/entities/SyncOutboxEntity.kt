package com.example.jobsheetbook.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Durable outbox queue for local changes that still need to be pushed to Firestore.
 * Kept separate from exported entities so backup JSON schemas remain unchanged.
 */
@Entity(tableName = "sync_outbox")
data class SyncOutboxEntity(
    @PrimaryKey
    val outboxKey: String,
    val entityType: String,
    val entityId: String,
    val updatedAt: Long
) {
    companion object {
        const val TYPE_JOB = "JOB"
        const val TYPE_CUSTOMER = "CUSTOMER"
        const val TYPE_EVENT = "EVENT"
        const val TYPE_CHIP = "CHIP"
        const val TYPE_CHIP_DELETE = "CHIP_DELETE"
        const val TYPE_JOB_PERM_DELETE = "JOB_PERM_DELETE"
        const val TYPE_RATE = "RATE"
        const val TYPE_WORK_DAY = "WORK_DAY"

        fun jobKey(jobId: Long) = "$TYPE_JOB:$jobId"
        fun customerKey(phone: String) = "$TYPE_CUSTOMER:$phone"
        fun eventKey(eventId: String) = "$TYPE_EVENT:$eventId"
        fun chipKey(jobId: Long) = "$TYPE_CHIP:$jobId"
        fun chipDeleteKey(jobId: Long) = "$TYPE_CHIP_DELETE:$jobId"
        fun jobPermDeleteKey(jobId: Long) = "$TYPE_JOB_PERM_DELETE:$jobId"
        fun rateKey(id: String) = "$TYPE_RATE:$id"
        fun workDayKey(dateKey: String) = "$TYPE_WORK_DAY:$dateKey"
    }
}
