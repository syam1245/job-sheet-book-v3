package com.example.jobsheetbook.util

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.example.jobsheetbook.data.local.AppDatabase
import com.example.jobsheetbook.data.local.dao.ComponentRateDao
import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.JobEventDao
import com.example.jobsheetbook.data.local.dao.WorkDayDao
import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import com.example.jobsheetbook.data.local.entities.JobEntity
import com.example.jobsheetbook.data.local.entities.WorkDayEntity
import com.example.jobsheetbook.data.repository.ChipLevelRepository
import com.example.jobsheetbook.data.repository.PartsOrderRepository
import com.example.jobsheetbook.data.sync.SyncPreferences
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataExportManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val appDatabase = mockk<AppDatabase>(relaxed = true)
    private val componentRateDao = mockk<ComponentRateDao>(relaxed = true)
    private val workDayDao = mockk<WorkDayDao>(relaxed = true)
    private val jobDao = mockk<JobDao>(relaxed = true)
    private val jobEventDao = mockk<JobEventDao>(relaxed = true)
    private val chipLevelRepo = mockk<ChipLevelRepository>(relaxed = true)
    private val partsOrderRepo = mockk<PartsOrderRepository>(relaxed = true)
    private val syncPreferences = mockk<SyncPreferences>(relaxed = true)
    private val context = mockk<Context>(relaxed = true)

    private lateinit var manager: DataExportManager

    @Before
    fun setup() {
        mockkStatic(Log::class)
        every { Log.e(any(), any(), any()) } returns 0
        every { Log.e(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        mockkStatic("androidx.room.RoomDatabaseKt")
        val transactionLambda = slot<suspend () -> Any?>()
        coEvery { appDatabase.withTransaction(capture(transactionLambda)) } coAnswers {
            transactionLambda.captured.invoke()
        }
        every { context.getExternalFilesDir(any()) } returns null
        every { context.filesDir } returns tempFolder.root
        every { appDatabase.componentRateDao() } returns componentRateDao
        every { appDatabase.workDayDao() } returns workDayDao
        every { chipLevelRepo.chipLevelData } returns MutableStateFlow(emptyMap())
        every { partsOrderRepo.partsData } returns MutableStateFlow(emptyMap())
        manager = DataExportManager(appDatabase, jobDao, jobEventDao, chipLevelRepo, partsOrderRepo, syncPreferences, context)
    }

    @After
    fun tearDown() {
        unmockkStatic("androidx.room.RoomDatabaseKt")
        unmockkStatic(Log::class)
    }

    @Test
    fun `exportCustomerList keeps blank-phone walk-ins distinct and excludes deleted jobs`() = runTest {
        val walkInA = JobEntity(
            jobId = 1L,
            customerPhone = "",
            customerName = "Walk-in A",
            createdAt = 1000L,
            itemType = "Laptop",
            make = "Dell",
            model = "XPS",
            serialNumber = "",
            devicePassword = "",
            remarks = ""
        )
        val walkInB = JobEntity(
            jobId = 2L,
            customerPhone = "",
            customerName = "Walk-in B",
            createdAt = 2000L,
            itemType = "Desktop",
            make = "HP",
            model = "Pro",
            serialNumber = "",
            devicePassword = "",
            remarks = ""
        )
        val deletedOnlyCustomer = JobEntity(
            jobId = 3L,
            customerPhone = "9876543210",
            customerName = "Deleted Person",
            createdAt = 3000L,
            itemType = "Laptop",
            make = "Asus",
            model = "Zen",
            serialNumber = "",
            devicePassword = "",
            remarks = "",
            isDeleted = true
        )
        coEvery { jobDao.getAllJobsList() } returns listOf(walkInA, walkInB, deletedOnlyCustomer)

        val file = manager.exportCustomerList(CustomerScope.ALL, ExportFormat.CSV)
        val lines = file.readLines()

        // Header + 2 distinct walk-ins (deleted job excluded)
        assertEquals(3, lines.size)
        val body = lines.joinToString("\n")
        assertTrue(body.contains("Walk-in A"))
        assertTrue(body.contains("Walk-in B"))
        assertFalse(body.contains("Deleted Person"))
    }

    @Test(expected = CancellationException::class)
    fun `restoreDatabase rethrows CancellationException instead of returning false`() = runTest {
        val backupFile = tempFolder.newFile("backup.json")
        backupFile.writeText(
            """{"jobs": [{"jobId": 1, "customerPhone": "9876543210", "customerName": "Test", "itemType": "Laptop", "make": "Dell", "model": "XPS", "serialNumber": "", "devicePassword": "", "remarks": ""}]}"""
        )
        coEvery { chipLevelRepo.getAllRecords() } throws CancellationException("Cancelled by caller")

        manager.restoreDatabase(backupFile)
    }

    @Test
    fun `restoreDatabase rejects empty backup to prevent accidental wipe`() = runTest {
        val backupFile = tempFolder.newFile("empty_backup.json")
        backupFile.writeText("""{"jobs": []}""")

        val ok = manager.restoreDatabase(backupFile)
        assertFalse(ok)
        coVerify(exactly = 0) { jobDao.deleteAllJobs() }
        coVerify(exactly = 0) { componentRateDao.deleteAllRates() }
    }

    @Test
    fun `exportDatabase JSON includes active component_rates and excludes soft-deleted ones`() = runTest {
        val activeRate = ComponentRateEntity(
            id = "r1",
            name = "Laptop charger",
            brand = "Dell",
            specOrVariant = "65W C-type",
            accountsCost = 2200,
            isDeleted = false
        )
        val deletedRate = ComponentRateEntity(
            id = "r2",
            name = "Old part",
            accountsCost = 500,
            isDeleted = true
        )
        coEvery { jobDao.getAllJobsList() } returns emptyList()
        coEvery { jobEventDao.getAllEventsList() } returns emptyList()
        coEvery { componentRateDao.getAllRatesList() } returns listOf(activeRate, deletedRate)

        val file = manager.exportDatabase(ExportScope.FULL_HISTORY, ExportFormat.JSON)
        val json = file.readText()

        assertTrue(json.contains("\"component_rates\""))
        assertTrue(json.contains("Laptop charger"))
        assertFalse(json.contains("Old part"))
    }

    @Test
    fun `restoreDatabase keeps existing component_rates when backup omits key and strips devicePassword`() = runTest {
        val backupFile = tempFolder.newFile("legacy_backup.json")
        backupFile.writeText(
            """{"jobs": [{"jobId": 1, "customerPhone": "9876543210", "customerName": "Test", "itemType": "Laptop", "make": "Dell", "model": "XPS", "serialNumber": "", "devicePassword": "secret-password", "remarks": ""}]}"""
        )
        every { chipLevelRepo.getAllRecords() } returns emptyList()

        val ok = manager.restoreDatabase(backupFile)
        assertTrue(ok)
        coVerify(exactly = 0) { componentRateDao.deleteAllRates() }
        val jobsSlot = slot<List<JobEntity>>()
        coVerify(exactly = 1) { jobDao.insertJobs(capture(jobsSlot)) }
        assertEquals("", jobsSlot.captured.single().devicePassword)
    }

    @Test
    fun `restoreDatabase replaces component_rates when key is present`() = runTest {
        val backupFile = tempFolder.newFile("v17_backup.json")
        backupFile.writeText(
            """
            {
              "jobs": [],
              "component_rates": [
                {
                  "id": "r1",
                  "name": "Laptop charger",
                  "brand": "HP",
                  "specOrVariant": "65W",
                  "category": "Charger",
                  "accountsCost": 1500,
                  "customerPrice": 2000,
                  "supplier": "Accounts",
                  "notes": "",
                  "updatedAt": 12345,
                  "isDeleted": false
                }
              ]
            }
            """.trimIndent()
        )
        every { chipLevelRepo.getAllRecords() } returns emptyList()

        val ok = manager.restoreDatabase(backupFile)
        assertTrue(ok)
        coVerify(exactly = 1) { componentRateDao.deleteAllRates() }
        val ratesSlot = slot<List<ComponentRateEntity>>()
        coVerify(exactly = 1) { componentRateDao.upsertRates(capture(ratesSlot)) }
        assertEquals(1, ratesSlot.captured.size)
        assertEquals(1500, ratesSlot.captured[0].accountsCost)
        assertEquals(2000, ratesSlot.captured[0].customerPrice)
    }

    @Test
    fun `exportDatabase JSON includes active work_days and excludes soft-deleted ones`() = runTest {
        val leaveDay = WorkDayEntity(dateKey = "2026-12-17", status = WorkDayEntity.STATUS_ON_LEAVE, note = "Personal", isDeleted = false)
        val deletedDay = WorkDayEntity(dateKey = "2026-12-16", status = WorkDayEntity.STATUS_ON_LEAVE, isDeleted = true)
        coEvery { jobDao.getAllJobsList() } returns emptyList()
        coEvery { jobEventDao.getAllEventsList() } returns emptyList()
        coEvery { componentRateDao.getAllRatesList() } returns emptyList()
        coEvery { workDayDao.getAllWorkDaysList() } returns listOf(leaveDay, deletedDay)

        val file = manager.exportDatabase(ExportScope.FULL_HISTORY, ExportFormat.JSON)
        val json = file.readText()

        assertTrue(json.contains("\"work_days\""))
        assertTrue(json.contains("2026-12-17"))
        assertFalse(json.contains("2026-12-16"))
    }

    @Test
    fun `restoreDatabase restores work_days when key is present`() = runTest {
        val backupFile = tempFolder.newFile("v18_backup.json")
        backupFile.writeText(
            """
            {
              "jobs": [],
              "work_days": [
                {
                  "dateKey": "2026-12-17",
                  "status": "ON_LEAVE",
                  "note": "Festival",
                  "updatedAt": 12345,
                  "isDeleted": false
                }
              ]
            }
            """.trimIndent()
        )
        every { chipLevelRepo.getAllRecords() } returns emptyList()

        val ok = manager.restoreDatabase(backupFile)
        assertTrue(ok)
        coVerify(exactly = 1) { workDayDao.deleteAllWorkDays() }
        val slot = slot<List<WorkDayEntity>>()
        coVerify(exactly = 1) { workDayDao.upsertWorkDays(capture(slot)) }
        assertEquals(1, slot.captured.size)
        assertEquals("2026-12-17", slot.captured[0].dateKey)
        assertEquals("Festival", slot.captured[0].note)
    }
}
