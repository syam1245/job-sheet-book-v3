package com.example.jobsheetbook.util

import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.entities.JobEntity
import com.example.jobsheetbook.data.repository.ChipLevelInfo
import com.example.jobsheetbook.data.repository.ChipLevelRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyReportGeneratorTest {

    @Test
    fun `generateReport prints placeholder dashes when tmJobId is empty string`() = runTest {
        val jobDao = mockk<JobDao>(relaxed = true)
        val chipLevelRepo = mockk<ChipLevelRepository>(relaxed = true)
        val chipJob = JobEntity(
            jobId = 10L,
            customerPhone = "9876543210",
            customerName = "Ravi",
            itemType = "Laptop",
            make = "Lenovo",
            model = "ThinkPad",
            serialNumber = "",
            devicePassword = "",
            remarks = "No power",
            status = "Chip-Level"
        )
        coEvery { jobDao.getJobsCreatedToday(any(), any()) } returns emptyList()
        coEvery { jobDao.getAllReadyJobs() } returns emptyList()
        coEvery { jobDao.getJobsDeliveredToday(any(), any()) } returns emptyList()
        coEvery { jobDao.getJobsSentToChipLevelToday(any(), any()) } returns listOf(chipJob)
        every { chipLevelRepo.getChipLevelInfo(10L) } returns ChipLevelInfo(
            jobId = 10L,
            tmJobId = "",
            tmCost = 0,
            finalCost = 0,
            workDone = ""
        )

        val report = DailyReportGenerator().generateReport(jobDao, chipLevelRepo)
        assertTrue(report.contains("TM Job#: -- | Cost: ₹0"))
    }
}
