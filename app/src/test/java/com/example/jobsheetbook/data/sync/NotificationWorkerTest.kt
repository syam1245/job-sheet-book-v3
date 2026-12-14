package com.example.jobsheetbook.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class NotificationWorkerTest {

    @Test
    fun `daysBetweenMidnightMillis handles spring-forward 23h and fall-back 25h DST transitions`() {
        val tz = TimeZone.getTimeZone("America/New_York")

        // 2026-03-08 is US spring forward (23-hour day)
        val beforeSpring = Calendar.getInstance(tz).apply {
            set(2026, Calendar.MARCH, 8, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val afterSpring = Calendar.getInstance(tz).apply {
            set(2026, Calendar.MARCH, 9, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(1L, NotificationWorker.daysBetweenMidnightMillis(beforeSpring, afterSpring))
        assertEquals(-1L, NotificationWorker.daysBetweenMidnightMillis(afterSpring, beforeSpring))

        // 2026-11-01 is US fall back (25-hour day)
        val beforeFall = Calendar.getInstance(tz).apply {
            set(2026, Calendar.NOVEMBER, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val afterFall = Calendar.getInstance(tz).apply {
            set(2026, Calendar.NOVEMBER, 2, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(1L, NotificationWorker.daysBetweenMidnightMillis(beforeFall, afterFall))
        assertEquals(-1L, NotificationWorker.daysBetweenMidnightMillis(afterFall, beforeFall))
    }
}
