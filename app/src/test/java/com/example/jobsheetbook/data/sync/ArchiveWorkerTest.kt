package com.example.jobsheetbook.data.sync

import android.app.Application
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.SyncOutboxDao
import com.example.jobsheetbook.data.local.entities.SyncOutboxEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ArchiveWorkerTest {

    private val context = mockk<Application>(relaxed = true)
    private val workerParams = mockk<WorkerParameters>(relaxed = true)
    private val jobDao = mockk<JobDao>(relaxed = true)
    private val syncOutboxDao = mockk<SyncOutboxDao>(relaxed = true)
    private val workManager = mockk<WorkManager>(relaxed = true)

    @Before
    fun setup() {
        every { context.applicationContext } returns context
        mockkObject(WorkManager.Companion)
        every { WorkManager.getInstance(any()) } returns workManager
    }

    @After
    fun tearDown() {
        unmockkObject(WorkManager.Companion)
    }

    @Test
    fun `doWork enqueues archived jobs into outbox and schedules push_only sync`() = runTest {
        coEvery { jobDao.getJobIdsEligibleForArchive(any()) } returns listOf(15L, 16L)
        coEvery { jobDao.markJobsArchivedByIds(listOf(15L, 16L), any()) } returns 2

        val worker = ArchiveWorker(context, workerParams, jobDao, syncOutboxDao)
        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        coVerify(exactly = 1) {
            syncOutboxDao.upsertAll(match { list ->
                list.map { it.outboxKey }.toSet() == setOf(
                    SyncOutboxEntity.jobKey(15L),
                    SyncOutboxEntity.jobKey(16L)
                )
            })
        }

        val requestSlot = slot<OneTimeWorkRequest>()
        verify(exactly = 1) {
            workManager.enqueueUniqueWork(
                "sync_after_archive",
                ExistingWorkPolicy.REPLACE,
                capture(requestSlot)
            )
        }
        assertTrue(requestSlot.captured.workSpec.input.getBoolean("push_only", false))
    }
}
