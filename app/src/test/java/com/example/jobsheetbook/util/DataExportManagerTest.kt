package com.example.jobsheetbook.util

import android.content.Context
import com.example.jobsheetbook.data.local.AppDatabase
import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.JobEventDao
import com.example.jobsheetbook.data.local.entities.JobEntity
import com.example.jobsheetbook.data.repository.ChipLevelRepository
import com.example.jobsheetbook.data.repository.PartsOrderRepository
import com.example.jobsheetbook.data.sync.SyncPreferences
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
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
    private val jobDao = mockk<JobDao>(relaxed = true)
    private val jobEventDao = mockk<JobEventDao>(relaxed = true)
    private val chipLevelRepo = mockk<ChipLevelRepository>(relaxed = true)
    private val partsOrderRepo = mockk<PartsOrderRepository>(relaxed = true)
    private val syncPreferences = mockk<SyncPreferences>(relaxed = true)
    private val context = mockk<Context>(relaxed = true)

    private lateinit var manager: DataExportManager

    @Before
    fun setup() {
        every { context.getExternalFilesDir(any()) } returns null
        every { context.filesDir } returns tempFolder.root
        every { chipLevelRepo.chipLevelData } returns MutableStateFlow(emptyMap())
        every { partsOrderRepo.partsData } returns MutableStateFlow(emptyMap())
        manager = DataExportManager(appDatabase, jobDao, jobEventDao, chipLevelRepo, partsOrderRepo, syncPreferences, context)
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
        backupFile.writeText("""{"jobs": []}""")
        coEvery { chipLevelRepo.getAllRecords() } throws CancellationException("Cancelled by caller")

        manager.restoreDatabase(backupFile)
    }
}
