package com.example.jobsheetbook.util

object CostUtil {
    /**
     * Resolves the effective final cost with tracker taking precedence:
     * Tracker's finalCost when > 0 (authoritative source), else job's finalCost when > 0, else 0.
     */
    fun resolveFinalCost(jobFinalCost: Int?, trackerFinalCost: Int?): Int {
        return when {
            trackerFinalCost != null && trackerFinalCost > 0 -> trackerFinalCost
            jobFinalCost != null && jobFinalCost > 0 -> jobFinalCost
            else -> 0
        }
    }
}
