package com.example.jobsheetbook.util

import org.junit.Assert.assertEquals
import org.junit.Test

class CostUtilTest {

    @Test
    fun `tracker finalCost takes precedence when greater than zero`() {
        val result = CostUtil.resolveFinalCost(jobFinalCost = 1500, trackerFinalCost = 1200)
        assertEquals(1200, result)
    }

    @Test
    fun `job finalCost is used when tracker finalCost is zero`() {
        val result = CostUtil.resolveFinalCost(jobFinalCost = 1500, trackerFinalCost = 0)
        assertEquals(1500, result)
    }

    @Test
    fun `tracker finalCost is used when job finalCost is zero`() {
        val result = CostUtil.resolveFinalCost(jobFinalCost = 0, trackerFinalCost = 1200)
        assertEquals(1200, result)
    }

    @Test
    fun `tracker finalCost is used when job finalCost is null`() {
        val result = CostUtil.resolveFinalCost(jobFinalCost = null, trackerFinalCost = 800)
        assertEquals(800, result)
    }

    @Test
    fun `returns zero when both costs are zero`() {
        val result = CostUtil.resolveFinalCost(jobFinalCost = 0, trackerFinalCost = 0)
        assertEquals(0, result)
    }

    @Test
    fun `returns zero when both costs are null or negative`() {
        val result = CostUtil.resolveFinalCost(jobFinalCost = -50, trackerFinalCost = null)
        assertEquals(0, result)
    }

    @Test
    fun `manual override uses jobFinalCost even when tracker finalCost is greater than zero`() {
        val result = CostUtil.resolveFinalCost(
            jobFinalCost = 1800,
            trackerFinalCost = 1200,
            isManualOverride = true
        )
        assertEquals(1800, result)
    }

    @Test
    fun `manual override respects zero jobFinalCost even when tracker finalCost is set`() {
        val result = CostUtil.resolveFinalCost(
            jobFinalCost = 0,
            trackerFinalCost = 1200,
            isManualOverride = true
        )
        assertEquals(0, result)
    }

    @Test
    fun `manual override clamps negative jobFinalCost to zero`() {
        val result = CostUtil.resolveFinalCost(
            jobFinalCost = -100,
            trackerFinalCost = 1200,
            isManualOverride = true
        )
        assertEquals(0, result)
    }
}
