package com.example.jobsheetbook.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class DisplayJobIdFormatterTest {

    @Test
    fun `formats december 2026 with 3 digit padding`() {
        assertEquals("DEC26-001", DisplayJobIdFormatter.format(2026, Calendar.DECEMBER, 1))
        assertEquals("DEC26-018", DisplayJobIdFormatter.format(2026, Calendar.DECEMBER, 18))
        assertEquals("DEC26-999", DisplayJobIdFormatter.format(2026, Calendar.DECEMBER, 999))
    }

    @Test
    fun `auto expands cleanly past 999 without cap`() {
        assertEquals("DEC26-1000", DisplayJobIdFormatter.format(2026, Calendar.DECEMBER, 1000))
        assertEquals("FEB27-2500", DisplayJobIdFormatter.format(2027, Calendar.FEBRUARY, 2500))
        assertEquals("NOV27-10000", DisplayJobIdFormatter.format(2027, Calendar.NOVEMBER, 10000))
    }

    @Test
    fun `uses all 12 month abbreviations accurately`() {
        val expected = listOf(
            "JAN", "FEB", "MAR", "APR", "MAY", "JUN",
            "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"
        )
        expected.forEachIndexed { monthIndex, code ->
            assertEquals("${code}27-001", DisplayJobIdFormatter.format(2027, monthIndex, 1))
        }
    }

    @Test
    fun `parses valid MMMYY-NNN strings case insensitively`() {
        val parsed = DisplayJobIdFormatter.parse("dec26-042")
        assertNotNull(parsed)
        assertEquals("DEC", parsed?.monthCode)
        assertEquals(2026, parsed?.year)
        assertEquals(42, parsed?.serial)

        val large = DisplayJobIdFormatter.parse("JAN27-2500")
        assertNotNull(large)
        assertEquals("JAN", large?.monthCode)
        assertEquals(2027, large?.year)
        assertEquals(2500, large?.serial)
    }

    @Test
    fun `rejects legacy D- ids and invalid month codes`() {
        assertNull(DisplayJobIdFormatter.parse("D-13746"))
        assertNull(DisplayJobIdFormatter.parse("13746"))
        assertNull(DisplayJobIdFormatter.parse("FOO26-001"))
        assertNull(DisplayJobIdFormatter.parse("DEC26-000"))
        assertNull(DisplayJobIdFormatter.parse("DEC26-ABC"))
    }
}
