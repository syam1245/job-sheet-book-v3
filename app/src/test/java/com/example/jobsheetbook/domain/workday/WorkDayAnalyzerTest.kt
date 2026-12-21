package com.example.jobsheetbook.domain.workday

import com.example.jobsheetbook.data.local.entities.WorkDayEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class WorkDayAnalyzerTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun ms(year: Int, monthOneBased: Int, day: Int, hour: Int = 12): Long {
        return Calendar.getInstance(utc).apply {
            clear()
            set(year, monthOneBased - 1, day, hour, 0, 0)
        }.timeInMillis
    }

    @Test
    fun `findUnconfirmedMissedDays skips Sundays, active days, and recorded days`() {
        // 2026-12-18 is Friday; 2026-12-13 is Sunday
        val now = ms(2026, 12, 18, 18)
        val jobCreations = listOf(
            ms(2026, 12, 12, 10), // Sat (earliest)
            ms(2026, 12, 14, 11)  // Mon
        )
        val activity = listOf(
            ms(2026, 12, 15, 16)  // Tue had delivery/status event
        )
        val recorded = listOf(
            WorkDayEntity(dateKey = "2026-12-16", status = WorkDayEntity.STATUS_ON_LEAVE) // Wed marked leave
        )

        // Expected missed: only Thu 2026-12-17 (Sun 13 skipped, Fri 18 is today so skipped)
        val missed = WorkDayAnalyzer.findUnconfirmedMissedDays(
            jobCreationTimestamps = jobCreations,
            activityTimestamps = activity,
            recordedWorkDays = recorded,
            nowMs = now,
            lookbackDays = 14,
            timeZone = utc
        )

        assertEquals(listOf("2026-12-17"), missed.map { it.dateKey })
    }

    @Test
    fun `findUnconfirmedMissedDays returns empty when no jobs exist yet`() {
        val missed = WorkDayAnalyzer.findUnconfirmedMissedDays(
            jobCreationTimestamps = emptyList(),
            activityTimestamps = emptyList(),
            recordedWorkDays = emptyList(),
            nowMs = ms(2026, 12, 18),
            timeZone = utc
        )
        assertTrue(missed.isEmpty())
    }

    @Test
    fun `buildMonthSummary counts working days, leaves, Sundays, and jobs accurately`() {
        val now = ms(2026, 12, 18, 15) // Dec 18, 2026 (Fri)
        val jobs = listOf(
            ms(2026, 12, 14, 10),
            ms(2026, 12, 14, 14), // 2 jobs on Mon Dec 14
            ms(2026, 12, 18, 9)   // 1 job on Fri Dec 18 (today)
        )
        val recorded = listOf(
            WorkDayEntity(dateKey = "2026-12-15", status = WorkDayEntity.STATUS_ON_LEAVE, note = "Personal"),
            WorkDayEntity(dateKey = "2026-12-16", status = WorkDayEntity.STATUS_NO_JOBS_WORKING)
        )

        val summary = WorkDayAnalyzer.buildMonthSummary(
            year = 2026,
            monthZeroBased = Calendar.DECEMBER,
            jobCreationTimestamps = jobs,
            recordedWorkDays = recorded,
            nowMs = now,
            timeZone = utc
        )

        assertEquals(3, summary.totalJobs)
        assertEquals(1, summary.leaveDays)
        assertEquals(2, summary.sundayOffDays) // Dec 6, Dec 13 up to Dec 18
        assertEquals(3, summary.workingDays)   // Dec 14 (2j), Dec 16 (0j confirmed), Dec 18 (1j)

        val dec15 = summary.days.first { it.dateKey == "2026-12-15" }
        assertEquals(DayAttendanceState.ON_LEAVE, dec15.state)
        assertEquals("Personal", dec15.note)

        val dec17 = summary.days.first { it.dateKey == "2026-12-17" }
        assertEquals(DayAttendanceState.UNCONFIRMED, dec17.state)
    }
}
