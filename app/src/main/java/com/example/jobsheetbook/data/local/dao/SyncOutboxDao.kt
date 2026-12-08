package com.example.jobsheetbook.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.jobsheetbook.data.local.entities.SyncOutboxEntity

@Dao
interface SyncOutboxDao {
    @Query("SELECT * FROM sync_outbox ORDER BY updatedAt ASC")
    suspend fun getAll(): List<SyncOutboxEntity>

    @Query("SELECT COUNT(*) FROM sync_outbox")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: SyncOutboxEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<SyncOutboxEntity>)

    @Query("DELETE FROM sync_outbox WHERE outboxKey = :outboxKey AND updatedAt <= :uploadedAt")
    suspend fun deleteIfNotNewer(outboxKey: String, uploadedAt: Long)

    @Query("DELETE FROM sync_outbox WHERE outboxKey = :outboxKey")
    suspend fun deleteByKey(outboxKey: String)

    @Query("DELETE FROM sync_outbox WHERE entityId = :jobIdStr AND entityType IN ('JOB', 'CHIP', 'CHIP_DELETE')")
    suspend fun deleteJobRelatedEntries(jobIdStr: String)

    @Query("DELETE FROM sync_outbox")
    suspend fun clearAll()
}
