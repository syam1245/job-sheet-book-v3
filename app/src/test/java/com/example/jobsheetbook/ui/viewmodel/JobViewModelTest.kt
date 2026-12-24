package com.example.jobsheetbook.ui.viewmodel

import com.example.jobsheetbook.data.local.AppPreferences
import com.example.jobsheetbook.data.local.entities.CustomerEntity
import com.example.jobsheetbook.data.local.entities.JobEventEntity
import com.example.jobsheetbook.data.repository.*
import com.example.jobsheetbook.domain.models.Job
import com.example.jobsheetbook.domain.models.JobStatus
import com.example.jobsheetbook.domain.policy.StatusTransitionPolicy
import com.example.jobsheetbook.domain.policy.TransitionResult
import com.example.jobsheetbook.domain.usecase.GenerateReportUseCase
import com.example.jobsheetbook.domain.usecase.ManageJobUseCase
import com.example.jobsheetbook.util.DataExportManager
import com.example.jobsheetbook.util.TechMechEnquiryMessage
import app.cash.turbine.test
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class JobViewModelTest {

    private lateinit var viewModel: JobViewModel
    private val repository = mockk<JobRepository>(relaxed = true)
    private val chipLevelRepo = mockk<ChipLevelRepository>(relaxed = true)
    private val appPreferences = mockk<AppPreferences>(relaxed = true)
    private val notificationStateRepo = mockk<NotificationStateRepository>(relaxed = true)
    private val partsOrderRepo = mockk<PartsOrderRepository>(relaxed = true)
    private val dataExportManager = mockk<DataExportManager>(relaxed = true)
    private val manageJobUseCase = mockk<ManageJobUseCase>(relaxed = true)
    private val generateReportUseCase = mockk<GenerateReportUseCase>(relaxed = true)
    private val transitionPolicy = mockk<StatusTransitionPolicy>(relaxed = true)
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        mockkStatic(android.util.Log::class)
        every { android.util.Log.d(any(), any()) } returns 0
        every { android.util.Log.w(any(), any<String>()) } returns 0
        every { android.util.Log.w(any(), any<Throwable>()) } returns 0
        every { android.util.Log.w(any(), any(), any()) } returns 0
        every { android.util.Log.e(any(), any()) } returns 0
        every { android.util.Log.e(any(), any(), any()) } returns 0
        every { appPreferences.themeMode } returns MutableStateFlow(com.example.jobsheetbook.data.local.ThemeMode.SYSTEM)
        coEvery { manageJobUseCase.updateJob(any()) } returns true
        coEvery { manageJobUseCase.updateJobWithEvent(any(), any()) } returns true
        viewModel = JobViewModel(
            repository, chipLevelRepo, appPreferences, notificationStateRepo,
            partsOrderRepo, dataExportManager, manageJobUseCase, generateReportUseCase,
            transitionPolicy, testDispatcher
        )
    }

    @After
    fun tearDown() {
        unmockkStatic(android.util.Log::class)
        Dispatchers.resetMain()
    }

    private fun mockJob(status: JobStatus, isArchived: Boolean = false): Job {
        return Job(
            jobId = 1L, customerPhone = "", customerName = "", createdAt = 0L, itemType = "",
            make = "", model = "", serialNumber = "", devicePassword = "", remarks = "",
            status = status, rawStatus = status.value, imagePaths = emptyList(),
            accessories = emptyMap(), jobTypes = emptyList(), dueDate = null,
            pendingReason = "", finalCost = 0, lastModified = 0L,
            isDeleted = false, displayJobId = null, isArchived = isArchived
        )
    }

    @Test
    fun `Allowed path calls use case once and emits no pending state`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.RECEIVED)
        coEvery { chipLevelRepo.getChipLevelInfo(any()) } returns null
        every { transitionPolicy.evaluate(any(), any(), any()) } returns TransitionResult.Allowed

        viewModel.updateJobStatus(job, JobStatus.IN_PROGRESS.value, "Note")
        advanceUntilIdle()

        assertNull(viewModel.pendingStatusTransition.value)
        coVerify(exactly = 1) { manageJobUseCase.updateJobWithEvent(any(), any()) }
    }

    @Test
    fun `Warn path emits pending and makes zero use case calls`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.DELIVERED)
        coEvery { chipLevelRepo.getChipLevelInfo(any()) } returns null
        val reasons = listOf(com.example.jobsheetbook.domain.policy.WarningReason.LeavingTerminal)
        every { transitionPolicy.evaluate(any(), any(), any()) } returns TransitionResult.Warn(com.example.jobsheetbook.domain.policy.WarningLevel.STRONG, reasons)

        viewModel.updateJobStatus(job, JobStatus.READY.value, "Reopen note")
        advanceUntilIdle()

        val pending = viewModel.pendingStatusTransition.value
        assertNotNull(pending)
        assertEquals(JobStatus.READY, pending?.to)
        assertEquals(JobStatus.DELIVERED, pending?.from)
        coVerify(exactly = 0) { manageJobUseCase.updateJobWithEvent(any(), any()) }
    }

    @Test
    fun `confirm applies once and clears`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.DELIVERED)
        coEvery { repository.getJobById(1L) } returns job
        coEvery { chipLevelRepo.getChipLevelInfo(any()) } returns null
        val reasons = listOf(com.example.jobsheetbook.domain.policy.WarningReason.LeavingTerminal)
        every { transitionPolicy.evaluate(any(), any(), any()) } returns TransitionResult.Warn(com.example.jobsheetbook.domain.policy.WarningLevel.STRONG, reasons)

        viewModel.pendingStatusTransition.test {
            assertNull(awaitItem())

            viewModel.updateJobStatus(job, JobStatus.READY.value, "Reopen note")
            val pending = awaitItem()
            assertNotNull(pending)
            assertEquals(JobStatus.DELIVERED, pending?.from)
            assertEquals(JobStatus.READY, pending?.to)

            viewModel.confirmStatusTransition()
            assertNull(awaitItem())

            cancelAndIgnoreRemainingEvents()
        }
        advanceUntilIdle()

        coVerify(exactly = 1) { manageJobUseCase.updateJobWithEvent(any(), any()) }
    }

    @Test
    fun `cancel clears with zero use case calls`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.DELIVERED)
        coEvery { chipLevelRepo.getChipLevelInfo(any()) } returns null
        val reasons = listOf(com.example.jobsheetbook.domain.policy.WarningReason.LeavingTerminal)
        every { transitionPolicy.evaluate(any(), any(), any()) } returns TransitionResult.Warn(com.example.jobsheetbook.domain.policy.WarningLevel.STRONG, reasons)

        viewModel.pendingStatusTransition.test {
            assertNull(awaitItem())

            viewModel.updateJobStatus(job, JobStatus.READY.value, "Note")
            val pending = awaitItem()
            assertNotNull(pending)

            viewModel.cancelStatusTransition()
            assertNull(awaitItem())

            cancelAndIgnoreRemainingEvents()
        }
        advanceUntilIdle()

        coVerify(exactly = 0) { manageJobUseCase.updateJobWithEvent(any(), any()) }
    }

    @Test
    fun `strong override note prefix`() = runTest(testDispatcher) {
        // Assert prefix does not contain restricted words
        val prefix = JobViewModel.POLICY_OVERRIDE_PREFIX
        assertFalse(prefix.contains("delivered", ignoreCase = true))
        assertFalse(prefix.contains("return", ignoreCase = true))
        assertFalse(prefix.contains("chip-level", ignoreCase = true))

        val job = mockJob(JobStatus.DELIVERED)
        coEvery { repository.getJobById(1L) } returns job
        
        coEvery { chipLevelRepo.getChipLevelInfo(any()) } returns null
        val reasons = listOf(com.example.jobsheetbook.domain.policy.WarningReason.LeavingTerminal)
        every { transitionPolicy.evaluate(any(), any(), any()) } returns TransitionResult.Warn(com.example.jobsheetbook.domain.policy.WarningLevel.STRONG, reasons)
        
        viewModel.updateJobStatus(job, JobStatus.READY.value, "Note")
        advanceUntilIdle()
        viewModel.confirmStatusTransition()
        advanceUntilIdle()

        val eventSlot = slot<com.example.jobsheetbook.data.local.entities.JobEventEntity>()
        coVerify { manageJobUseCase.updateJobWithEvent(any(), capture(eventSlot)) }
        assertTrue(eventSlot.captured.description.startsWith(JobViewModel.POLICY_OVERRIDE_PREFIX))
    }

    @Test
    fun `isArchived resets to false on reopen and stays as-is for terminal targets`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.DELIVERED, isArchived = true)
        coEvery { repository.getJobById(1L) } returns job
        coEvery { chipLevelRepo.getChipLevelInfo(any()) } returns null
        
        // Reopen to READY
        every { transitionPolicy.evaluate(any(), JobStatus.READY, any()) } returns TransitionResult.Warn(com.example.jobsheetbook.domain.policy.WarningLevel.STRONG, listOf(com.example.jobsheetbook.domain.policy.WarningReason.LeavingTerminal))
        viewModel.updateJobStatus(job, JobStatus.READY.value, "Note")
        advanceUntilIdle()
        viewModel.confirmStatusTransition()
        advanceUntilIdle()
        
        // DELIVERED to RETURN stays archived
        every { transitionPolicy.evaluate(any(), JobStatus.RETURN, any()) } returns TransitionResult.Warn(com.example.jobsheetbook.domain.policy.WarningLevel.STRONG, listOf(com.example.jobsheetbook.domain.policy.WarningReason.LeavingTerminal))
        viewModel.updateJobStatus(job, JobStatus.RETURN.value, "Note")
        advanceUntilIdle()
        viewModel.confirmStatusTransition()
        advanceUntilIdle()
        
        val jobUpdates = mutableListOf<Job>()
        coVerify(exactly = 2) { manageJobUseCase.updateJobWithEvent(capture(jobUpdates), any()) }
        assertFalse(jobUpdates[0].isArchived)
        assertTrue(jobUpdates[1].isArchived)
    }
    @Test
    fun `stale from re-evaluates`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.DELIVERED)
        coEvery { chipLevelRepo.getChipLevelInfo(any()) } returns null
        every { transitionPolicy.evaluate(any(), any(), any()) } returns TransitionResult.Warn(com.example.jobsheetbook.domain.policy.WarningLevel.STRONG, listOf(com.example.jobsheetbook.domain.policy.WarningReason.LeavingTerminal))
        viewModel.updateJobStatus(job, JobStatus.READY.value, "Note")
        advanceUntilIdle()

        // Sync changed status to RETURN in the background
        val staleJob = mockJob(JobStatus.RETURN)
        coEvery { repository.getJobById(1L) } returns staleJob
        
        viewModel.confirmStatusTransition()
        advanceUntilIdle()

        // It should clear pending and re-evaluate updateJobStatus, which calls policy again with RETURN
        assertNotNull(viewModel.pendingStatusTransition.value)
        assertEquals(JobStatus.RETURN, viewModel.pendingStatusTransition.value?.from)
        coVerify(exactly = 0) { manageJobUseCase.updateJobWithEvent(any(), any()) }
    }

    @Test
    fun `ZeroCost reads the tracker cost and null tracker`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.READY)
        
        // Case 1: tracker exists
        val trackerInfo = ChipLevelInfo(jobId = 1L, tmJobId = "1", tmCost = 100, finalCost = 1500, workDone = "Done", tmStatus = "Delivered", pickedUp = false, pickedUpAt = null)
        coEvery { chipLevelRepo.getChipLevelInfo(any()) } returns trackerInfo
        every { transitionPolicy.evaluate(any(), any(), any()) } returns TransitionResult.Allowed
        
        viewModel.updateJobStatus(job, JobStatus.DELIVERED.value, "Note")
        advanceUntilIdle()
        
        verify { transitionPolicy.evaluate(any(), JobStatus.DELIVERED, 1500) }
        
        // Case 2: tracker null
        coEvery { chipLevelRepo.getChipLevelInfo(any()) } returns null
        viewModel.updateJobStatus(job, JobStatus.DELIVERED.value, "Note")
        advanceUntilIdle()
        
        verify { transitionPolicy.evaluate(any(), JobStatus.DELIVERED, null) }
    }

    @Test
    fun `confirm double tap updates once`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.DELIVERED)
        coEvery { repository.getJobById(1L) } returns job
        
        coEvery { chipLevelRepo.getChipLevelInfo(any()) } returns null
        val reasons = listOf(com.example.jobsheetbook.domain.policy.WarningReason.LeavingTerminal)
        every { transitionPolicy.evaluate(any(), any(), any()) } returns TransitionResult.Warn(com.example.jobsheetbook.domain.policy.WarningLevel.STRONG, reasons)
        
        viewModel.updateJobStatus(job, JobStatus.READY.value, "Note")
        advanceUntilIdle()
        assertNotNull(viewModel.pendingStatusTransition.value)
        
        // Double tap
        viewModel.confirmStatusTransition()
        viewModel.confirmStatusTransition()
        advanceUntilIdle()

        coVerify(exactly = 1) { manageJobUseCase.updateJobWithEvent(any(), any()) }
    }

    @Test
    fun `same status selection does nothing`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.RECEIVED)
        viewModel.updateJobStatus(job, JobStatus.RECEIVED.value, "Note")
        advanceUntilIdle()

        verify(exactly = 0) { transitionPolicy.evaluate(any(), any(), any()) }
        coVerify(exactly = 0) { manageJobUseCase.updateJobWithEvent(any(), any()) }
        coVerify(exactly = 0) { repository.insertEvent(any()) }
        assertNull(viewModel.pendingStatusTransition.value)
    }

    @Test
    fun `event description formatting Allowed Ready change with note`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.RECEIVED)
        every { transitionPolicy.evaluate(any(), JobStatus.READY, any()) } returns TransitionResult.Allowed
        viewModel.updateJobStatus(job, JobStatus.READY.value, "abc")
        advanceUntilIdle()

        val eventSlot = slot<com.example.jobsheetbook.data.local.entities.JobEventEntity>()
        coVerify(exactly = 1) { manageJobUseCase.updateJobWithEvent(any(), capture(eventSlot)) }
        assertEquals("Ready. Note: abc", eventSlot.captured.description)
        assertFalse(eventSlot.captured.description.contains("$"))
    }

    @Test
    fun `event description formatting Strong override to Delivered with note`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.RETURN)
        coEvery { repository.getJobById(1L) } returns job
        every { transitionPolicy.evaluate(any(), JobStatus.DELIVERED, any()) } returns TransitionResult.Warn(com.example.jobsheetbook.domain.policy.WarningLevel.STRONG, listOf(com.example.jobsheetbook.domain.policy.WarningReason.LeavingTerminal))
        
        viewModel.updateJobStatus(job, JobStatus.DELIVERED.value, "abc")
        advanceUntilIdle()
        viewModel.confirmStatusTransition()
        advanceUntilIdle()

        val eventSlot = slot<com.example.jobsheetbook.data.local.entities.JobEventEntity>()
        coVerify(exactly = 1) { manageJobUseCase.updateJobWithEvent(any(), capture(eventSlot)) }
        assertEquals("[Policy Override] Delivered (Final handover date & time). Note: abc", eventSlot.captured.description)
        assertFalse(eventSlot.captured.description.contains("$"))
    }

    @Test
    fun `event description formatting Override to Ready with an empty note`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.DELIVERED)
        coEvery { repository.getJobById(1L) } returns job
        every { transitionPolicy.evaluate(any(), JobStatus.READY, any()) } returns TransitionResult.Warn(com.example.jobsheetbook.domain.policy.WarningLevel.STRONG, listOf(com.example.jobsheetbook.domain.policy.WarningReason.LeavingTerminal))
        
        viewModel.updateJobStatus(job, JobStatus.READY.value, "")
        advanceUntilIdle()
        viewModel.confirmStatusTransition()
        advanceUntilIdle()

        val eventSlot = slot<com.example.jobsheetbook.data.local.entities.JobEventEntity>()
        coVerify(exactly = 1) { manageJobUseCase.updateJobWithEvent(any(), capture(eventSlot)) }
        assertEquals("[Policy Override] Ready", eventSlot.captured.description)
        assertFalse(eventSlot.captured.description.contains("$"))
    }

    @Test
    fun `Allowed move to Chip-Level emits OpenChipLevelDialog event once`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.IN_PROGRESS)
        every { transitionPolicy.evaluate(any(), JobStatus.CHIP_LEVEL, any()) } returns TransitionResult.Allowed

        viewModel.uiEvents.test {
            viewModel.updateJobStatus(job, JobStatus.CHIP_LEVEL.value)
            advanceUntilIdle()

            val event = awaitItem()
            assertTrue(event is JobUiEvent.OpenChipLevelDialog)
            assertEquals(1L, (event as JobUiEvent.OpenChipLevelDialog).jobId)
            expectNoEvents()
        }
    }

    @Test
    fun `warned move to Chip-Level emits none until confirm and cancel emits none`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.DELIVERED)
        coEvery { repository.getJobById(1L) } returns job
        every { transitionPolicy.evaluate(any(), JobStatus.CHIP_LEVEL, any()) } returns TransitionResult.Warn(
            com.example.jobsheetbook.domain.policy.WarningLevel.STRONG,
            listOf(com.example.jobsheetbook.domain.policy.WarningReason.LeavingTerminal)
        )

        // Case 1: Cancel emits none
        viewModel.uiEvents.test {
            viewModel.updateJobStatus(job, JobStatus.CHIP_LEVEL.value)
            advanceUntilIdle()
            expectNoEvents()

            viewModel.cancelStatusTransition()
            advanceUntilIdle()
            expectNoEvents()
        }

        // Case 2: Confirm emits once
        viewModel.uiEvents.test {
            viewModel.updateJobStatus(job, JobStatus.CHIP_LEVEL.value)
            advanceUntilIdle()
            expectNoEvents()

            viewModel.confirmStatusTransition()
            advanceUntilIdle()

            val event = awaitItem()
            assertTrue(event is JobUiEvent.OpenChipLevelDialog)
            assertEquals(1L, (event as JobUiEvent.OpenChipLevelDialog).jobId)
            expectNoEvents()
        }
    }

    @Test
    fun `reselect Chip-Level while already Chip-Level emits OpenChipLevelDialog once`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.CHIP_LEVEL)

        viewModel.uiEvents.test {
            viewModel.updateJobStatus(job, JobStatus.CHIP_LEVEL.value)
            advanceUntilIdle()

            val event = awaitItem()
            assertTrue(event is JobUiEvent.OpenChipLevelDialog)
            assertEquals(1L, (event as JobUiEvent.OpenChipLevelDialog).jobId)
            expectNoEvents()
        }

        verify(exactly = 0) { transitionPolicy.evaluate(any(), any(), any()) }
        coVerify(exactly = 0) { manageJobUseCase.updateJobWithEvent(any(), any()) }
    }

    @Test
    fun `new pending transition set during confirm survives`() = runTest(testDispatcher) {
        val job1 = mockJob(JobStatus.DELIVERED).copy(jobId = 1L)
        val job2 = mockJob(JobStatus.RECEIVED).copy(jobId = 2L)
        
        coEvery { repository.getJobById(1L) } returns job1
        every { transitionPolicy.evaluate(job1, JobStatus.READY, any()) } returns TransitionResult.Warn(
            com.example.jobsheetbook.domain.policy.WarningLevel.STRONG,
            listOf(com.example.jobsheetbook.domain.policy.WarningReason.LeavingTerminal)
        )
        every { transitionPolicy.evaluate(job2, JobStatus.READY, any()) } returns TransitionResult.Warn(
            com.example.jobsheetbook.domain.policy.WarningLevel.SOFT,
            listOf(com.example.jobsheetbook.domain.policy.WarningReason.SkippedStep)
        )

        // 1. Trigger transition for job1
        viewModel.updateJobStatus(job1, JobStatus.READY.value)
        advanceUntilIdle()
        assertEquals(1L, viewModel.pendingStatusTransition.value?.jobId)

        // 2. Start confirm for job1 (which calls getAndUpdate { null } immediately)
        viewModel.confirmStatusTransition()
        assertNull(viewModel.pendingStatusTransition.value)

        // 3. Before confirm finishes, set new pending transition for job2
        viewModel.updateJobStatus(job2, JobStatus.READY.value)
        advanceUntilIdle()

        // 4. Assert job2's pending transition survives and was not cleared by confirm
        assertNotNull(viewModel.pendingStatusTransition.value)
        assertEquals(2L, viewModel.pendingStatusTransition.value?.jobId)
    }

    @Test
    fun `Quick save calls saveJob once with status DELIVERED, inserts exactly two events with the exact descriptions, and creates no customer record on a blank phone`() = runTest(testDispatcher) {
        coEvery { repository.getNextJobId() } returns 100L
        coEvery { repository.getJobByIdIncludingDeleted(100L) } returns null

        viewModel.setQuickMode(true)
        viewModel.onJobIdChange("D-00100")
        viewModel.onCustomerNameChange("")
        viewModel.onCustomerPhoneChange("")
        viewModel.onFinalCostChange("2500")
        viewModel.onRemarksChange("Screen replacement service done")

        assertTrue(viewModel.isFormValid())

        val jobSlot = slot<Job>()
        val events = mutableListOf<JobEventEntity>()
        coEvery { manageJobUseCase.saveJob(capture(jobSlot)) } returns 100L
        coEvery { repository.insertEvent(capture(events)) } just Runs

        var savedJobId: Long? = null
        viewModel.saveJob { savedJobId = it }
        advanceUntilIdle()

        assertEquals(100L, savedJobId)
        coVerify(exactly = 1) { manageJobUseCase.saveJob(any()) }
        assertEquals(JobStatus.DELIVERED, jobSlot.captured.status)
        assertEquals("Delivered", jobSlot.captured.rawStatus)
        assertEquals(2500, jobSlot.captured.finalCost)
        assertEquals("", jobSlot.captured.customerName)
        assertEquals("", jobSlot.captured.customerPhone)

        // Verifies exactly two events inserted: Creation event and Delivered event
        assertEquals(2, events.size)
        assertEquals("STATUS_CHANGE", events[0].eventType)
        assertEquals("Job created (Quick job)", events[0].description)
        assertFalse(events[0].description.contains("Delivered"))
        assertFalse(events[0].description.contains("Return"))
        assertFalse(events[0].description.contains("Chip-Level"))
        assertFalse(events[0].description.contains("Screen replacement"))

        assertEquals("STATUS_CHANGE", events[1].eventType)
        assertEquals("Delivered (Final handover date & time)", events[1].description)
        assertFalse(events[1].description.contains("Screen replacement"))

        // Verifies NO customer record created on blank phone
        coVerify(exactly = 0) { repository.saveCustomer(any()) }
    }

    @Test
    fun `Quick mode - phone 12 invalid, blank phone valid, 10-digit phone valid`() = runTest(testDispatcher) {
        viewModel.setQuickMode(true)
        viewModel.onJobIdChange("D-00100")
        viewModel.onCustomerNameChange("")

        // 1. Blank phone is valid
        viewModel.onCustomerPhoneChange("")
        assertTrue(viewModel.isFormValid())

        // 2. Short phone "12" is invalid
        viewModel.onCustomerPhoneChange("12")
        assertFalse(viewModel.isFormValid())

        // 3. 10-digit phone is valid
        viewModel.onCustomerPhoneChange("9876543210")
        assertTrue(viewModel.isFormValid())
    }

    @Test
    fun `Full mode - blank name or short phone still invalid, valid name and 10-digit phone is valid`() = runTest(testDispatcher) {
        viewModel.setQuickMode(false)
        viewModel.onJobIdChange("D-00100")

        // 1. Blank name with 10-digit phone is invalid
        viewModel.onCustomerNameChange("")
        viewModel.onCustomerPhoneChange("9876543210")
        assertFalse(viewModel.isFormValid())

        // 2. Short phone with valid name is invalid
        viewModel.onCustomerNameChange("Alice")
        viewModel.onCustomerPhoneChange("12")
        assertFalse(viewModel.isFormValid())

        // 3. Blank phone with valid name is invalid
        viewModel.onCustomerPhoneChange("")
        assertFalse(viewModel.isFormValid())

        // 4. Valid name and 10-digit phone is valid
        viewModel.onCustomerPhoneChange("9876543210")
        assertTrue(viewModel.isFormValid())

        // 5. Valid international phone is valid
        viewModel.onCustomerPhoneChange("+971 50 123 4567")
        assertTrue(viewModel.isFormValid())

        // 6. Formatted Indian phone is valid
        viewModel.onCustomerPhoneChange("+91 98765 43210")
        assertTrue(viewModel.isFormValid())

        // 7. Invalid phone with valid name is invalid
        viewModel.onCustomerPhoneChange("12345")
        assertFalse(viewModel.isFormValid())
    }

    @Test
    fun `Editing a Quick job with blank name and phone saves with the name still blank`() = runTest(testDispatcher) {
        val existingQuickJob = mockJob(JobStatus.DELIVERED).copy(
            jobId = 77L,
            customerPhone = "",
            customerName = "Walk-in",
            displayJobId = "D-00077"
        )
        coEvery { repository.getJobById(77L) } returns existingQuickJob
        coEvery { repository.getJobByIdIncludingDeleted(77L) } returns existingQuickJob

        viewModel.loadJobForEditing(77L)
        advanceUntilIdle()

        assertTrue(viewModel.jobFormUiState.value.isEditing)
        assertTrue(viewModel.jobFormUiState.value.originalPhoneWasBlank)
        // Name field should be displayed empty so "Walk-in" is not written back into entity
        assertEquals("", viewModel.jobFormUiState.value.customerName)
        assertEquals("", viewModel.jobFormUiState.value.customerPhone)
        assertTrue(viewModel.isFormValid())

        val updateSlot = slot<Job>()
        coEvery { manageJobUseCase.updateJob(capture(updateSlot)) } returns true

        viewModel.saveJob {}
        advanceUntilIdle()

        coVerify(exactly = 1) { manageJobUseCase.updateJob(any()) }
        assertEquals("", updateSlot.captured.customerName)
        assertEquals("", updateSlot.captured.customerPhone)
        coVerify(exactly = 0) { repository.saveCustomer(any()) }
    }

    @Test
    fun `Editing a Quick job with a newly typed 10-digit phone saves`() = runTest(testDispatcher) {
        val existingQuickJob = mockJob(JobStatus.DELIVERED).copy(
            jobId = 88L,
            customerPhone = "",
            customerName = "Walk-in",
            displayJobId = "D-00088"
        )
        coEvery { repository.getJobById(88L) } returns existingQuickJob
        coEvery { repository.getJobByIdIncludingDeleted(88L) } returns existingQuickJob

        viewModel.loadJobForEditing(88L)
        advanceUntilIdle()

        assertTrue(viewModel.jobFormUiState.value.originalPhoneWasBlank)
        // Type a new 10-digit phone
        viewModel.onCustomerPhoneChange("9123456789")
        assertTrue(viewModel.isFormValid())

        val updateSlot = slot<Job>()
        coEvery { manageJobUseCase.updateJob(capture(updateSlot)) } returns true

        viewModel.saveJob {}
        advanceUntilIdle()

        coVerify(exactly = 1) { manageJobUseCase.updateJob(any()) }
        assertEquals("9123456789", updateSlot.captured.customerPhone)
        coVerify(exactly = 1) { repository.saveCustomer(match { it.phoneNumber == "9123456789" }) }
    }

    @Test
    fun `resetForm resets isQuickMode to false and restores clean state`() = runTest(testDispatcher) {
        viewModel.setQuickMode(true)
        viewModel.onCustomerPhoneChange("12345")
        assertTrue(viewModel.jobFormUiState.value.isQuickMode)

        coEvery { repository.peekNextDisplayJobId(any()) } returns "D-00123"
        viewModel.resetForm()
        advanceUntilIdle()

        assertFalse(viewModel.jobFormUiState.value.isQuickMode)
        assertFalse(viewModel.jobFormUiState.value.originalPhoneWasBlank)
        assertEquals("D-00123", viewModel.jobFormUiState.value.jobIdInput)
        assertEquals("", viewModel.jobFormUiState.value.customerPhone)
        coVerify(exactly = 0) { repository.getNextJobId() }
    }

    @Test
    fun `onJobCardLongClick opens enquiry sheet only for Chip-Level status jobs`() = runTest(testDispatcher) {
        val testLabels = TechMechEnquiryMessage.Labels(
            jobNo = "Job no:",
            customer = "Customer:",
            device = "Device:",
            problem = "Problem:",
            techMechRef = "TechMech ref:",
            closing = "Estimation & Status?",
            notRecorded = "Not recorded",
            walkIn = "Walk-in"
        )

        // Non-chip-level jobs should NOT trigger enquiry state
        val readyJob = mockJob(JobStatus.READY).copy(displayJobId = "D-00001")
        viewModel.onJobCardLongClick(readyJob, testLabels)
        advanceUntilIdle()
        assertNull(viewModel.techMechEnquiryState.value)

        val receivedJob = mockJob(JobStatus.RECEIVED).copy(displayJobId = "D-00002")
        viewModel.onJobCardLongClick(receivedJob, testLabels)
        advanceUntilIdle()
        assertNull(viewModel.techMechEnquiryState.value)

        // Chip-level job status SHOULD trigger enquiry state
        val chipLevelJob = mockJob(JobStatus.CHIP_LEVEL).copy(displayJobId = "D-00003")
        viewModel.onJobCardLongClick(chipLevelJob, testLabels)
        advanceUntilIdle()
        assertNotNull(viewModel.techMechEnquiryState.value)
        assertEquals("D-00003", viewModel.techMechEnquiryState.value?.job?.displayId)
        assertTrue(viewModel.techMechEnquiryState.value?.message?.contains("Job no: D-00003") == true)

        // Dismiss enquiry
        viewModel.dismissTechMechEnquiry()
        assertNull(viewModel.techMechEnquiryState.value)

        // Sent out job SHOULD trigger enquiry state
        val sentOutJob = mockJob(JobStatus.SENT_OUT).copy(displayJobId = "D-00004")
        viewModel.onJobCardLongClick(sentOutJob, testLabels)
        advanceUntilIdle()
        assertNotNull(viewModel.techMechEnquiryState.value)
        assertEquals("D-00004", viewModel.techMechEnquiryState.value?.job?.displayId)

        // Returned awaiting delivery job SHOULD trigger enquiry state
        val returnedJob = mockJob(JobStatus.RETURNED_AWAITING_DELIVERY).copy(displayJobId = "D-00005")
        viewModel.onJobCardLongClick(returnedJob, testLabels)
        advanceUntilIdle()
        assertNotNull(viewModel.techMechEnquiryState.value)
        assertEquals("D-00005", viewModel.techMechEnquiryState.value?.job?.displayId)
    }

    @Test
    fun `loadJobForEditing sets hasTrackerRow true when tracker record exists`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.CHIP_LEVEL).copy(jobId = 42L, finalCost = 2500)
        coEvery { repository.getJobById(42L) } returns job
        val trackerInfo = ChipLevelInfo(jobId = 42L, tmJobId = "TM-42", tmCost = 1000, finalCost = 2500, workDone = "Replaced IC", tmStatus = "Not Marked")
        coEvery { chipLevelRepo.getChipLevelInfo(42L) } returns trackerInfo

        viewModel.loadJobForEditing(42L)
        advanceUntilIdle()

        val state = viewModel.jobFormUiState.value
        assertTrue(state.isEditing)
        assertEquals(42L, state.editingJobId)
        assertTrue(state.hasTrackerRow)
        assertEquals(2500, state.finalCost)
    }

    @Test
    fun `loadJobForEditing sets hasTrackerRow false when no tracker record exists`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.RECEIVED).copy(jobId = 43L, finalCost = 1500)
        coEvery { repository.getJobById(43L) } returns job
        coEvery { chipLevelRepo.getChipLevelInfo(43L) } returns null

        viewModel.loadJobForEditing(43L)
        advanceUntilIdle()

        val state = viewModel.jobFormUiState.value
        assertTrue(state.isEditing)
        assertEquals(43L, state.editingJobId)
        assertFalse(state.hasTrackerRow)
        assertEquals(1500, state.finalCost)
    }

    @Test
    fun `resolveChipLevelPrefill carries existing tracker values when row exists`() {
        val job = mockJob(JobStatus.CHIP_LEVEL).copy(jobId = 100L, finalCost = 2000)
        val info = ChipLevelInfo(
            jobId = 100L,
            tmJobId = "TM-999",
            workDone = "Power IC Replaced",
            tmCost = 800,
            finalCost = 2500
        )
        val prefill = viewModel.resolveChipLevelPrefill(job, info)
        assertEquals(100L, prefill.jobId)
        assertEquals("TM-999", prefill.tmJobId)
        assertEquals("Power IC Replaced", prefill.workDone)
        assertEquals(800, prefill.tmCost)
        assertEquals(2500, prefill.finalCost)
    }

    @Test
    fun `resolveChipLevelPrefill falls back to Job finalCost when tracker finalCost is zero`() {
        val job = mockJob(JobStatus.CHIP_LEVEL).copy(jobId = 101L, finalCost = 1800)
        val info = ChipLevelInfo(
            jobId = 101L,
            tmJobId = "TM-101",
            workDone = "Diagnostic",
            tmCost = 500,
            finalCost = 0
        )
        val prefill = viewModel.resolveChipLevelPrefill(job, info)
        assertEquals("TM-101", prefill.tmJobId)
        assertEquals("Diagnostic", prefill.workDone)
        assertEquals(500, prefill.tmCost)
        assertEquals(1800, prefill.finalCost)
    }

    @Test
    fun `resolveChipLevelPrefill returns blank values when no tracker row exists and Job finalCost is zero`() {
        val job = mockJob(JobStatus.CHIP_LEVEL).copy(jobId = 102L, finalCost = 0)
        val prefill = viewModel.resolveChipLevelPrefill(job, null)
        assertEquals(102L, prefill.jobId)
        assertEquals("", prefill.tmJobId)
        assertEquals("", prefill.workDone)
        assertEquals(0, prefill.tmCost)
        assertEquals(0, prefill.finalCost)
    }

    @Test
    fun `reselecting Chip-Level emits OpenChipLevelDialog with prefilled tracker values`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.CHIP_LEVEL).copy(jobId = 103L, finalCost = 0)
        val info = ChipLevelInfo(
            jobId = 103L,
            tmJobId = "TM-555",
            workDone = "Display Connector",
            tmCost = 400,
            finalCost = 1200
        )
        coEvery { chipLevelRepo.getChipLevelInfo(103L) } returns info

        viewModel.uiEvents.test {
            viewModel.updateJobStatus(job, JobStatus.CHIP_LEVEL.value)
            val event = awaitItem() as JobUiEvent.OpenChipLevelDialog
            assertEquals(103L, event.jobId)
            assertEquals("TM-555", event.tmJobId)
            assertEquals("Display Connector", event.workDone)
            assertEquals(400, event.tmCost)
            assertEquals(1200, event.finalCost)
        }
    }

    @Test
    fun `loadJobForEditing resolves finalCost from tracker when job finalCost is zero`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.CHIP_LEVEL).copy(jobId = 44L, finalCost = 0)
        coEvery { repository.getJobById(44L) } returns job
        val trackerInfo = ChipLevelInfo(jobId = 44L, tmJobId = "TM-44", tmCost = 800, finalCost = 2200, workDone = "Replaced screen", tmStatus = "Not Marked")
        coEvery { chipLevelRepo.getChipLevelInfo(44L) } returns trackerInfo

        viewModel.loadJobForEditing(44L)
        advanceUntilIdle()

        val state = viewModel.jobFormUiState.value
        assertTrue(state.isEditing)
        assertTrue(state.hasTrackerRow)
        assertEquals(2200, state.finalCost)
    }

    @Test
    fun `saveJob edits finalCost independently without overwriting tracker record and sets manual override`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.CHIP_LEVEL).copy(jobId = 45L, finalCost = 1000)
        coEvery { repository.getJobById(45L) } returns job
        coEvery { repository.getJobByIdIncludingDeleted(45L) } returns job
        val trackerInfo = ChipLevelInfo(jobId = 45L, tmJobId = "TM-45", tmCost = 500, finalCost = 1000, workDone = "Done", tmStatus = "Not Marked")
        coEvery { chipLevelRepo.getChipLevelInfo(45L) } returns trackerInfo
        val updatedJobSlot = slot<Job>()
        coEvery { manageJobUseCase.updateJob(capture(updatedJobSlot)) } returns true
        coEvery { repository.insertEvent(any()) } just Runs
        coEvery { repository.saveCustomer(any()) } just Runs
        coEvery { repository.getNextJobId() } returns 46L

        viewModel.loadJobForEditing(45L)
        advanceUntilIdle()

        viewModel.onFinalCostChange("2500")
        assertTrue(viewModel.jobFormUiState.value.finalCostManualOverride)
        viewModel.saveJob {}
        advanceUntilIdle()

        assertEquals(2500, updatedJobSlot.captured.finalCost)
        assertTrue(updatedJobSlot.captured.finalCostManualOverride)
        verify(exactly = 0) { chipLevelRepo.saveChipLevelInfo(any()) }
        coVerify(exactly = 0) { repository.uploadChipLevelInfo(any()) }
    }

    @Test
    fun `adding an item updates finalCost when it follows line items`() = runTest(testDispatcher) {
        viewModel.resetForm()
        advanceUntilIdle()

        assertFalse(viewModel.jobFormUiState.value.finalCostEdited)

        val spare = com.example.jobsheetbook.domain.models.LineItem(
            catalogId = "display_change",
            name = "Display change",
            kind = com.example.jobsheetbook.domain.models.LineItemKind.SPARE,
            quantity = 1,
            unitPrice = 5000
        )
        viewModel.addLineItem(spare)

        val state = viewModel.jobFormUiState.value
        assertEquals(500, state.serviceCharge)
        assertEquals(5500, state.itemTotal)
        assertEquals(5500, state.finalCost)
    }

    @Test
    fun `editing finalCost stops following, reset restores following, and tracker row allows manual override`() = runTest(testDispatcher) {
        viewModel.resetForm()
        advanceUntilIdle()

        val spare = com.example.jobsheetbook.domain.models.LineItem(
            catalogId = "display_change",
            name = "Display change",
            kind = com.example.jobsheetbook.domain.models.LineItemKind.SPARE,
            quantity = 1,
            unitPrice = 5000
        )
        viewModel.addLineItem(spare)
        assertEquals(5500, viewModel.jobFormUiState.value.finalCost)

        viewModel.onFinalCostChange("7000")
        assertTrue(viewModel.jobFormUiState.value.finalCostEdited)
        assertEquals(7000, viewModel.jobFormUiState.value.finalCost)

        val service = com.example.jobsheetbook.domain.models.LineItem(
            catalogId = "os_install",
            name = "OS install",
            kind = com.example.jobsheetbook.domain.models.LineItemKind.SERVICE,
            quantity = 1,
            unitPrice = 600
        )
        viewModel.addLineItem(service)

        val state = viewModel.jobFormUiState.value
        assertEquals(6100, state.itemTotal)
        assertEquals(7000, state.finalCost) // Did not change

        viewModel.resetFinalCostToTotal()
        assertFalse(viewModel.jobFormUiState.value.finalCostEdited)
        assertEquals(6100, viewModel.jobFormUiState.value.finalCost)

        // Now test tracker row allows manual override and does not lock Final Cost
        val trackerJob = mockJob(JobStatus.CHIP_LEVEL).copy(jobId = 99L, finalCost = 3000)
        coEvery { repository.getJobById(99L) } returns trackerJob
        val trackerInfo = ChipLevelInfo(jobId = 99L, tmJobId = "TM-99", tmCost = 1000, finalCost = 3000, workDone = "Replaced chip", tmStatus = "In Hand")
        coEvery { chipLevelRepo.getChipLevelInfo(99L) } returns trackerInfo

        viewModel.loadJobForEditing(99L)
        advanceUntilIdle()

        val loadedState = viewModel.jobFormUiState.value
        assertTrue(loadedState.hasTrackerRow)
        assertFalse(loadedState.isFinalCostReadOnly)
        assertEquals(3000, loadedState.finalCost)

        // Adding an item should NOT overwrite tracker finalCost while linked to tracker
        viewModel.addLineItem(spare)
        assertEquals(3000, viewModel.jobFormUiState.value.finalCost)

        // Editing finalCost on a tracker job enables manual override and accepts any value (even 0)
        viewModel.onFinalCostChange("4200")
        assertTrue(viewModel.jobFormUiState.value.finalCostManualOverride)
        assertEquals(4200, viewModel.jobFormUiState.value.finalCost)

        // Disabling manual override restores linked tracker finalCost
        viewModel.setFinalCostManualOverride(false)
        assertFalse(viewModel.jobFormUiState.value.finalCostManualOverride)
        assertEquals(3000, viewModel.jobFormUiState.value.finalCost)
    }

    @Test
    fun `delivered and return jobs keep finalCost editable`() = runTest(testDispatcher) {
        val deliveredJob = mockJob(JobStatus.DELIVERED).copy(jobId = 105L, finalCost = 1800)
        coEvery { repository.getJobById(105L) } returns deliveredJob
        coEvery { chipLevelRepo.getChipLevelInfo(105L) } returns null

        viewModel.loadJobForEditing(105L)
        advanceUntilIdle()

        assertTrue(viewModel.jobFormUiState.value.isTerminalStatus)
        assertFalse(viewModel.jobFormUiState.value.isFinalCostReadOnly)
        viewModel.onFinalCostChange("2100")
        assertEquals(2100, viewModel.jobFormUiState.value.finalCost)
    }

    @Test
    fun `edit-load sets flags correctly for jobs with and without line items`() = runTest(testDispatcher) {
        // Job with line items
        val item = com.example.jobsheetbook.domain.models.LineItem(
            catalogId = "display_change",
            name = "Display change",
            kind = com.example.jobsheetbook.domain.models.LineItemKind.SPARE,
            quantity = 1,
            unitPrice = 5000
        )
        val sc = com.example.jobsheetbook.domain.models.LineItem(
            catalogId = null,
            name = "Service charge",
            kind = com.example.jobsheetbook.domain.models.LineItemKind.SERVICE_CHARGE,
            quantity = 1,
            unitPrice = 500
        )
        val jobWithItems = mockJob(JobStatus.RECEIVED).copy(
            jobId = 50L,
            finalCost = 6000, // differs from total (5500)
            remarks = "Display change | Customer needs it today",
            lineItems = listOf(item, sc)
        )
        coEvery { repository.getJobById(50L) } returns jobWithItems
        coEvery { chipLevelRepo.getChipLevelInfo(50L) } returns null

        viewModel.loadJobForEditing(50L)
        advanceUntilIdle()

        val stateWithItems = viewModel.jobFormUiState.value
        assertEquals(1, stateWithItems.lineItems.size)
        assertEquals(500, stateWithItems.serviceCharge)
        assertTrue(stateWithItems.finalCostEdited) // 6000 != 5500
        assertTrue(stateWithItems.serviceChargeEdited)
        assertEquals("Customer needs it today", stateWithItems.remarks)

        // Job without line items (old job)
        val oldJob = mockJob(JobStatus.RECEIVED).copy(
            jobId = 51L,
            finalCost = 4000,
            remarks = "Old style remarks with pipe | intact",
            lineItems = emptyList()
        )
        coEvery { repository.getJobById(51L) } returns oldJob
        coEvery { chipLevelRepo.getChipLevelInfo(51L) } returns null

        viewModel.loadJobForEditing(51L)
        advanceUntilIdle()

        val stateOldJob = viewModel.jobFormUiState.value
        assertTrue(stateOldJob.lineItems.isEmpty())
        assertEquals(0, stateOldJob.serviceCharge)
        assertTrue(stateOldJob.finalCostEdited)
        assertFalse(stateOldJob.serviceChargeEdited)
        assertEquals("Old style remarks with pipe | intact", stateOldJob.remarks)
    }

    @Test
    fun `old remarks are preserved verbatim when lineItems is empty on save`() = runTest(testDispatcher) {
        val oldJob = mockJob(JobStatus.RECEIVED).copy(
            jobId = 52L,
            customerPhone = "9876543210",
            customerName = "Old Customer",
            remarks = "Exact unformatted free text from old version",
            lineItems = emptyList()
        )
        coEvery { repository.getJobById(52L) } returns oldJob
        coEvery { repository.getJobByIdIncludingDeleted(52L) } returns oldJob
        coEvery { repository.getCustomerByPhone(any()) } returns null
        coEvery { chipLevelRepo.getChipLevelInfo(52L) } returns null
        coEvery { repository.saveCustomer(any()) } just Runs
        val updatedSlot = slot<Job>()
        coEvery { manageJobUseCase.updateJob(capture(updatedSlot)) } returns true
        coEvery { repository.insertEvent(any()) } just Runs
        coEvery { repository.getNextJobId() } returns 53L

        viewModel.loadJobForEditing(52L)
        advanceUntilIdle()

        viewModel.saveJob {}
        advanceUntilIdle()

        assertEquals("Exact unformatted free text from old version", updatedSlot.captured.remarks)
        assertTrue(updatedSlot.captured.lineItems.isEmpty())
    }

    @Test
    fun `service charge row auto-updates when a spare is added, stops auto-updating once edited`() = runTest(testDispatcher) {
        viewModel.resetForm()
        advanceUntilIdle()

        val service = com.example.jobsheetbook.domain.models.LineItem(
            catalogId = "os_install",
            name = "OS install",
            kind = com.example.jobsheetbook.domain.models.LineItemKind.SERVICE,
            quantity = 1,
            unitPrice = 600
        )
        viewModel.addLineItem(service)
        assertEquals(0, viewModel.jobFormUiState.value.serviceCharge)
        assertFalse(viewModel.jobFormUiState.value.serviceChargeEdited)

        val spare = com.example.jobsheetbook.domain.models.LineItem(
            catalogId = "battery_change",
            name = "Battery change",
            kind = com.example.jobsheetbook.domain.models.LineItemKind.SPARE,
            quantity = 1,
            unitPrice = 3500
        )
        viewModel.addLineItem(spare)
        assertEquals(500, viewModel.jobFormUiState.value.serviceCharge)
        assertFalse(viewModel.jobFormUiState.value.serviceChargeEdited)

        viewModel.onServiceChargeChange(750)
        assertEquals(750, viewModel.jobFormUiState.value.serviceCharge)
        assertTrue(viewModel.jobFormUiState.value.serviceChargeEdited)

        // Removing the spare item should not reset edited service charge to 0
        viewModel.removeLineItem(1) // remove spare
        assertEquals(750, viewModel.jobFormUiState.value.serviceCharge)
    }

    @Test
    fun `quick job flow saves line items correctly when present`() = runTest(testDispatcher) {
        coEvery { repository.getNextJobId() } returns 60L
        coEvery { repository.getJobById(any()) } returns null
        coEvery { repository.getJobByIdIncludingDeleted(any()) } returns null
        coEvery { repository.saveCustomer(any()) } just Runs
        val savedSlot = slot<Job>()
        coEvery { manageJobUseCase.saveJob(capture(savedSlot)) } returns 60L
        coEvery { repository.insertEvent(any()) } just Runs

        viewModel.resetForm()
        viewModel.setQuickMode(true)
        viewModel.onCustomerPhoneChange("9876543210")
        viewModel.onCustomerNameChange("Quick Customer")
        viewModel.onJobIdChange("D-00060")

        val item = com.example.jobsheetbook.domain.models.LineItem(
            catalogId = "keyboard_change",
            name = "Keyboard change",
            kind = com.example.jobsheetbook.domain.models.LineItemKind.SPARE,
            quantity = 1,
            unitPrice = 2000
        )
        viewModel.addLineItem(item)

        viewModel.saveJob {}
        advanceUntilIdle()

        val saved = savedSlot.captured
        assertEquals(JobStatus.DELIVERED, saved.status)
        assertEquals("Delivered", saved.rawStatus)
        assertEquals(2, saved.lineItems.size) // Keyboard change + Service charge
        assertEquals(2500, saved.finalCost)
        assertTrue(saved.remarks.contains("Keyboard change"))
    }

    @Test
    fun `permanentlyDeleteJob cleans up repository, chip level, and parts order`() = runTest(testDispatcher) {
        coEvery { repository.permanentlyDeleteJob(123L) } returns true

        var callbackResult: Boolean? = null
        viewModel.permanentlyDeleteJob(123L) { result ->
            callbackResult = result
        }
        advanceUntilIdle()

        assertTrue(callbackResult == true)
        coVerify(exactly = 1) { repository.permanentlyDeleteJob(123L) }
        verify(exactly = 1) { chipLevelRepo.permanentlyDeleteChipLevelInfo(123L) }
        verify(exactly = 1) { partsOrderRepo.clearState(123L) }
    }

    @Test
    fun `permanentlyDeleteJob does not clean up tracker when repo returns false`() = runTest(testDispatcher) {
        coEvery { repository.permanentlyDeleteJob(123L) } returns false

        var callbackResult: Boolean? = null
        viewModel.permanentlyDeleteJob(123L) { result ->
            callbackResult = result
        }
        advanceUntilIdle()

        assertFalse(callbackResult == true)
        coVerify(exactly = 1) { repository.permanentlyDeleteJob(123L) }
        verify(exactly = 0) { chipLevelRepo.permanentlyDeleteChipLevelInfo(123L) }
        verify(exactly = 0) { partsOrderRepo.clearState(123L) }
    }

    @Test
    fun `ensureFormInitialized preserves unsaved edits, brand selection, and captured images on re-entry`() = runTest(testDispatcher) {
        coEvery { repository.peekNextJobId() } returns 70L

        // New job initial entry
        viewModel.ensureFormInitialized(null)
        advanceUntilIdle()
        viewModel.onCustomerNameChange("Alice")
        viewModel.onBrandChipSelect("Dell")
        val mockUri = mockk<android.net.Uri>(relaxed = true)
        viewModel.addCapturedImage(mockUri)

        // Simulate returning from CameraScreen (re-triggers LaunchedEffect(null))
        viewModel.ensureFormInitialized(null)
        advanceUntilIdle()

        assertEquals("Alice", viewModel.jobFormUiState.value.customerName)
        assertEquals("Dell", viewModel.jobFormUiState.value.selectedBrand)
        assertEquals("Dell", viewModel.jobFormUiState.value.make)
        assertEquals(listOf(mockUri), viewModel.jobFormUiState.value.capturedImageUris)

        // Edit job initial entry
        val existing = mockJob(JobStatus.IN_PROGRESS).copy(jobId = 80L, customerName = "Bob", make = "HP")
        coEvery { repository.getJobById(80L) } returns existing
        coEvery { chipLevelRepo.getChipLevelInfo(80L) } returns null

        viewModel.ensureFormInitialized(80L)
        advanceUntilIdle()
        viewModel.onCustomerNameChange("Bob Updated")
        viewModel.onBrandChipSelect("Others")
        viewModel.onMakeChange("Custom Brand")
        viewModel.addCapturedImage(mockUri)

        // Simulate returning from CameraScreen (re-triggers LaunchedEffect(80L))
        viewModel.ensureFormInitialized(80L)
        advanceUntilIdle()

        assertEquals("Bob Updated", viewModel.jobFormUiState.value.customerName)
        assertEquals("Others", viewModel.jobFormUiState.value.selectedBrand)
        assertTrue(viewModel.jobFormUiState.value.showCustomBrand)
        assertEquals("Custom Brand", viewModel.jobFormUiState.value.make)
        assertEquals(listOf(mockUri), viewModel.jobFormUiState.value.capturedImageUris)
    }

    @Test
    fun `loadJobForEditing preserves remarks when job has only serviceCharge lineItem`() = runTest(testDispatcher) {
        val scOnly = com.example.jobsheetbook.domain.models.LineItem(
            catalogId = null,
            name = "Service charge",
            kind = com.example.jobsheetbook.domain.models.LineItemKind.SERVICE_CHARGE,
            quantity = 1,
            unitPrice = 500
        )
        val job = mockJob(JobStatus.RECEIVED).copy(
            jobId = 81L,
            customerPhone = "9876543210",
            customerName = "Service Only",
            remarks = "Hinge cracked near left corner",
            finalCost = 500,
            lineItems = listOf(scOnly)
        )
        coEvery { repository.getJobById(81L) } returns job
        coEvery { chipLevelRepo.getChipLevelInfo(81L) } returns null

        viewModel.loadJobForEditing(81L)
        advanceUntilIdle()

        val state = viewModel.jobFormUiState.value
        assertEquals(500, state.serviceCharge)
        assertTrue(state.lineItems.isEmpty())
        assertEquals("Hinge cracked near left corner", state.remarks)
    }

    @Test
    fun `saveJob does not resurrect concurrently soft-deleted job when editing`() = runTest(testDispatcher) {
        val activeJob = mockJob(JobStatus.IN_PROGRESS).copy(jobId = 82L, customerName = "Sam")
        coEvery { repository.getJobById(82L) } returns activeJob
        coEvery { chipLevelRepo.getChipLevelInfo(82L) } returns null

        viewModel.loadJobForEditing(82L)
        advanceUntilIdle()

        // Job gets soft-deleted concurrently before saveJob runs
        coEvery { repository.getJobByIdIncludingDeleted(82L) } returns activeJob.copy(isDeleted = true)

        var completed = false
        viewModel.saveJob { completed = true }
        advanceUntilIdle()

        assertFalse(completed)
        coVerify(exactly = 0) { manageJobUseCase.updateJob(any()) }
    }

    @Test
    fun `customerPhone lookup does not overwrite customerName while editing existing job`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.IN_PROGRESS).copy(
            jobId = 83L,
            customerPhone = "9876543210",
            customerName = "Job Specific Name"
        )
        coEvery { repository.getJobById(83L) } returns job
        coEvery { chipLevelRepo.getChipLevelInfo(83L) } returns null
        coEvery { repository.getCustomerByPhone("9876543210") } returns CustomerEntity("9876543210", "Different Stored Name")

        viewModel.loadJobForEditing(83L)
        advanceTimeBy(600)
        advanceUntilIdle()

        assertEquals("Job Specific Name", viewModel.jobFormUiState.value.customerName)
    }

    @Test
    fun `jobIdInput validator allows custom display IDs and flags permanently deleted numeric IDs`() = runTest(testDispatcher) {
        coEvery { repository.getJobByIdIncludingDeleted(123L) } returns mockJob(JobStatus.RECEIVED).copy(jobId = 123L)
        coEvery { repository.isPermanentlyDeleted(123L) } returns false
        coEvery { repository.isPermanentlyDeleted(124L) } returns true

        viewModel.resetForm(fetchNextId = false)
        viewModel.onJobIdChange("INV-123")
        advanceTimeBy(600)
        advanceUntilIdle()
        assertNull(viewModel.jobFormUiState.value.jobIdError)

        viewModel.onJobIdChange("D-00124")
        advanceTimeBy(600)
        advanceUntilIdle()
        assertNotNull(viewModel.jobFormUiState.value.jobIdError)
    }

    @Test
    fun `editing jobIdInput to a new D-prefixed ID persists displayJobId`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.RECEIVED).copy(jobId = 84L, customerPhone = "9876543210", customerName = "Alex")
        coEvery { repository.getJobById(84L) } returns job
        coEvery { repository.getJobByIdIncludingDeleted(84L) } returns job
        coEvery { chipLevelRepo.getChipLevelInfo(84L) } returns null
        val updateSlot = slot<Job>()
        coEvery { manageJobUseCase.updateJob(capture(updateSlot)) } returns true

        viewModel.loadJobForEditing(84L)
        advanceUntilIdle()
        viewModel.onJobIdChange("D-99999")
        viewModel.saveJob {}
        advanceUntilIdle()

        assertEquals(84L, updateSlot.captured.jobId)
        assertEquals("D-99999", updateSlot.captured.displayJobId)
    }

    @Test
    fun `saveJob skips Job details updated event when updateJob returns false`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.RECEIVED).copy(jobId = 840L, customerPhone = "9876543210", customerName = "Alex")
        coEvery { repository.getJobById(840L) } returns job
        coEvery { repository.getJobByIdIncludingDeleted(840L) } returns job
        coEvery { chipLevelRepo.getChipLevelInfo(840L) } returns null
        coEvery { manageJobUseCase.updateJob(any()) } returns false

        viewModel.loadJobForEditing(840L)
        advanceUntilIdle()
        viewModel.saveJob {}
        advanceUntilIdle()

        coVerify(exactly = 1) { manageJobUseCase.updateJob(any()) }
        coVerify(exactly = 0) { repository.insertEvent(any()) }
    }

    @Test
    fun `saveJob ignores double tap while in flight`() = runTest(testDispatcher) {
        coEvery { repository.getNextJobId() } returns 85L
        coEvery { repository.getJobByIdIncludingDeleted(any()) } returns null
        coEvery { repository.isPermanentlyDeleted(any()) } returns false
        coEvery { manageJobUseCase.saveJob(any()) } coAnswers {
            kotlinx.coroutines.delay(500)
            85L
        }

        viewModel.resetForm(fetchNextId = false)
        viewModel.onJobIdChange("D-00085")
        viewModel.onCustomerPhoneChange("9876543210")
        viewModel.onCustomerNameChange("Double Tap")

        var callbackCount = 0
        viewModel.saveJob { callbackCount++ }
        viewModel.saveJob { callbackCount++ }
        advanceUntilIdle()

        assertEquals(1, callbackCount)
        coVerify(exactly = 1) { manageJobUseCase.saveJob(any()) }
        assertFalse(viewModel.jobFormUiState.value.isSaving)
    }

    @Test
    fun `disabling manual override resets finalCost to serviceCharge when regular lineItems are empty`() = runTest(testDispatcher) {
        viewModel.resetForm(fetchNextId = false)
        viewModel.onServiceChargeChange(500)
        viewModel.setFinalCostManualOverride(true)
        viewModel.onFinalCostChange("1200")
        assertEquals(1200, viewModel.jobFormUiState.value.finalCost)
        assertTrue(viewModel.jobFormUiState.value.finalCostManualOverride)

        viewModel.setFinalCostManualOverride(false)
        assertFalse(viewModel.jobFormUiState.value.finalCostManualOverride)
        assertFalse(viewModel.jobFormUiState.value.finalCostEdited)
        assertEquals(500, viewModel.jobFormUiState.value.finalCost)
    }

    @Test
    fun `resolveChipLevelPrefill does not overwrite with manual job finalCost when manual override is active`() {
        val jobWithTracker = mockJob(JobStatus.CHIP_LEVEL).copy(
            jobId = 106L,
            finalCost = 3500,
            finalCostManualOverride = true
        )
        val existingInfo = ChipLevelInfo(jobId = 106L, tmJobId = "TM-106", tmCost = 900, finalCost = 2000, workDone = "IC")
        assertEquals(2000, viewModel.resolveChipLevelPrefill(jobWithTracker, existingInfo).finalCost)
        assertEquals(0, viewModel.resolveChipLevelPrefill(jobWithTracker, null).finalCost)
    }

    @Test
    fun `updateJobStatus ignores soft-deleted job`() = runTest(testDispatcher) {
        val deletedJob = mockJob(JobStatus.RECEIVED).copy(isDeleted = true)

        viewModel.updateJobStatus(deletedJob, JobStatus.READY.value, "Note")
        advanceUntilIdle()

        coVerify(exactly = 0) { manageJobUseCase.updateJob(any()) }
        coVerify(exactly = 0) { notificationStateRepo.resetState(any()) }
        assertNull(viewModel.pendingStatusTransition.value)
    }

    @Test
    fun `customerPhone auto-fill clears stale name when phone changes to unknown number`() = runTest(testDispatcher) {
        coEvery { repository.getCustomerByPhone("9876543210") } returns
            com.example.jobsheetbook.data.local.entities.CustomerEntity("9876543210", "Alice")
        coEvery { repository.getCustomerByPhone("9999999999") } returns null

        viewModel.resetForm(fetchNextId = false)
        viewModel.onCustomerPhoneChange("9876543210")
        advanceTimeBy(600)
        advanceUntilIdle()
        assertEquals("Alice", viewModel.jobFormUiState.value.customerName)

        viewModel.onCustomerPhoneChange("9999999999")
        advanceTimeBy(600)
        advanceUntilIdle()
        assertEquals("", viewModel.jobFormUiState.value.customerName)
    }

    @Test
    fun `editing delivered job allows overriding delivered date and updates delivery event`() = runTest(testDispatcher) {
        val originalDeliveredAt = 1_700_100_000_000L
        val overriddenDeliveredAt = 1_700_000_000_000L
        val deliveredJob = mockJob(JobStatus.DELIVERED).copy(
            jobId = 55L,
            customerPhone = "9876543210",
            customerName = "Alice",
            make = "Dell",
            model = "XPS",
            remarks = "Keyboard"
        )
        val deliveredEvent = JobEventEntity(
            eventId = "evt-delivered-55",
            jobId = 55L,
            eventType = "STATUS_CHANGE",
            description = "Delivered (Final handover date & time)",
            timestamp = originalDeliveredAt
        )

        coEvery { repository.getJobById(55L) } returns deliveredJob
        coEvery { repository.getLatestDeliveredEvent(55L) } returns deliveredEvent
        coEvery { repository.getCustomerByPhone("9876543210") } returns CustomerEntity("9876543210", "Alice")
        coEvery { chipLevelRepo.getChipLevelInfo(55L) } returns null
        coEvery { manageJobUseCase.updateJob(any()) } returns false

        viewModel.loadJobForEditing(55L)
        advanceUntilIdle()

        assertTrue(viewModel.jobFormUiState.value.isDeliveredStatus)
        assertEquals(originalDeliveredAt, viewModel.jobFormUiState.value.deliveredAtInput)

        viewModel.onDeliveredAtChange(overriddenDeliveredAt)
        var savedId: Long? = null
        viewModel.saveJob(onComplete = { savedId = it })
        advanceUntilIdle()

        assertEquals(55L, savedId)
        coVerify(exactly = 1) {
            repository.insertEvent(
                match {
                    it.eventId == "evt-delivered-55" &&
                        it.eventType == "STATUS_CHANGE" &&
                        it.timestamp == overriddenDeliveredAt
                }
            )
        }
        coVerify(exactly = 1) {
            repository.insertEvent(
                match {
                    it.jobId == 55L &&
                        it.eventType == "NOTE" &&
                        it.description.startsWith("Delivery date updated to ")
                }
            )
        }
    }

    @Test
    fun `editing delivered job does not write delivery event when job is deleted or missing`() = runTest(testDispatcher) {
        val originalDeliveredAt = 1_700_100_000_000L
        val overriddenDeliveredAt = 1_700_000_000_000L
        val deliveredJob = mockJob(JobStatus.DELIVERED).copy(
            jobId = 56L,
            customerPhone = "9876543210",
            customerName = "Alice",
            make = "Dell",
            model = "XPS",
            remarks = "Keyboard"
        )
        val deliveredEvent = JobEventEntity(
            eventId = "evt-delivered-56",
            jobId = 56L,
            eventType = "STATUS_CHANGE",
            description = "Delivered (Final handover date & time)",
            timestamp = originalDeliveredAt
        )

        coEvery { repository.getJobById(56L) } returns deliveredJob andThen null
        coEvery { repository.getLatestDeliveredEvent(56L) } returns deliveredEvent
        coEvery { repository.getCustomerByPhone("9876543210") } returns CustomerEntity("9876543210", "Alice")
        coEvery { chipLevelRepo.getChipLevelInfo(56L) } returns null
        coEvery { manageJobUseCase.updateJob(any()) } returns false

        viewModel.loadJobForEditing(56L)
        advanceUntilIdle()

        viewModel.onDeliveredAtChange(overriddenDeliveredAt)
        viewModel.saveJob(onComplete = {})
        advanceUntilIdle()

        coVerify(exactly = 0) { repository.insertEvent(any()) }
    }

    @Test
    fun `editing finalCost on chip-level job without tracker finalCost does not lock manual override`() = runTest(testDispatcher) {
        val chipJob = mockJob(JobStatus.CHIP_LEVEL).copy(jobId = 77L, finalCost = 1000)
        val emptyTrackerInfo = ChipLevelInfo(jobId = 77L, tmJobId = "", tmCost = 0, finalCost = 0, workDone = "")
        coEvery { repository.getJobById(77L) } returns chipJob
        coEvery { chipLevelRepo.getChipLevelInfo(77L) } returns emptyTrackerInfo

        viewModel.loadJobForEditing(77L)
        advanceUntilIdle()

        viewModel.onFinalCostChange("1200")
        assertFalse(viewModel.jobFormUiState.value.finalCostManualOverride)
    }

    @Test
    fun `text input callbacks preserve user capitalization and multiline casing`() = runTest(testDispatcher) {
        viewModel.onCustomerNameChange("McDonald ABC Pvt Ltd")
        viewModel.onMakeChange("ASUS")
        viewModel.onModelChange("ProBook XPS 15")
        viewModel.onRemarksChange("No display\nCheck BIOS & RAM IC")
        viewModel.onSerialNumberChange("abc-123-xyz")

        val state = viewModel.jobFormUiState.value
        assertEquals("McDonald ABC Pvt Ltd", state.customerName)
        assertEquals("ASUS", state.make)
        assertEquals("ProBook XPS 15", state.model)
        assertEquals("No display\nCheck BIOS & RAM IC", state.remarks)
        assertEquals("ABC-123-XYZ", state.serialNumber)
    }

    @Test
    fun `saveJob rejects zero and D-00000 manual database IDs`() = runTest(testDispatcher) {
        viewModel.onJobIdChange("0")
        viewModel.onCustomerPhoneChange("9876543210")
        viewModel.onCustomerNameChange("Test Customer")
        viewModel.saveJob {}
        advanceUntilIdle()
        assertEquals("Job ID must be greater than zero", viewModel.jobFormUiState.value.jobIdError)

        viewModel.onJobIdChange("D-00000")
        assertNull(viewModel.jobFormUiState.value.jobIdError)
        viewModel.saveJob {}
        advanceUntilIdle()
        assertEquals("Job ID must be greater than zero", viewModel.jobFormUiState.value.jobIdError)
    }

    @Test
    fun `hasUnsavedFormChanges compares against initial loaded job state`() = runTest(testDispatcher) {
        val job = mockJob(JobStatus.RECEIVED).copy(
            jobId = 90L,
            customerPhone = "9876543210",
            customerName = "Alex",
            make = "Dell",
            model = "Latitude"
        )
        coEvery { repository.getJobById(90L) } returns job
        coEvery { chipLevelRepo.getChipLevelInfo(90L) } returns null

        viewModel.loadJobForEditing(90L)
        advanceUntilIdle()

        assertFalse(viewModel.hasUnsavedFormChanges())

        viewModel.onJobIdChange("INV-999")
        assertTrue(viewModel.hasUnsavedFormChanges())
    }

    @Test
    fun `calculateTotalWithServiceCharge clamps at Int MAX_VALUE`() {
        val hugeItem = com.example.jobsheetbook.domain.models.LineItem(
            catalogId = null,
            name = "Expensive Part",
            variant = null,
            kind = com.example.jobsheetbook.domain.models.LineItemKind.SPARE,
            quantity = 1,
            unitPrice = Int.MAX_VALUE
        )
        val total = com.example.jobsheetbook.domain.catalog.LineItemMath.calculateTotalWithServiceCharge(
            listOf(hugeItem),
            serviceCharge = 500
        )
        assertEquals(Int.MAX_VALUE, total)
    }
}
