package com.example.jobsheetbook.data.repository

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.example.jobsheetbook.data.local.AppDatabase
import com.example.jobsheetbook.data.local.dao.CustomerDao
import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.JobDeletionDao
import com.example.jobsheetbook.data.local.dao.JobEventDao
import com.example.jobsheetbook.data.local.dao.SyncOutboxDao
import com.example.jobsheetbook.data.local.entities.JobEntity
import com.example.jobsheetbook.data.local.entities.JobEventEntity
import com.example.jobsheetbook.data.local.entities.SyncOutboxEntity
import com.example.jobsheetbook.data.sync.FirestoreSyncManager
import com.example.jobsheetbook.data.sync.SyncPreferences
import com.example.jobsheetbook.domain.models.Job
import com.example.jobsheetbook.domain.models.JobStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class JobRepositoryTest {

    private val appDatabase = mockk<AppDatabase>(relaxed = true)
    private val jobDao = mockk<JobDao>(relaxed = true)
    private val jobDeletionDao = mockk<JobDeletionDao>(relaxed = true)
    private val customerDao = mockk<CustomerDao>(relaxed = true)
    private val jobEventDao = mockk<JobEventDao>(relaxed = true)
    private val syncOutboxDao = mockk<SyncOutboxDao>(relaxed = true)
    private val syncManager = mockk<FirestoreSyncManager>(relaxed = true)
    private val syncPreferences = mockk<SyncPreferences>(relaxed = true)
    private val context = mockk<Context>(relaxed = true)

    private lateinit var repository: JobRepository

    @Before
    fun setup() {
        mockkStatic(Log::class)
        mockkStatic("androidx.room.RoomDatabaseKt")
        val transactionLambda = slot<suspend () -> Any?>()
        coEvery { appDatabase.withTransaction(capture(transactionLambda)) } coAnswers {
            transactionLambda.captured.invoke()
        }
        every { Log.w(any(), any<String>(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        every { syncPreferences.getReservedJobIdBlock() } returns null
        repository = JobRepository(context, appDatabase, customerDao, jobDao, jobDeletionDao, jobEventDao, syncOutboxDao, syncManager, syncPreferences)
    }

    @org.junit.After
    fun tearDown() {
        io.mockk.unmockkStatic(Log::class)
        io.mockk.unmockkStatic("androidx.room.RoomDatabaseKt")
    }

    private fun domainJob(jobId: Long = 1L, phone: String = "9876543210"): Job = Job(
        jobId = jobId,
        customerPhone = phone,
        customerName = "Test User",
        createdAt = 1000L,
        itemType = "Laptop",
        make = "Dell",
        model = "XPS",
        serialNumber = "SN1",
        devicePassword = "",
        remarks = "Fix hinge",
        status = JobStatus.RECEIVED,
        rawStatus = "Received",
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
    fun `updateJob refuses to resurrect permanently deleted job`() = runTest {
        coEvery { jobDeletionDao.isPermanentlyDeleted(5L) } returns true

        repository.updateJob(domainJob(jobId = 5L))

        coVerify(exactly = 0) { jobDao.updateJob(any()) }
        coVerify(exactly = 0) { syncManager.uploadJob(any()) }
    }

    @Test
    fun `updateJob refuses to resurrect locally soft-deleted job`() = runTest {
        coEvery { jobDeletionDao.isPermanentlyDeleted(6L) } returns false
        coEvery { jobDao.getJobByIdIncludingDeleted(6L) } returns JobEntity(
            jobId = 6L,
            customerPhone = "9876543210",
            customerName = "Test User",
            itemType = "Laptop",
            make = "Dell",
            model = "XPS",
            serialNumber = "SN1",
            devicePassword = "",
            remarks = "Fix hinge",
            isDeleted = true
        )

        repository.updateJob(domainJob(jobId = 6L))

        coVerify(exactly = 0) { jobDao.updateJob(any()) }
        coVerify(exactly = 0) { syncManager.uploadJob(any()) }
    }

    @Test
    fun `updateJob migrates cloud events when customerPhone changes`() = runTest {
        coEvery { jobDeletionDao.isPermanentlyDeleted(7L) } returns false
        coEvery { jobDao.getJobByIdIncludingDeleted(7L) } returns JobEntity(
            jobId = 7L,
            customerPhone = "",
            customerName = "Walk-in",
            itemType = "Laptop",
            make = "Dell",
            model = "XPS",
            serialNumber = "SN1",
            devicePassword = "",
            remarks = "Fix hinge",
            isDeleted = false
        )
        val events = listOf(JobEventEntity(eventId = "e1", jobId = 7L, eventType = "STATUS_CHANGE", description = "Created"))
        coEvery { jobEventDao.getAllEventsForJobIncludingDeleted(7L) } returns events

        repository.updateJob(domainJob(jobId = 7L, phone = "9876543210"))

        coVerify(exactly = 1) { jobDao.updateJob(any()) }
        coVerify(exactly = 1) {
            syncManager.migrateJobEventsCustomerPhone("", "9876543210", events)
        }
    }

    @Test
    fun `deleteJob uploads soft-deleted event tombstones`() = runTest {
        val jobEntity = JobEntity(
            jobId = 8L,
            customerPhone = "9876543210",
            customerName = "Test User",
            itemType = "Laptop",
            make = "Dell",
            model = "XPS",
            serialNumber = "SN1",
            devicePassword = "",
            remarks = "Fix hinge"
        )
        val event = JobEventEntity(eventId = "e8", jobId = 8L, eventType = "NOTE", description = "Note")
        coEvery { jobDao.getJobByIdIncludingDeleted(8L) } returns jobEntity
        coEvery { jobEventDao.getAllEventsForJobIncludingDeleted(8L) } returns listOf(event)

        repository.deleteJob(8L)

        coVerify(exactly = 1) { jobDao.softDeleteJob(8L, any()) }
        coVerify(exactly = 1) { jobEventDao.softDeleteEventsForJob(8L, any()) }
        coVerify(exactly = 1) { syncManager.uploadJob(match { it.jobId == 8L && it.isDeleted }) }
        coVerify(exactly = 1) { syncManager.uploadEvent(match { it.eventId == "e8" && it.isDeleted }) }
    }

    @Test
    fun `saveCustomer does not overwrite existing non-blank name with blank name`() = runTest {
        coEvery { customerDao.getCustomerByPhone("9876543210") } returns
            com.example.jobsheetbook.data.local.entities.CustomerEntity("9876543210", "Alice")

        repository.saveCustomer("9876543210", "")

        coVerify(exactly = 0) { customerDao.insertCustomer(any()) }
        coVerify(exactly = 0) { syncManager.uploadCustomer(any()) }
    }

    @Test
    fun `restoreDeletedJob aborts when job is permanently deleted`() = runTest {
        coEvery { jobDeletionDao.isPermanentlyDeleted(9L) } returns true

        val restored = repository.restoreDeletedJob(9L)

        org.junit.Assert.assertFalse(restored)
        coVerify(exactly = 0) { jobDao.updateJob(any()) }
        coVerify(exactly = 0) { jobEventDao.restoreEventsForJob(any(), any()) }
        coVerify(exactly = 0) { syncManager.uploadJob(any()) }
    }

    @Test
    fun `getJobsWithLimit and getFilteredJobsCount search globally when query is non-blank and keep status when blank`() = runTest {
        every { jobDao.getJobsWithLimit(any(), any(), any(), any(), any(), any()) } returns kotlinx.coroutines.flow.flowOf(emptyList())
        every { jobDao.getFilteredJobsCount(any(), any(), any(), any(), any()) } returns kotlinx.coroutines.flow.flowOf(0)

        repository.getJobsWithLimit(query = "  Dell ", status = "Ready", limit = 20).first()
        repository.getFilteredJobsCount(query = "  Dell ", status = "Ready").first()
        repository.getJobsWithLimit(query = "   ", status = "Ready", limit = 20).first()
        repository.getFilteredJobsCount(query = "   ", status = "Ready").first()

        verify(exactly = 1) { jobDao.getJobsWithLimit("Dell", null, 20, any(), any(), any()) }
        verify(exactly = 1) { jobDao.getFilteredJobsCount("Dell", null, any(), any(), any()) }
        verify(exactly = 1) { jobDao.getJobsWithLimit("", "Ready", 20, any(), any(), any()) }
        verify(exactly = 1) { jobDao.getFilteredJobsCount("", "Ready", any(), any(), any()) }
    }

    @Test
    fun `updateJob returns false and skips DB and cloud write when fields are unchanged`() = runTest {
        val existing = JobEntity(
            jobId = 10L,
            customerPhone = "9876543210",
            customerName = "Test User",
            createdAt = 1000L,
            itemType = "Laptop",
            make = "Dell",
            model = "XPS",
            serialNumber = "SN1",
            devicePassword = "",
            remarks = "Fix hinge",
            status = "Received",
            lastModified = 5000L
        )
        coEvery { jobDeletionDao.isPermanentlyDeleted(10L) } returns false
        coEvery { jobDao.getJobByIdIncludingDeleted(10L) } returns existing

        val changed = repository.updateJob(domainJob(jobId = 10L))

        org.junit.Assert.assertFalse(changed)
        coVerify(exactly = 0) { jobDao.updateJob(any()) }
        coVerify(exactly = 0) { syncOutboxDao.upsert(any()) }
        coVerify(exactly = 0) { syncManager.uploadJob(any()) }
    }

    @Test
    fun `saveJob enqueues outbox entry even when cloud upload fails`() = runTest {
        coEvery { jobDao.insertJob(any()) } returns 11L
        coEvery { syncManager.uploadJob(any()) } throws RuntimeException("Offline")

        repository.saveJob(domainJob(jobId = 11L))

        coVerify(exactly = 1) {
            syncOutboxDao.upsert(match {
                it.outboxKey == SyncOutboxEntity.jobKey(11L) && it.entityType == SyncOutboxEntity.TYPE_JOB
            })
        }
    }
}
