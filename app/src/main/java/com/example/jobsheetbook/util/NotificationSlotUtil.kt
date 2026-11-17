package com.example.jobsheetbook.util

object NotificationSlotUtil {

    const val GRACE_MINUTES = 150

    /**
     * Determines whether a daily notification slot is due to fire.
     *
     * A slot is due only if:
     * 1. It has not already fired on [currentDate] ([lastFiredDate] != [currentDate]).
     * 2. The current time on [currentDate] is at or after the slot time ([slotHour]:[slotMinute]).
     * 3. The current time on [currentDate] is strictly before [slotHour]:[slotMinute] + [graceMinutes].
     *
     * If the window extends past the end of the day, the window is bounded to the same day
     * (strictly before 24:00 = 1440 minutes).
     *
     * Outside that window, it is not due and must not be marked as fired.
     *
     * @param currentHour 0..23
     * @param currentMinute 0..59
     * @param slotHour 0..23
     * @param slotMinute 0..59
     * @param currentDate Formatted date string for today (e.g. "20261117")
     * @param lastFiredDate Formatted date string when the slot last fired, or null/empty if never
     * @param graceMinutes Window duration in minutes (defaults to [GRACE_MINUTES] = 150)
     * @return true if the notification is due to fire now
     */
    fun isSlotDue(
        currentHour: Int,
        currentMinute: Int,
        slotHour: Int,
        slotMinute: Int,
        currentDate: String,
        lastFiredDate: String?,
        graceMinutes: Int = GRACE_MINUTES
    ): Boolean {
        // If already fired today, not due
        if (!lastFiredDate.isNullOrEmpty() && lastFiredDate == currentDate) {
            return false
        }
        val currentTotalMinutes = currentHour * 60 + currentMinute
        val slotStartMinutes = slotHour * 60 + slotMinute
        val slotEndMinutes = (slotStartMinutes + graceMinutes).coerceAtMost(24 * 60)

        return currentTotalMinutes in slotStartMinutes until slotEndMinutes
    }
}
