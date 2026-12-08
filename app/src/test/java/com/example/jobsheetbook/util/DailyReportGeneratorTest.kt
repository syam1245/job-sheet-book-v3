package com.example.jobsheetbook.util

import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.JobWithDeliveredAt
import com.example.jobsheetbook.data.local.entities.JobEntity
import com.example.jobsheetbook.data.repository.ChipLevelInfo
import com.example.jobsheetbook.data.repository.ChipLevelRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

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

    @Test
    fun `generateReport orders jobs in ascending order by jobId`() = runTest {
        val jobDao = mockk<JobDao>(relaxed = true)
        val chipLevelRepo = mockk<ChipLevelRepository>(relaxed = true)
        val job12 = JobEntity(
            jobId = 12L,
            customerPhone = "9876543210",
            customerName = "Second",
            itemType = "Laptop",
            make = "Dell",
            model = "XPS",
            serialNumber = "",
            devicePassword = "",
            remarks = "Keyboard",
            status = "Delivered"
        )
        val job3 = job12.copy(jobId = 3L, customerName = "First")

        coEvery { jobDao.getJobsCreatedToday(any(), any()) } returns listOf(job12, job3)
        coEvery { jobDao.getAllReadyJobs() } returns listOf(job12, job3)
        coEvery { jobDao.getJobsDeliveredToday(any(), any()) } returns listOf(job12, job3)
        coEvery { jobDao.getJobsSentToChipLevelToday(any(), any()) } returns listOf(job12, job3)
        every { chipLevelRepo.getChipLevelInfo(any()) } returns null

        val report = DailyReportGenerator().generateReport(jobDao, chipLevelRepo)
        val receivedSection = report.substringAfter("JOBS RECEIVED TODAY").substringBefore("READY FOR PICKUP")
        val readySection = report.substringAfter("READY FOR PICKUP").substringBefore("COMPLETED & DELIVERED TODAY")
        val deliveredSection = report.substringAfter("COMPLETED & DELIVERED TODAY").substringBefore("CHIP-LEVEL SERVICES")
        val chipSection = report.substringAfter("CHIP-LEVEL SERVICES")

        listOf(receivedSection, readySection, deliveredSection, chipSection).forEach { section ->
            val firstIdx = section.indexOf("#D-00003")
            val secondIdx = section.indexOf("#D-00012")
            assertTrue(firstIdx in 0 until secondIdx)
        }
    }

    @Test
    fun `generateRangeReport excludes out-of-range dates and orders ascending by jobId`() = runTest {
        val jobDao = mockk<JobDao>(relaxed = true)
        val chipLevelRepo = mockk<ChipLevelRepository>(relaxed = true)

        val utc = TimeZone.getTimeZone("UTC")
        val startPickerUtc = Calendar.getInstance(utc).apply {
            clear()
            set(2026, Calendar.DECEMBER, 1, 0, 0, 0)
        }.timeInMillis
        val endPickerUtc = Calendar.getInstance(utc).apply {
            clear()
            set(2026, Calendar.DECEMBER, 8, 0, 0, 0)
        }.timeInMillis

        val nov30Local = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.NOVEMBER, 30, 18, 0, 0)
        }.timeInMillis
        val dec2Local = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.DECEMBER, 2, 10, 0, 0)
        }.timeInMillis
        val dec5Local = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.DECEMBER, 5, 15, 0, 0)
        }.timeInMillis

        val baseJob = JobEntity(
            jobId = 1L,
            customerPhone = "9876543210",
            customerName = "Customer",
            itemType = "Laptop",
            make = "HP",
            model = "Pavilion",
            serialNumber = "",
            devicePassword = "",
            remarks = "Screen",
            status = "Delivered",
            finalCost = 1000
        )

        val outOfRangeNovJob = JobWithDeliveredAt(baseJob.copy(jobId = 5L, finalCost = 500), nov30Local)
        val dec5JobHigherId = JobWithDeliveredAt(baseJob.copy(jobId = 20L, finalCost = 1500), dec5Local)
        val dec2JobLowerId = JobWithDeliveredAt(baseJob.copy(jobId = 10L, finalCost = 1000), dec2Local)

        coEvery { jobDao.getDeliveredJobsInRange(any(), any()) } returns listOf(
            outOfRangeNovJob,
            dec5JobHigherId,
            dec2JobLowerId
        )
        every { chipLevelRepo.getChipLevelInfo(any()) } returns null

        val report = DailyReportGenerator().generateRangeReport(
            jobDao,
            chipLevelRepo,
            startPickerUtc,
            endPickerUtc
        )

        assertFalse(report.contains("Job #D-00005"))
        assertTrue(report.contains("Total Jobs Delivered: 2"))
        assertTrue(report.contains("Total Revenue: ₹2500"))

        val idx10 = report.indexOf("Job #D-00010")
        val idx20 = report.indexOf("Job #D-00020")
        assertTrue(idx10 in 0 until idx20)
        assertEquals(2, Regex("Job #D-").findAll(report).count())
    }

    @Test
    fun `generateRangeReport groups jobs by delivery date once and includes brand and customer name`() = runTest {
        val jobDao = mockk<JobDao>(relaxed = true)
        val chipLevelRepo = mockk<ChipLevelRepository>(relaxed = true)

        val utc = TimeZone.getTimeZone("UTC")
        val startPickerUtc = Calendar.getInstance(utc).apply {
            clear()
            set(2026, Calendar.DECEMBER, 1, 0, 0, 0)
        }.timeInMillis
        val endPickerUtc = Calendar.getInstance(utc).apply {
            clear()
            set(2026, Calendar.DECEMBER, 8, 0, 0, 0)
        }.timeInMillis

        val dec3Morning = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.DECEMBER, 3, 9, 30, 0)
        }.timeInMillis
        val dec3Evening = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.DECEMBER, 3, 18, 15, 0)
        }.timeInMillis
        val dec7Afternoon = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.DECEMBER, 7, 14, 0, 0)
        }.timeInMillis

        val baseJob = JobEntity(
            jobId = 1L,
            customerPhone = "9876543210",
            customerName = "John Doe",
            itemType = "Laptop",
            make = "HP",
            model = "Pavilion",
            serialNumber = "",
            devicePassword = "",
            remarks = "Display lines",
            status = "Delivered",
            finalCost = 7900
        )

        val dec3JobHigherId = JobWithDeliveredAt(
            baseJob.copy(jobId = 13723L, make = "Dell", customerName = "Alice", remarks = "Hinges", finalCost = 800),
            dec3Evening
        )
        val dec3JobLowerId = JobWithDeliveredAt(
            baseJob.copy(jobId = 13649L, make = "HP", customerName = "John Doe", remarks = "Display lines", finalCost = 7900),
            dec3Morning
        )
        val dec7JobMiddleId = JobWithDeliveredAt(
            baseJob.copy(jobId = 13701L, make = "Lenovo", customerName = "Bob", remarks = "OS install", finalCost = 600),
            dec7Afternoon
        )

        coEvery { jobDao.getDeliveredJobsInRange(any(), any()) } returns listOf(
            dec3JobHigherId,
            dec7JobMiddleId,
            dec3JobLowerId
        )
        every { chipLevelRepo.getChipLevelInfo(any()) } returns null

        val report = DailyReportGenerator().generateRangeReport(
            jobDao,
            chipLevelRepo,
            startPickerUtc,
            endPickerUtc
        )

        val body = report
            .replace("\r\n", "\n")
            .substringAfter("────────────────────────")
            .substringBefore("────────────────────────")
        assertEquals(1, Regex("03 Dec 2026").findAll(body).count())
        assertEquals(1, Regex("07 Dec 2026").findAll(body).count())

        val idxDec3 = body.indexOf("03 Dec 2026")
        val idx13649 = body.indexOf("Job #D-13649")
        val idx13723 = body.indexOf("Job #D-13723")
        val idxDec7 = body.indexOf("07 Dec 2026")
        val idx13701 = body.indexOf("Job #D-13701")

        assertTrue(idxDec3 in 0 until idx13649)
        assertTrue(idx13649 < idx13723)
        assertTrue(idx13723 < idxDec7)
        assertTrue(idxDec7 < idx13701)

        assertTrue(
            body.contains(
                """
                03 Dec 2026
                Job #D-13649
                HP
                John Doe
                Work Done: Display lines
                Final Cost: ₹7900
                """.trimIndent()
            )
        )
        assertTrue(
            body.contains(
                """
                Job #D-13723
                Dell
                Alice
                Work Done: Hinges
                Final Cost: ₹800
                """.trimIndent()
            )
        )
        assertTrue(
            body.contains(
                """
                07 Dec 2026
                Job #D-13701
                Lenovo
                Bob
                Work Done: OS install
                Final Cost: ₹600
                """.trimIndent()
            )
        )
    }
}
