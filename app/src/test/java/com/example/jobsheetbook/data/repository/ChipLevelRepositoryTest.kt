package com.example.jobsheetbook.data.repository

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ChipLevelRepositoryTest {

    private lateinit var store: MutableMap<String, Any?>
    private lateinit var prefs: SharedPreferences
    private lateinit var context: Context
    private lateinit var repository: ChipLevelRepository

    @Before
    fun setup() {
        store = mutableMapOf()
        prefs = mockk(relaxed = true)
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)

        every { prefs.all } answers { store.toMap() }
        every { prefs.getString(any(), any()) } answers {
            val key = firstArg<String>()
            (store[key] as? String) ?: secondArg()
        }
        every { prefs.edit() } returns editor
        every { editor.putString(any(), any()) } answers {
            store[firstArg()] = secondArg<String?>()
            editor
        }
        every { editor.remove(any()) } answers {
            store.remove(firstArg<String>())
            editor
        }

        context = mockk(relaxed = true)
        every { context.getSharedPreferences("chiplevel_prefs", Context.MODE_PRIVATE) } returns prefs

        repository = ChipLevelRepository(context)
    }

    @Test
    fun `applyRemoteDeletion preserves remote timestamps and fields without local record`() {
        val remoteTombstone = ChipLevelInfo(
            jobId = 101L,
            tmJobId = "TM-101",
            tmCost = 900,
            finalCost = 2200,
            workDone = "Power IC",
            tmStatus = "In Hand",
            pickedUp = true,
            pickedUpAt = 1000L,
            lastModified = 5000L,
            lastSyncUpdate = 5000L,
            isDeleted = true
        )

        repository.applyRemoteDeletion(remoteTombstone)

        assertNull(repository.getChipLevelInfo(101L))
        val tombstones = repository.getTombstones()
        assertEquals(1, tombstones.size)
        val saved = tombstones.first()
        assertTrue(saved.isDeleted)
        assertEquals("TM-101", saved.tmJobId)
        assertEquals(900, saved.tmCost)
        assertEquals(2200, saved.finalCost)
        assertEquals(5000L, saved.lastModified)
        assertEquals(5000L, saved.lastSyncUpdate)
    }

    @Test
    fun `applyRemoteDeletion preserves local metadata when remote tombstone is sparse`() {
        val local = ChipLevelInfo(
            jobId = 202L,
            tmJobId = "TM-202",
            tmCost = 700,
            finalCost = 1800,
            workDone = "Display connector",
            tmStatus = "In Hand",
            pickedUp = true,
            pickedUpAt = 2000L,
            lastModified = 3000L,
            lastSyncUpdate = 3000L,
            isDeleted = false
        )
        repository.saveChipLevelInfo(local, preserveLastModified = true)

        val sparseRemoteTombstone = ChipLevelInfo(
            jobId = 202L,
            tmJobId = "",
            tmCost = 0,
            finalCost = 0,
            workDone = "",
            lastModified = 9000L,
            lastSyncUpdate = 9000L,
            isDeleted = true
        )

        repository.applyRemoteDeletion(sparseRemoteTombstone)

        assertNull(repository.getChipLevelInfo(202L))
        val saved = repository.getTombstones().first { it.jobId == 202L }
        assertTrue(saved.isDeleted)
        assertEquals("TM-202", saved.tmJobId)
        assertEquals(700, saved.tmCost)
        assertEquals(1800, saved.finalCost)
        assertEquals("Display connector", saved.workDone)
        assertEquals("In Hand", saved.tmStatus)
        assertEquals(9000L, saved.lastModified)
        assertEquals(9000L, saved.lastSyncUpdate)
    }
}
