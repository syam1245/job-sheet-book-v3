package com.example.jobsheetbook.domain.usecase

import com.example.jobsheetbook.data.repository.ChipLevelInfo
import com.example.jobsheetbook.data.repository.ChipLevelRepository
import com.example.jobsheetbook.data.repository.JobRepository
import com.example.jobsheetbook.data.repository.PartsOrderRepository
import com.example.jobsheetbook.data.repository.PartsOrderState
import com.example.jobsheetbook.data.sync.FirestoreSyncManager
import com.example.jobsheetbook.domain.models.Job
import com.example.jobsheetbook.domain.models.JobStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class ManageJobUseCaseTest {

    private val jobRepository = mockk<JobRepository>(relaxed = true)
    private val partsOrderRepo = mockk<PartsOrderRepository>(relaxed = true)
    private val chipLevelRepo = mockk<ChipLevelRepository>(relaxed = true)
    private val syncManager = mockk<FirestoreSyncManager>(relaxed = true)

    private lateinit var useCase: ManageJobUseCase

    @Before
    fun setup() {
        coEvery { jobRepository.updateJob(any()) } returns true
        useCase = ManageJobUseCase(jobRepository, partsOrderRepo, chipLevelRepo, syncManager)
    }

    @Test
    fun `deleteJob does not touch chipLevelRepo or cloud tracker when job has no chipLevel record`() = runTest {
        every { chipLevelRepo.getChipLevelInfo(10L) } returns null

        useCase.deleteJob(10L)

        coVerify(exactly = 1) { jobRepository.deleteJob(10L) }
        verify(exactly = 0) { chipLevelRepo.deleteChipLevelInfo(any()) }
        coVerify(exactly = 0) { syncManager.deleteChipLevel(any(), any(), any()) }
    }

    @Test
    fun `deleteJob soft-deletes chipLevel record locally and remotely when record exists`() = runTest {
        val info = ChipLevelInfo(jobId = 20L, tmJobId = "TM-20", workDone = "IC repair")
        every { chipLevelRepo.getChipLevelInfo(20L) } returns info

        useCase.deleteJob(20L)

        coVerify(exactly = 1) { jobRepository.deleteJob(20L) }
        verify(exactly = 1) { chipLevelRepo.deleteChipLevelInfo(20L) }
        coVerify(exactly = 1) { jobRepository.enqueueChipDelete(20L) }
        coVerify(exactly = 1) { syncManager.deleteChipLevel(20L, enqueueOutbox = false, deletedAt = any()) }
    }

    private fun sampleJob(jobId: Long, remarks: String, status: JobStatus = JobStatus.RECEIVED) = Job(
        jobId = jobId,
        customerPhone = "9876543210",
        customerName = "Test",
        createdAt = 1000L,
        itemType = "Laptop",
        make = "Dell",
        model = "XPS",
        serialNumber = "",
        devicePassword = "",
        remarks = remarks,
        status = status,
        rawStatus = status.value,
        imagePaths = emptyList(),
        accessories = emptyMap(),
        jobTypes = emptyList(),
        dueDate = null,
        pendingReason = "",
        finalCost = 0,
        lastModified = 1000L,
        isDeleted = false,
        displayJobId = null,
        isArchived = false
    )

    @Test
    fun `updateJob updates detectedParts when remarks change and clears pending state when keywords removed`() = runTest {
        val existing = PartsOrderState(jobId = 30L, detectedParts = listOf("Battery"), orderStatus = "Pending")
        every { partsOrderRepo.getState(30L) } returns existing

        useCase.updateJob(sampleJob(30L, "Needs new keyboard and battery"))
        verify(exactly = 1) {
            partsOrderRepo.saveState(match { it.jobId == 30L && it.detectedParts.containsAll(listOf("Keyboard", "Battery")) })
        }

        useCase.updateJob(sampleJob(30L, "General cleaning only"))
        verify(exactly = 1) { partsOrderRepo.clearState(30L) }
    }

    @Test
    fun `saveJob does not create parts order for legacy Sent Out status`() = runTest {
        coEvery { jobRepository.saveJob(any()) } returns 31L
        useCase.saveJob(sampleJob(31L, "Needs new display", JobStatus.SENT_OUT))
        verify(exactly = 0) { partsOrderRepo.saveState(any()) }
    }
}
