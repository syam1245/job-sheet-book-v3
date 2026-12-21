package com.example.jobsheetbook.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ComponentRateDao {
    @Query("SELECT * FROM component_rates WHERE isDeleted = 0 ORDER BY updatedAt DESC, name ASC")
    fun getActiveRates(): Flow<List<ComponentRateEntity>>

    @Query("SELECT * FROM component_rates")
    suspend fun getAllRatesList(): List<ComponentRateEntity>

    @Query("SELECT * FROM component_rates WHERE id = :id LIMIT 1")
    suspend fun getRateById(id: String): ComponentRateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRate(rate: ComponentRateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRates(rates: List<ComponentRateEntity>)

    @Query("UPDATE component_rates SET isDeleted = 1, updatedAt = :timestamp WHERE id = :id")
    suspend fun softDeleteRate(id: String, timestamp: Long = System.currentTimeMillis())

    @Query("DELETE FROM component_rates")
    suspend fun deleteAllRates()
}
