package com.example.jobsheetbook.data.sync

import android.util.Log
import com.example.jobsheetbook.data.local.dao.CustomerDao
import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.JobDeletionDao
import com.example.jobsheetbook.data.local.dao.JobEventDao
import com.example.jobsheetbook.data.local.dao.SyncOutboxDao
import com.example.jobsheetbook.data.local.entities.JobEntity
import com.example.jobsheetbook.data.local.entities.SyncOutboxEntity
import com.example.jobsheetbook.data.repository.ChipLevelRepository
import com.example.jobsheetbook.data.repository.PartsOrderRepository
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FirestoreSyncManagerTest {

    private val firestore = mockk<FirebaseFirestore>(relaxed = true)
    private val jobDao = mockk<JobDao>(relaxed = true)
    private val jobDeletionDao = mockk<JobDeletionDao>(relaxed = true)
    private val customerDao = mockk<CustomerDao>(relaxed = true)
    private val jobEventDao = mockk<JobEventDao>(relaxed = true)
    private val syncOutboxDao = mockk<SyncOutboxDao>(relaxed = true)
    private val syncPreferences = mockk<SyncPreferences>(relaxed = true)
    private val chipLevelRepo = mockk<ChipLevelRepository>(relaxed = true)
    private val partsOrderRepo = mockk<PartsOrderRepository>(relaxed = true)

    private lateinit var syncManager: FirestoreSyncManager

    @Before
    fun setup() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0
        every { Log.e(any(), any()) } returns 0
        every { Log.e(any(), any(), any()) } returns 0

        syncManager = FirestoreSyncManager(
            firestore = firestore,
            jobDao = jobDao,
            jobDeletionDao = jobDeletionDao,
            customerDao = customerDao,
            jobEventDao = jobEventDao,
            syncOutboxDao = syncOutboxDao,
            syncPreferences = syncPreferences,
            chipLevelRepo = chipLevelRepo,
            partsOrderRepo = partsOrderRepo
        )
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `pushPendingChanges uploads queued job without reading any remote collections`() = runTest {
        val job = JobEntity(
            jobId = 42L,
            customerPhone = "9876543210",
            customerName = "Alice",
            itemType = "Laptop",
            make = "Dell",
            model = "XPS",
            serialNumber = "",
            devicePassword = "",
            remarks = "Archived",
            isArchived = true,
            lastModified = 5000L
        )
        coEvery { syncOutboxDao.getAll() } returns listOf(
            SyncOutboxEntity(
                outboxKey = SyncOutboxEntity.jobKey(42L),
                entityType = SyncOutboxEntity.TYPE_JOB,
                entityId = "42",
                updatedAt = 5000L
            )
        )
        coEvery { jobDeletionDao.isPermanentlyDeleted(42L) } returns false
        coEvery { jobDao.getJobByIdIncludingDeleted(42L) } returns job

        val jobsCollection = mockk<CollectionReference>()
        val jobDoc = mockk<DocumentReference>()
        every { firestore.collection("jobs") } returns jobsCollection
        every { jobsCollection.document("42") } returns jobDoc
        every { jobDoc.set(any(), SetOptions.merge()) } returns Tasks.forResult(null)

        val result = syncManager.pushPendingChanges()

        assertTrue(result.success)
        assertEquals(1, result.jobsUploadedToCloud)
        verify(exactly = 0) { jobsCollection.get() }
        verify(exactly = 0) { firestore.collection("customers") }
        verify(exactly = 0) { firestore.collection("job_deletions") }
        verify(exactly = 0) { firestore.collection("chiplevel_tracker") }
        verify(exactly = 0) { firestore.collectionGroup("job_events") }
        coVerify(exactly = 1) { syncOutboxDao.deleteIfNotNewer(SyncOutboxEntity.jobKey(42L), 5000L) }
    }

    @Test
    fun `performFullManualSync uses cursor queries with 5s overlap, falls back on missing event index, and updates lastAutoSync`() = runTest {
        val cursor = Timestamp(1_000L, 0)
        val expectedOverlap = Timestamp(995L, 0)
        every { syncPreferences.getCursor(any()) } returns cursor
        coEvery { syncOutboxDao.getAll() } returns emptyList()
        coEvery { jobDeletionDao.getAll() } returns emptyList()

        val emptySnap = mockk<QuerySnapshot> {
            every { documents } returns emptyList()
        }

        val deletionsCol = mockk<CollectionReference>()
        val deletionsQuery = mockk<Query>()
        every { firestore.collection("job_deletions") } returns deletionsCol
        every { deletionsCol.whereGreaterThanOrEqualTo("cloudUpdatedAt", expectedOverlap) } returns deletionsQuery
        every { deletionsQuery.get() } returns Tasks.forResult(emptySnap)

        val jobsCol = mockk<CollectionReference>()
        val jobsQuery = mockk<Query>()
        val remoteJobDoc = mockk<DocumentSnapshot> {
            every { id } returns "101"
            every { data } returns mapOf(
                "jobId" to 101L,
                "customerPhone" to "9876543210",
                "customerName" to "Bob",
                "itemType" to "Laptop",
                "make" to "HP",
                "model" to "Envy",
                "remarks" to "Hinge",
                "status" to "Received",
                "lastModified" to 999_000L
            )
            every { getTimestamp("cloudUpdatedAt") } returns Timestamp(1_200L, 0)
            every { reference } returns mockk(relaxed = true)
        }
        val jobsSnap = mockk<QuerySnapshot> {
            every { documents } returns listOf(remoteJobDoc)
        }
        every { firestore.collection("jobs") } returns jobsCol
        every { jobsCol.whereGreaterThanOrEqualTo("cloudUpdatedAt", expectedOverlap) } returns jobsQuery
        every { jobsQuery.get() } returns Tasks.forResult(jobsSnap)

        val customersCol = mockk<CollectionReference>()
        val customersQuery = mockk<Query>()
        every { firestore.collection("customers") } returns customersCol
        every { customersCol.whereGreaterThanOrEqualTo("cloudUpdatedAt", expectedOverlap) } returns customersQuery
        every { customersQuery.get() } returns Tasks.forResult(emptySnap)

        val chipCol = mockk<CollectionReference>()
        val chipQuery = mockk<Query>()
        every { firestore.collection("chiplevel_tracker") } returns chipCol
        every { chipCol.whereGreaterThanOrEqualTo("cloudUpdatedAt", expectedOverlap) } returns chipQuery
        every { chipQuery.get() } returns Tasks.forResult(emptySnap)

        val eventsGroup = mockk<Query>()
        val eventsCursorQuery = mockk<Query>()
        val missingIndexEx = IllegalStateException("FAILED_PRECONDITION: The query requires an index")
        every { firestore.collectionGroup("job_events") } returns eventsGroup
        every { eventsGroup.whereGreaterThanOrEqualTo("cloudUpdatedAt", expectedOverlap) } returns eventsCursorQuery
        every { eventsCursorQuery.get() } returns Tasks.forException(missingIndexEx)
        every { eventsGroup.get() } returns Tasks.forResult(emptySnap)

        val result = syncManager.performFullManualSync()

        assertTrue(result.success)
        assertEquals(1, result.jobsUpdatedLocally)
        verify(exactly = 1) { jobsCol.whereGreaterThanOrEqualTo("cloudUpdatedAt", expectedOverlap) }
        verify(exactly = 0) { jobsCol.get() }
        verify(exactly = 1) { syncPreferences.setCursor(SyncPreferences.COLLECTION_JOBS, Timestamp(1_200L, 0)) }
        verify(exactly = 1) { eventsGroup.get() }
        verify(exactly = 0) { syncPreferences.setCursor(SyncPreferences.COLLECTION_EVENTS, any()) }
        verify(exactly = 1) { syncPreferences.setLastAutoSync(any()) }
    }

    @Test
    fun `performFullManualSync holds cursor before malformed remote job and reports skipped records`() = runTest {
        val cursor = Timestamp(1_000L, 0)
        val expectedOverlap = Timestamp(995L, 0)
        every { syncPreferences.getCursor(any()) } returns cursor
        coEvery { syncOutboxDao.getAll() } returns emptyList()
        coEvery { jobDeletionDao.getAll() } returns emptyList()

        val emptySnap = mockk<QuerySnapshot> {
            every { documents } returns emptyList()
        }

        val deletionsCol = mockk<CollectionReference>()
        val deletionsQuery = mockk<Query>()
        every { firestore.collection("job_deletions") } returns deletionsCol
        every { deletionsCol.whereGreaterThanOrEqualTo("cloudUpdatedAt", expectedOverlap) } returns deletionsQuery
        every { deletionsQuery.get() } returns Tasks.forResult(emptySnap)

        val validDoc = mockk<DocumentSnapshot> {
            every { id } returns "101"
            every { data } returns mapOf(
                "jobId" to 101L,
                "customerPhone" to "9876543210",
                "customerName" to "Bob",
                "itemType" to "Laptop",
                "make" to "HP",
                "model" to "Envy",
                "remarks" to "Hinge",
                "status" to "Received",
                "lastModified" to 999_000L
            )
            every { getTimestamp("cloudUpdatedAt") } returns Timestamp(1_100L, 0)
            every { reference } returns mockk(relaxed = true)
        }
        // Malformed job: jobId is a non-numeric map/object that causes JobEntity.fromMap to throw
        val malformedDoc = mockk<DocumentSnapshot> {
            every { id } returns "bad_job"
            every { data } returns mapOf(
                "jobId" to "not-a-number",
                "lineItems" to "not-a-list"
            )
            every { getTimestamp("cloudUpdatedAt") } returns Timestamp(1_200L, 0)
            every { reference } returns mockk(relaxed = true)
        }

        val jobsCol = mockk<CollectionReference>()
        val jobsQuery = mockk<Query>()
        val jobsSnap = mockk<QuerySnapshot> {
            every { documents } returns listOf(validDoc, malformedDoc)
        }
        every { firestore.collection("jobs") } returns jobsCol
        every { jobsCol.whereGreaterThanOrEqualTo("cloudUpdatedAt", expectedOverlap) } returns jobsQuery
        every { jobsQuery.get() } returns Tasks.forResult(jobsSnap)

        val customersCol = mockk<CollectionReference>()
        val customersQuery = mockk<Query>()
        every { firestore.collection("customers") } returns customersCol
        every { customersCol.whereGreaterThanOrEqualTo("cloudUpdatedAt", expectedOverlap) } returns customersQuery
        every { customersQuery.get() } returns Tasks.forResult(emptySnap)

        val chipCol = mockk<CollectionReference>()
        val chipQuery = mockk<Query>()
        every { firestore.collection("chiplevel_tracker") } returns chipCol
        every { chipCol.whereGreaterThanOrEqualTo("cloudUpdatedAt", expectedOverlap) } returns chipQuery
        every { chipQuery.get() } returns Tasks.forResult(emptySnap)

        val eventsGroup = mockk<Query>()
        val eventsQuery = mockk<Query>()
        every { firestore.collectionGroup("job_events") } returns eventsGroup
        every { eventsGroup.whereGreaterThanOrEqualTo("cloudUpdatedAt", expectedOverlap) } returns eventsQuery
        every { eventsQuery.get() } returns Tasks.forResult(emptySnap)

        val result = syncManager.performFullManualSync()

        assertFalse(result.success)
        assertEquals(1, result.skippedRecords)
        assertEquals(1, result.jobsUpdatedLocally)
        // Cursor should advance only to 1_100 (before the failed doc at 1_200), never to 1_200
        verify(exactly = 1) { syncPreferences.setCursor(SyncPreferences.COLLECTION_JOBS, Timestamp(1_100L, 0)) }
        verify(exactly = 0) { syncPreferences.setCursor(SyncPreferences.COLLECTION_JOBS, Timestamp(1_200L, 0)) }
        verify(exactly = 0) { syncPreferences.setLastAutoSync(any()) }
    }

    @Test
    fun `performFullManualSync reports failure when event collection sync throws`() = runTest {
        val cursor = Timestamp(1_000L, 0)
        val expectedOverlap = Timestamp(995L, 0)
        every { syncPreferences.getCursor(any()) } returns cursor
        coEvery { syncOutboxDao.getAll() } returns emptyList()
        coEvery { jobDeletionDao.getAll() } returns emptyList()

        val emptySnap = mockk<QuerySnapshot> {
            every { documents } returns emptyList()
        }

        for (colName in listOf("job_deletions", "jobs", "customers", "chiplevel_tracker")) {
            val col = mockk<CollectionReference>()
            val query = mockk<Query>()
            every { firestore.collection(colName) } returns col
            every { col.whereGreaterThanOrEqualTo("cloudUpdatedAt", expectedOverlap) } returns query
            every { query.get() } returns Tasks.forResult(emptySnap)
        }

        val eventsGroup = mockk<Query>()
        val eventsQuery = mockk<Query>()
        every { firestore.collectionGroup("job_events") } returns eventsGroup
        every { eventsGroup.whereGreaterThanOrEqualTo("cloudUpdatedAt", expectedOverlap) } returns eventsQuery
        every { eventsQuery.get() } returns Tasks.forException(RuntimeException("Network offline"))

        val result = syncManager.performFullManualSync()

        assertFalse(result.success)
        assertTrue(result.message.contains("events"))
        verify(exactly = 0) { syncPreferences.setLastAutoSync(any()) }
    }
}
