package com.example.jobsheetbook.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MonotonicTimestampTest {

    @Before
    fun setup() {
        MonotonicTimestamp.resetForTest()
    }

    @Test
    fun `next advances strictly even when wall clock goes backward`() {
        val t1 = MonotonicTimestamp.next(nowMillis = 10_000L)
        val t2 = MonotonicTimestamp.next(nowMillis = 9_500L)
        val t3 = MonotonicTimestamp.next(nowMillis = 9_500L)

        assertEquals(10_000L, t1)
        assertEquals(10_001L, t2)
        assertEquals(10_002L, t3)
    }

    @Test
    fun `observe advances local clock past ahead remote device within skew bound`() {
        val localNow = 100_000L
        val aheadRemote = localNow + 5 * 60 * 1000L // 5 min ahead

        MonotonicTimestamp.observe(aheadRemote, nowMillis = localNow)
        val nextLocal = MonotonicTimestamp.next(nowMillis = localNow)

        assertTrue(nextLocal > aheadRemote)
        assertEquals(aheadRemote + 1L, nextLocal)
    }

    @Test
    fun `observe ignores absurdly far-future corrupted timestamps`() {
        val localNow = 100_000L
        val corruptedFuture = localNow + 48L * 60L * 60L * 1000L // 48h ahead

        MonotonicTimestamp.observe(corruptedFuture, nowMillis = localNow)
        val nextLocal = MonotonicTimestamp.next(nowMillis = localNow)

        assertEquals(localNow, nextLocal)
    }
}
