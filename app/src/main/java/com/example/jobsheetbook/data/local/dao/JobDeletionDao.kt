package com.example.jobsheetbook.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.jobsheetbook.data.local.entities.JobDeletionEntity

@Dao
interface JobDeletionDao {
    @Query("SELECT * FROM job_deletions")
    suspend fun getAll(): List<JobDeletionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(tombstone: JobDeletionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tombstones: List<JobDeletionEntity>)

    @Query("SELECT EXISTS(SELECT 1 FROM job_deletions WHERE jobId = :jobId)")
    suspend fun isPermanentlyDeleted(jobId: Long): Boolean

    @Query("SELECT MAX(jobId) FROM job_deletions")
    suspend fun getMaxJobId(): Long?

    @Query("DELETE FROM job_deletions")
    suspend fun clearAll()
}
