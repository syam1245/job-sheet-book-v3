package com.example.jobsheetbook.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.example.jobsheetbook.data.local.AppDatabase
import com.example.jobsheetbook.data.local.dao.ComponentRateDao
import com.example.jobsheetbook.data.local.dao.SyncOutboxDao
import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import com.example.jobsheetbook.data.local.entities.SyncOutboxEntity
import com.example.jobsheetbook.data.sync.FirestoreSyncManager
import com.example.jobsheetbook.data.sync.MonotonicTimestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single source of truth for user-managed component rates.
 */
@Singleton
class RateBookRepository @Inject constructor(
    private val appDatabase: AppDatabase,
    private val componentRateDao: ComponentRateDao,
    private val syncOutboxDao: SyncOutboxDao,
    private val syncManager: FirestoreSyncManager
) {
    val activeRates: Flow<List<ComponentRateEntity>> = componentRateDao.getActiveRates()

    private suspend fun uploadSafely(operation: String, upload: suspend () -> Unit) {
        try {
            upload()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("RateBookRepository", "$operation failed; local data is retained for a later sync", e)
        }
    }

    suspend fun saveRate(
        id: String? = null,
        name: String,
        brand: String = "",
        specOrVariant: String = "",
        category: String = "",
        accountsCost: Int,
        customerPrice: Int? = null,
        supplier: String = "",
        notes: String = ""
    ): ComponentRateEntity {
        val cleanName = name.trim()
        require(cleanName.isNotBlank()) { "Component name cannot be blank" }

        val entity = ComponentRateEntity(
            id = id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
            name = cleanName,
            brand = brand.trim(),
            specOrVariant = specOrVariant.trim(),
            category = category.trim(),
            accountsCost = accountsCost.coerceAtLeast(0),
            customerPrice = customerPrice?.coerceAtLeast(0),
            supplier = supplier.trim(),
            notes = notes.trim(),
            updatedAt = MonotonicTimestamp.next(),
            isDeleted = false
        )
        appDatabase.withTransaction {
            componentRateDao.upsertRate(entity)
            syncOutboxDao.upsert(
                SyncOutboxEntity(
                    outboxKey = SyncOutboxEntity.rateKey(entity.id),
                    entityType = SyncOutboxEntity.TYPE_RATE,
                    entityId = entity.id,
                    updatedAt = entity.updatedAt
                )
            )
        }
        uploadSafely("Rate upload") { syncManager.uploadRate(entity) }
        return entity
    }

    suspend fun deleteRate(id: String) {
        val now = MonotonicTimestamp.next()
        val deletedRate = appDatabase.withTransaction {
            val existing = componentRateDao.getRateById(id)
            componentRateDao.softDeleteRate(id, now)
            val rate = existing?.copy(isDeleted = true, updatedAt = now)
            if (rate != null) {
                syncOutboxDao.upsert(
                    SyncOutboxEntity(
                        outboxKey = SyncOutboxEntity.rateKey(rate.id),
                        entityType = SyncOutboxEntity.TYPE_RATE,
                        entityId = rate.id,
                        updatedAt = rate.updatedAt
                    )
                )
            }
            rate
        }
        if (deletedRate != null) {
            uploadSafely("Rate deletion upload") { syncManager.uploadRate(deletedRate) }
        }
    }

    suspend fun restoreRate(rate: ComponentRateEntity) {
        val cleanName = rate.name.trim()
        require(cleanName.isNotBlank()) { "Component name cannot be blank" }
        val restored = rate.copy(
            name = cleanName,
            accountsCost = rate.accountsCost.coerceAtLeast(0),
            customerPrice = rate.customerPrice?.coerceAtLeast(0),
            isDeleted = false,
            updatedAt = MonotonicTimestamp.next()
        )
        appDatabase.withTransaction {
            componentRateDao.upsertRate(restored)
            syncOutboxDao.upsert(
                SyncOutboxEntity(
                    outboxKey = SyncOutboxEntity.rateKey(restored.id),
                    entityType = SyncOutboxEntity.TYPE_RATE,
                    entityId = restored.id,
                    updatedAt = restored.updatedAt
                )
            )
        }
        uploadSafely("Rate restore upload") { syncManager.uploadRate(restored) }
    }

    suspend fun getAllRatesList(): List<ComponentRateEntity> {
        return componentRateDao.getAllRatesList()
    }
}
