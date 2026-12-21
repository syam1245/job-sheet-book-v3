package com.example.jobsheetbook.data.sync

import java.util.concurrent.atomic.AtomicLong

/**
 * Lock-free monotonic logical timestamp generator (hybrid wall-clock + Lamport counter).
 *
 * Ensures every subsequent local write after observing a remote timestamp produces a strictly
 * greater timestamp even if the device's wall clock lags behind another device's clock,
 * preventing silent LWW drops across skewed clocks without altering Firestore document schemas.
 */
object MonotonicTimestamp {
    private const val MAX_FUTURE_SKEW_MS = 24L * 60L * 60L * 1000L // Ignore absurd >24h future clocks
    private val lastTimestamp = AtomicLong(0L)

    /**
     * Advances the local logical clock using a remote document timestamp.
     * Guards against absurdly far-future corrupted timestamps (>24h ahead of local wall clock).
     */
    fun observe(remoteTimestamp: Long, nowMillis: Long = System.currentTimeMillis()) {
        if (remoteTimestamp <= 0L) return
        if (remoteTimestamp > nowMillis + MAX_FUTURE_SKEW_MS) return
        while (true) {
            val current = lastTimestamp.get()
            if (remoteTimestamp <= current) return
            if (lastTimestamp.compareAndSet(current, remoteTimestamp)) return
        }
    }

    /**
     * Returns a strictly increasing timestamp >= [nowMillis] and > every observed timestamp.
     */
    fun next(nowMillis: Long = System.currentTimeMillis()): Long {
        while (true) {
            val current = lastTimestamp.get()
            val candidate = if (nowMillis > current) nowMillis else current + 1L
            if (lastTimestamp.compareAndSet(current, candidate)) return candidate
        }
    }

    /** Resets internal state (for unit tests). */
    internal fun resetForTest() {
        lastTimestamp.set(0L)
    }
}
