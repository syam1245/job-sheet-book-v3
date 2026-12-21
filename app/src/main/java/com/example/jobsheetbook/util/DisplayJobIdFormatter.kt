package com.example.jobsheetbook.util

import java.util.Calendar
import java.util.Locale

data class ParsedDisplayJobId(
    val monthCode: String,
    val year: Int,
    val serial: Int
)

/**
 * Formats and parses the year-resetting display job number format: `MMMYY-NNN`
 * (e.g. `DEC26-001`, `JAN27-001`, auto-expanding beyond 999 to `1000`, `2500`, etc.).
 */
object DisplayJobIdFormatter {
    private val MONTH_CODES = arrayOf(
        "JAN", "FEB", "MAR", "APR", "MAY", "JUN",
        "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"
    )

    private val FORMAT_REGEX = Regex("^([A-Za-z]{3})(\\d{2})-(\\d+)$")

    fun monthCode(monthZeroBased: Int): String {
        val index = monthZeroBased.coerceIn(0, 11)
        return MONTH_CODES[index]
    }

    fun yearTwoDigits(year: Int): String = String.format(Locale.US, "%02d", year % 100)

    fun format(year: Int, monthZeroBased: Int, serial: Int): String {
        val safeSerial = serial.coerceAtLeast(1)
        return String.format(
            Locale.US,
            "%s%02d-%03d",
            monthCode(monthZeroBased),
            year % 100,
            safeSerial
        )
    }

    fun formatForTimestamp(timestampMillis: Long, serial: Int): String {
        val (year, month) = yearAndMonth(timestampMillis)
        return format(year, month, serial)
    }

    fun yearAndMonth(timestampMillis: Long = System.currentTimeMillis()): Pair<Int, Int> {
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
        return cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH)
    }

    fun parse(input: String): ParsedDisplayJobId? {
        val match = FORMAT_REGEX.matchEntire(input.trim()) ?: return null
        val month = match.groupValues[1].uppercase(Locale.US)
        if (month !in MONTH_CODES) return null
        val yy = match.groupValues[2].toIntOrNull() ?: return null
        val serial = match.groupValues[3].toIntOrNull() ?: return null
        if (serial <= 0) return null
        return ParsedDisplayJobId(
            monthCode = month,
            year = 2000 + yy,
            serial = serial
        )
    }
}
