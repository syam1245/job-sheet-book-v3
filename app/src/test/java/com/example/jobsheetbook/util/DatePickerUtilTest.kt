package com.example.jobsheetbook.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class DatePickerUtilTest {

    @Test
    fun `utcPickerMillisToLocalMidnight preserves calendar date in negative UTC offset`() {
        val newYork = TimeZone.getTimeZone("America/New_York")
        val utcMidnightDec1 = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 1, 0, 0, 0)
        }.timeInMillis

        val localMidnight = DatePickerUtil.utcPickerMillisToLocalMidnight(utcMidnightDec1, newYork)

        val localCal = Calendar.getInstance(newYork).apply { timeInMillis = localMidnight }
        assertEquals(2026, localCal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, localCal.get(Calendar.MONTH))
        assertEquals(1, localCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(0, localCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, localCal.get(Calendar.MINUTE))
    }

    @Test
    fun `localMillisToUtcPickerMidnight round-trips back to UTC midnight for positive and negative offsets`() {
        val timeZones = listOf(
            TimeZone.getTimeZone("Asia/Kolkata"),
            TimeZone.getTimeZone("America/New_York")
        )
        for (tz in timeZones) {
            val localCal = Calendar.getInstance(tz).apply {
                clear()
                set(2026, Calendar.DECEMBER, 1, 14, 30, 0)
            }
            val utcPickerMillis = DatePickerUtil.localMillisToUtcPickerMidnight(localCal.timeInMillis, tz)
            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                timeInMillis = utcPickerMillis
            }
            assertEquals(2026, utcCal.get(Calendar.YEAR))
            assertEquals(Calendar.DECEMBER, utcCal.get(Calendar.MONTH))
            assertEquals(1, utcCal.get(Calendar.DAY_OF_MONTH))
            assertEquals(0, utcCal.get(Calendar.HOUR_OF_DAY))
        }
    }
}
