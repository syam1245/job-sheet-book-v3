package com.example.jobsheetbook.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "job_id_sequence")
data class JobIdSequenceEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val nextId: Long
) {
    companion object {
        const val SINGLETON_ID = 1
        const val FIRST_JOB_ID = 12983L
    }
}
