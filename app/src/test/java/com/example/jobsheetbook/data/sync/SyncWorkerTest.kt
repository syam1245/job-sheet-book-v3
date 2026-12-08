package com.example.jobsheetbook.data.sync

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class SyncWorkerTest {

    private val context = mockk<Context>(relaxed = true)
    private val workerParams = mockk<WorkerParameters>(relaxed = true)
    private val syncManager = mockk<FirestoreSyncManager>(relaxed = true)
    private val syncPreferences = mockk<SyncPreferences>(relaxed = true)

    @Before
    fun setup() {
        every { workerParams.inputData } returns workDataOf()
    }

    @Test
    fun `push_only worker pushes pending changes without calling full sync`() = runTest {
        every { workerParams.inputData } returns workDataOf("push_only" to true)
        coEvery { syncManager.pushPendingChanges() } returns SyncResult(success = true)

        val worker = SyncWorker(context, workerParams, syncManager, syncPreferences)
        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        coVerify(exactly = 1) { syncManager.pushPendingChanges() }
        coVerify(exactly = 0) { syncManager.performFullManualSync(any()) }
    }

    @Test
    fun `startup worker skips sync when recent startup sync updated shared lastAutoSync`() = runTest {
        every { syncPreferences.getLastAutoSync() } returns System.currentTimeMillis() - 60_000L

        val worker = SyncWorker(context, workerParams, syncManager, syncPreferences)
        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        coVerify(exactly = 0) { syncManager.performFullManualSync(any()) }
    }

    @Test
    fun `worker runs sync when throttle window has elapsed`() = runTest {
        every { syncPreferences.getLastAutoSync() } returns System.currentTimeMillis() - (20 * 60 * 1000L)
        coEvery { syncManager.performFullManualSync(any()) } returns SyncResult(success = true)

        val worker = SyncWorker(context, workerParams, syncManager, syncPreferences)
        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        coVerify(exactly = 1) { syncManager.performFullManualSync(false) }
    }
}
