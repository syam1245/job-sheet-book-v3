package com.example.jobsheetbook.data.repository

import androidx.room.withTransaction
import com.example.jobsheetbook.data.local.AppDatabase
import com.example.jobsheetbook.data.local.dao.ComponentRateDao
import com.example.jobsheetbook.data.local.dao.SyncOutboxDao
import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import com.example.jobsheetbook.data.local.entities.SyncOutboxEntity
import com.example.jobsheetbook.data.sync.FirestoreSyncManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RateBookRepositoryTest {

    private val appDatabase = mockk<AppDatabase>(relaxed = true)
    private val dao = mockk<ComponentRateDao>(relaxed = true)
    private val syncOutboxDao = mockk<SyncOutboxDao>(relaxed = true)
    private val syncManager = mockk<FirestoreSyncManager>(relaxed = true)
    private lateinit var repository: RateBookRepository

    @Before
    fun setup() {
        mockkStatic("androidx.room.RoomDatabaseKt")
        coEvery { appDatabase.withTransaction(any<suspend () -> Any?>()) } coAnswers {
            val block = secondArg<suspend () -> Any?>()
            block()
        }
        repository = RateBookRepository(appDatabase, dao, syncOutboxDao, syncManager)
    }

    @After
    fun tearDown() {
        unmockkStatic("androidx.room.RoomDatabaseKt")
    }

    @Test
    fun `saveRate trims inputs clamps negatives persists new UUID and queues sync`() = runTest {
        val saved = repository.saveRate(
            name = "  Laptop charger  ",
            brand = " Dell ",
            specOrVariant = " 65W C-type ",
            category = " Charger ",
            accountsCost = -50,
            customerPrice = 2600,
            supplier = " Accounts ",
            notes = " Note "
        )

        val slot = slot<ComponentRateEntity>()
        coVerify(exactly = 1) { dao.upsertRate(capture(slot)) }
        coVerify(exactly = 1) {
            syncOutboxDao.upsert(match {
                it.entityType == SyncOutboxEntity.TYPE_RATE && it.entityId == saved.id
            })
        }
        coVerify(exactly = 1) { syncManager.uploadRate(saved) }
        assertTrue(slot.captured.id.isNotBlank())
        assertEquals(saved, slot.captured)
        assertEquals("Laptop charger", slot.captured.name)
        assertEquals("Dell", slot.captured.brand)
        assertEquals("65W C-type", slot.captured.specOrVariant)
        assertEquals("Charger", slot.captured.category)
        assertEquals(0, slot.captured.accountsCost)
        assertEquals(2600, slot.captured.customerPrice)
        assertFalse(slot.captured.isDeleted)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `saveRate rejects blank name`() = runTest {
        repository.saveRate(name = "   ", accountsCost = 1500)
    }

    @Test
    fun `deleteRate and restoreRate delegate to dao and queue sync`() = runTest {
        val item = ComponentRateEntity(id = "id-1", name = "Charger", accountsCost = 1800)
        coEvery { dao.getRateById("id-1") } returns item

        repository.deleteRate("id-1")
        coVerify(exactly = 1) { dao.softDeleteRate("id-1", any()) }
        coVerify(exactly = 1) { syncManager.uploadRate(match { it.id == "id-1" && it.isDeleted }) }

        repository.restoreRate(item.copy(isDeleted = true))
        coVerify(exactly = 1) { dao.upsertRate(match { it.id == "id-1" && !it.isDeleted }) }
        coVerify(exactly = 1) { syncManager.uploadRate(match { it.id == "id-1" && !it.isDeleted }) }
    }
}
