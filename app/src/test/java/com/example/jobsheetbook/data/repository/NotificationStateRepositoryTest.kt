package com.example.jobsheetbook.data.repository

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NotificationStateRepositoryTest {

    private lateinit var store: MutableMap<String, Any?>
    private lateinit var prefs: SharedPreferences
    private lateinit var repository: NotificationStateRepository

    @Before
    fun setup() {
        store = mutableMapOf()
        prefs = mockk(relaxed = true)
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)

        every { prefs.getString(any(), any()) } answers {
            val key = firstArg<String>()
            (store[key] as? String) ?: secondArg()
        }
        every { prefs.getInt(any(), any()) } answers {
            val key = firstArg<String>()
            (store[key] as? Int) ?: secondArg()
        }
        every { prefs.edit() } returns editor
        every { editor.putString(any(), any()) } answers {
            store[firstArg()] = secondArg<String?>()
            editor
        }
        every { editor.putInt(any(), any()) } answers {
            store[firstArg()] = secondArg<Int>()
            editor
        }
        every { editor.remove(any()) } answers {
            store.remove(firstArg<String>())
            editor
        }

        val context = mockk<Context>(relaxed = true)
        every { context.getSharedPreferences("notification_state_prefs", Context.MODE_PRIVATE) } returns prefs

        repository = NotificationStateRepository(context)
    }

    @Test
    fun `snooze resets notifyCount to zero so alerts can resume after snooze expires`() {
        repeat(5) {
            repository.incrementCount(42L)
        }
        assertEquals(5, repository.getState(42L).notifyCount)

        repository.snooze(42L, weeks = 1)

        val stateAfterSnooze = repository.getState(42L)
        assertEquals(0, stateAfterSnooze.notifyCount)
        assertTrue(stateAfterSnooze.snoozedUntil > System.currentTimeMillis())
    }
}
