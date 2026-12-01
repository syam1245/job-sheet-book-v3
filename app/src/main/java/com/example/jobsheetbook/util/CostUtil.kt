package com.example.jobsheetbook.util

object CostUtil {
    /**
     * Resolves the effective final cost for a job.
     *
     * When [isManualOverride] is true, [jobFinalCost] is authoritative (including 0) and
     * bypasses any linked TechMech tracker cost.
     * Otherwise, the tracker's finalCost takes precedence when > 0, falling back to
     * [jobFinalCost] when > 0, else 0.
     */
    fun resolveFinalCost(
        jobFinalCost: Int?,
        trackerFinalCost: Int?,
        isManualOverride: Boolean = false
    ): Int {
        if (isManualOverride) {
            return (jobFinalCost ?: 0).coerceAtLeast(0)
        }
        return when {
            trackerFinalCost != null && trackerFinalCost > 0 -> trackerFinalCost
            jobFinalCost != null && jobFinalCost > 0 -> jobFinalCost
            else -> 0
        }
    }
}
