package com.example.jobsheetbook.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.jobsheetbook.data.local.entities.WorkDayEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkDayDao {

    @Query("SELECT * FROM work_days WHERE isDeleted = 0 ORDER BY dateKey DESC")
    fun getActiveWorkDays(): Flow<List<WorkDayEntity>>

    @Query("SELECT * FROM work_days")
    suspend fun getAllWorkDaysList(): List<WorkDayEntity>

    @Query("SELECT * FROM work_days WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getWorkDayByDateKey(dateKey: String): WorkDayEntity?

    @Query("SELECT * FROM work_days WHERE isDeleted = 0 AND dateKey BETWEEN :startKey AND :endKey ORDER BY dateKey ASC")
    suspend fun getWorkDaysInRange(startKey: String, endKey: String): List<WorkDayEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkDay(workDay: WorkDayEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkDays(workDays: List<WorkDayEntity>)

    @Query("UPDATE work_days SET isDeleted = 1, updatedAt = :timestamp WHERE dateKey = :dateKey")
    suspend fun softDeleteWorkDay(dateKey: String, timestamp: Long = System.currentTimeMillis())

    @Query("DELETE FROM work_days")
    suspend fun deleteAllWorkDays()
}
