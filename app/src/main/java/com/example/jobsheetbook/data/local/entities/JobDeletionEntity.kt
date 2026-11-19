package com.example.jobsheetbook.data.local.entities

import androidx.annotation.Keep
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Permanent-delete marker retained so stale offline devices cannot recreate a job. */
@Keep
@Entity(tableName = "job_deletions")
data class JobDeletionEntity(
    @PrimaryKey val jobId: Long,
    val deletedAt: Long
) {
    fun toMap(): Map<String, Any> = mapOf(
        "jobId" to jobId,
        "deletedAt" to deletedAt
    )

    companion object {
        fun fromMap(map: Map<String, Any?>, documentId: String? = null): JobDeletionEntity? {
            val jobId = (map["jobId"] as? Number)?.toLong()
                ?: documentId?.toLongOrNull()
                ?: return null
            val deletedAt = (map["deletedAt"] as? Number)?.toLong() ?: 0L
            return JobDeletionEntity(jobId = jobId, deletedAt = deletedAt)
        }
    }
}
