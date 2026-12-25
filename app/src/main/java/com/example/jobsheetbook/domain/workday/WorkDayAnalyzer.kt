package com.example.jobsheetbook.domain.workday

import com.example.jobsheetbook.data.local.entities.WorkDayEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class DayAttendanceState {
    WORKED,
    ON_LEAVE,
    NO_JOBS_WORKING,
    UNCONFIRMED,
    SUNDAY_OFF
}

data class MissedWorkDay(
    val dateKey: String,
    val displayDate: String
)

data class CalendarDayInfo(
    val dateKey: String,
    val dayOfMonth: Int,
    val dayOfWeek: Int,
    val state: DayAttendanceState,
    val jobCount: Int,
    val note: String = ""
)

data class MonthSummary(
    val year: Int,
    val monthZeroBased: Int,
    val workingDays: Int,
    val leaveDays: Int,
    val sundayOffDays: Int,
    val totalJobs: Int,
    val days: List<CalendarDayInfo>
)

/**
 * Pure domain helper for Mon-Sat working schedule, Sunday off-day handling,
 * missed-workday detection, and monthly attendance summaries.
 */
object WorkDayAnalyzer {

    const val DEFAULT_LOOKBACK_DAYS = 14

    fun toDateKey(timestampMs: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = timestampMs }
        return formatCalendarKey(cal)
    }

    fun formatCalendarKey(cal: Calendar): String {
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
    }

    fun parseDateKey(dateKey: String, timeZone: TimeZone = TimeZone.getDefault()): Calendar? {
        val parts = dateKey.split("-")
        if (parts.size != 3) return null
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        if (m !in 1..12 || d !in 1..31 || y !in 1900..9999) return null
        return try {
            Calendar.getInstance(timeZone).apply {
                isLenient = false
                clear()
                set(Calendar.YEAR, y)
                set(Calendar.MONTH, m - 1)
                set(Calendar.DAY_OF_MONTH, d)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                // Force strict calendar field resolution; throws IllegalArgumentException on invalid dates like 2026-02-31.
                timeInMillis
            }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun formatDisplayDate(dateKey: String, timeZone: TimeZone = TimeZone.getDefault()): String {
        val cal = parseDateKey(dateKey, timeZone) ?: return dateKey
        val fmt = SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).apply {
            this.timeZone = timeZone
        }
        return fmt.format(cal.time)
    }

    fun isSunday(dateKey: String, timeZone: TimeZone = TimeZone.getDefault()): Boolean {
        val cal = parseDateKey(dateKey, timeZone) ?: return false
        return cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
    }

    /**
     * Finds past Mon-Sat working days within [lookbackDays] (ending yesterday)
     * that have no job creations, no recorded job activity, and no explicit [WorkDayEntity].
     * Returns most recent missed days first.
     */
    fun findUnconfirmedMissedDays(
        jobCreationTimestamps: List<Long>,
        activityTimestamps: List<Long>,
        recordedWorkDays: List<WorkDayEntity>,
        nowMs: Long = System.currentTimeMillis(),
        lookbackDays: Int = DEFAULT_LOOKBACK_DAYS,
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<MissedWorkDay> {
        val allTimestamps = jobCreationTimestamps + activityTimestamps
        if (allTimestamps.isEmpty() || lookbackDays <= 0) return emptyList()

        val activeDateKeys = allTimestamps.map { toDateKey(it, timeZone) }.toSet()
        val recordedKeys = recordedWorkDays
            .filter { !it.isDeleted }
            .map { it.dateKey }
            .toSet()

        val earliestMs = allTimestamps.minOrNull() ?: return emptyList()
        val earliestKey = toDateKey(earliestMs, timeZone)

        val cursor = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, -1) // Start from yesterday; never flag today
        }

        val missed = mutableListOf<MissedWorkDay>()
        for (i in 0 until lookbackDays) {
            val key = formatCalendarKey(cursor)
            if (key < earliestKey) break

            val isSunday = cursor.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
            if (!isSunday && key !in activeDateKeys && key !in recordedKeys) {
                missed.add(MissedWorkDay(dateKey = key, displayDate = formatDisplayDate(key, timeZone)))
            }
            cursor.add(Calendar.DAY_OF_MONTH, -1)
        }
        return missed
    }

    /**
     * Builds the full month attendance grid and summary counts for the Leave Calendar UI.
     */
    fun buildMonthSummary(
        year: Int,
        monthZeroBased: Int,
        jobCreationTimestamps: List<Long>,
        recordedWorkDays: List<WorkDayEntity>,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
        activityTimestamps: List<Long> = emptyList()
    ): MonthSummary {
        val todayKey = toDateKey(nowMs, timeZone)
        val jobCountsByDate = jobCreationTimestamps
            .groupingBy { toDateKey(it, timeZone) }
            .eachCount()
        val activityDateKeys = activityTimestamps
            .map { toDateKey(it, timeZone) }
            .toSet()

        val recordedByDate = recordedWorkDays
            .filter { !it.isDeleted }
            .associateBy { it.dateKey }

        val cal = Calendar.getInstance(timeZone).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val days = mutableListOf<CalendarDayInfo>()
        var workingDays = 0
        var leaveDays = 0
        var sundayOffDays = 0
        var totalJobs = 0

        for (day in 1..maxDay) {
            cal.set(Calendar.DAY_OF_MONTH, day)
            val key = formatCalendarKey(cal)
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            val jobCount = jobCountsByDate[key] ?: 0
            val record = recordedByDate[key]
            val note = record?.note ?: ""

            val state = when {
                record?.status == WorkDayEntity.STATUS_ON_LEAVE -> DayAttendanceState.ON_LEAVE
                record?.status == WorkDayEntity.STATUS_WORKED_EXTRA -> DayAttendanceState.WORKED
                jobCount > 0 || key in activityDateKeys -> DayAttendanceState.WORKED
                dow == Calendar.SUNDAY -> DayAttendanceState.SUNDAY_OFF
                record?.status == WorkDayEntity.STATUS_NO_JOBS_WORKING -> DayAttendanceState.NO_JOBS_WORKING
                key < todayKey -> DayAttendanceState.UNCONFIRMED
                else -> DayAttendanceState.NO_JOBS_WORKING
            }

            if (key <= todayKey) {
                when (state) {
                    DayAttendanceState.WORKED -> workingDays++
                    DayAttendanceState.NO_JOBS_WORKING -> if (key < todayKey) workingDays++
                    DayAttendanceState.ON_LEAVE -> leaveDays++
                    DayAttendanceState.SUNDAY_OFF -> sundayOffDays++
                    DayAttendanceState.UNCONFIRMED -> Unit
                }
            }
            totalJobs += jobCount

            days.add(
                CalendarDayInfo(
                    dateKey = key,
                    dayOfMonth = day,
                    dayOfWeek = dow,
                    state = state,
                    jobCount = jobCount,
                    note = note
                )
            )
        }

        return MonthSummary(
            year = year,
            monthZeroBased = monthZeroBased,
            workingDays = workingDays,
            leaveDays = leaveDays,
            sundayOffDays = sundayOffDays,
            totalJobs = totalJobs,
            days = days
        )
    }
}
