package com.example.jobsheetbook.util

object CostUtil {
    /**
     * Resolves the effective final cost for a job with precedence:
     * Job's finalCost when > 0, else tracker's finalCost when > 0, else 0.
     */
    fun resolveFinalCost(jobFinalCost: Int?, trackerFinalCost: Int?): Int {
        return when {
            jobFinalCost != null && jobFinalCost > 0 -> jobFinalCost
            trackerFinalCost != null && trackerFinalCost > 0 -> trackerFinalCost
            else -> 0
        }
    }
}
