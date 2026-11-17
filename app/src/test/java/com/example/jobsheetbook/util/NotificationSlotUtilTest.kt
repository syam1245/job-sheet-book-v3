package com.example.jobsheetbook.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationSlotUtilTest {

    private val today = "20261117"
    private val yesterday = "20261116"
    private val tomorrow = "20261118"

    @Test
    fun beforeTheSlot_returnsFalse() {
        // Slot is 10:25, current time is 10:00
        val isDue = NotificationSlotUtil.isSlotDue(
            currentHour = 10,
            currentMinute = 0,
            slotHour = 10,
            slotMinute = 25,
            currentDate = today,
            lastFiredDate = null
        )
        assertFalse(isDue)

        // Slot is 19:30, current time is 18:45
        val isDueEvening = NotificationSlotUtil.isSlotDue(
            currentHour = 18,
            currentMinute = 45,
            slotHour = 19,
            slotMinute = 30,
            currentDate = today,
            lastFiredDate = null
        )
        assertFalse(isDueEvening)
    }

    @Test
    fun exactlyAtTheSlot_returnsTrue() {
        // Current time exactly 10:25 for 10:25 slot
        val isDueExact = NotificationSlotUtil.isSlotDue(
            currentHour = 10,
            currentMinute = 25,
            slotHour = 10,
            slotMinute = 25,
            currentDate = today,
            lastFiredDate = null
        )
        assertTrue(isDueExact)

        // Current time exactly 19:30 for 19:30 slot
        val isDueExactEvening = NotificationSlotUtil.isSlotDue(
            currentHour = 19,
            currentMinute = 30,
            slotHour = 19,
            slotMinute = 30,
            currentDate = today,
            lastFiredDate = null
        )
        assertTrue(isDueExactEvening)
    }

    @Test
    fun insideTheWindow_returnsTrue() {
        // 1 hour after 10:25 slot: 11:25 (within 150 min grace)
        val isDue1HourAfter = NotificationSlotUtil.isSlotDue(
            currentHour = 11,
            currentMinute = 25,
            slotHour = 10,
            slotMinute = 25,
            currentDate = today,
            lastFiredDate = null
        )
        assertTrue(isDue1HourAfter)

        // 2 hours 29 minutes after 10:25 slot: 12:54 (1 minute before grace cutoff 12:55)
        val isDueNearCutoff = NotificationSlotUtil.isSlotDue(
            currentHour = 12,
            currentMinute = 54,
            slotHour = 10,
            slotMinute = 25,
            currentDate = today,
            lastFiredDate = null
        )
        assertTrue(isDueNearCutoff)
    }

    @Test
    fun exactlyAtSlotPlusGrace_returnsFalse() {
        // Slot is 10:25. 10:25 + 150 minutes = 12:55.
        // At exactly 12:55, window [10:25, 12:55) has expired -> not due.
        val isDueAtCutoff = NotificationSlotUtil.isSlotDue(
            currentHour = 12,
            currentMinute = 55,
            slotHour = 10,
            slotMinute = 25,
            currentDate = today,
            lastFiredDate = null
        )
        assertFalse(isDueAtCutoff)

        // Slot is 19:30. 19:30 + 150 minutes = 22:00.
        // At exactly 22:00, window [19:30, 22:00) has expired -> not due.
        val isDueEveningCutoff = NotificationSlotUtil.isSlotDue(
            currentHour = 22,
            currentMinute = 0,
            slotHour = 19,
            slotMinute = 30,
            currentDate = today,
            lastFiredDate = null
        )
        assertFalse(isDueEveningCutoff)
    }

    @Test
    fun afterTheWindow_returnsFalse() {
        // Slot is 10:25, grace is 150 minutes (ends 12:55).
        // At 12:56 (past grace), not due.
        val isDuePastGrace = NotificationSlotUtil.isSlotDue(
            currentHour = 12,
            currentMinute = 56,
            slotHour = 10,
            slotMinute = 25,
            currentDate = today,
            lastFiredDate = null
        )
        assertFalse(isDuePastGrace)

        // At 15:00 for 10:25 slot -> not due.
        val isDueMuchLater = NotificationSlotUtil.isSlotDue(
            currentHour = 15,
            currentMinute = 0,
            slotHour = 10,
            slotMinute = 25,
            currentDate = today,
            lastFiredDate = null
        )
        assertFalse(isDueMuchLater)
    }

    @Test
    fun alreadyFiredToday_returnsFalse() {
        // Inside window (11:00 for 10:25 slot), but already fired today
        val isDue = NotificationSlotUtil.isSlotDue(
            currentHour = 11,
            currentMinute = 0,
            slotHour = 10,
            slotMinute = 25,
            currentDate = today,
            lastFiredDate = today
        )
        assertFalse(isDue)
    }

    @Test
    fun nextDay_evaluatesAgainstNewDay() {
        // Fired yesterday. On the new day inside window (10:30 for 10:25 slot) -> true
        val isDueNewDayInside = NotificationSlotUtil.isSlotDue(
            currentHour = 10,
            currentMinute = 30,
            slotHour = 10,
            slotMinute = 25,
            currentDate = today,
            lastFiredDate = yesterday
        )
        assertTrue(isDueNewDayInside)

        // Fired yesterday. On the new day before slot (09:30) -> false
        val isDueNewDayBefore = NotificationSlotUtil.isSlotDue(
            currentHour = 9,
            currentMinute = 30,
            slotHour = 10,
            slotMinute = 25,
            currentDate = today,
            lastFiredDate = yesterday
        )
        assertFalse(isDueNewDayBefore)

        // Fired yesterday. On the new day after window (14:00) -> false
        val isDueNewDayAfter = NotificationSlotUtil.isSlotDue(
            currentHour = 14,
            currentMinute = 0,
            slotHour = 10,
            slotMinute = 25,
            currentDate = today,
            lastFiredDate = yesterday
        )
        assertFalse(isDueNewDayAfter)
    }

    @Test
    fun midnightBoundaries_2359_and_0001() {
        // 23:59: For evening slot 19:30, window ends at 22:00 (19:30 + 150m).
        // 23:59 is after 22:00, so it must return false!
        val isDue2359EveningSlot = NotificationSlotUtil.isSlotDue(
            currentHour = 23,
            currentMinute = 59,
            slotHour = 19,
            slotMinute = 30,
            currentDate = today,
            lastFiredDate = null
        )
        assertFalse(isDue2359EveningSlot)

        // 23:59: If a late slot was configured at 22:00, window is [22:00, 24:00) (bounded to same day).
        // 23:59 is within the window on the same day -> true.
        val isDue2359LateSlot = NotificationSlotUtil.isSlotDue(
            currentHour = 23,
            currentMinute = 59,
            slotHour = 22,
            slotMinute = 0,
            currentDate = today,
            lastFiredDate = null
        )
        assertTrue(isDue2359LateSlot)

        // 00:01: For all application slots (10:25, 13:00, 19:00, 19:30, 10:00), 00:01 is before slot start -> false.
        val slots = listOf(
            Pair(10, 25),
            Pair(13, 0),
            Pair(19, 0),
            Pair(19, 30),
            Pair(10, 0)
        )
        for ((sh, sm) in slots) {
            val isDue0001 = NotificationSlotUtil.isSlotDue(
                currentHour = 0,
                currentMinute = 1,
                slotHour = sh,
                slotMinute = sm,
                currentDate = tomorrow,
                lastFiredDate = today
            )
            assertFalse("Slot ($sh:$sm) must not be due at 00:01", isDue0001)
        }
    }

    @Test
    fun noSlotIsDueAtNight_2300_0300_0600() {
        val appSlots = listOf(
            Pair(10, 25), // Missing cost morning
            Pair(13, 0),  // Missing cost afternoon
            Pair(19, 0),  // Missing cost evening
            Pair(19, 30), // Daily report
            Pair(10, 0)   // Monday parts reminder
        )
        val nightTimes = listOf(
            Pair(23, 0), // 11:00 PM
            Pair(3, 0),  // 3:00 AM
            Pair(6, 0)   // 6:00 AM
        )

        for ((ch, cm) in nightTimes) {
            for ((sh, sm) in appSlots) {
                val isDue = NotificationSlotUtil.isSlotDue(
                    currentHour = ch,
                    currentMinute = cm,
                    slotHour = sh,
                    slotMinute = sm,
                    currentDate = today,
                    lastFiredDate = null // even if never fired!
                )
                assertFalse("Slot ($sh:$sm) must NOT be due at night time ($ch:$cm)", isDue)
            }
        }
    }
}
