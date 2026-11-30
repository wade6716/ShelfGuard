package com.shelfguard.app.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CameraScanConfigTest {

    @Test
    fun `selectOptimalScanFpsRange skips fixed 30fps and prefers dynamic high-floor ranges`() {
        val ranges = listOf(
            7 to 30,
            15 to 30,
            24 to 30,
            30 to 30,
            15 to 60
        )
        assertEquals(24 to 30, CameraScanConfig.selectOptimalScanFpsRange(ranges))
    }

    @Test
    fun `selectOptimalScanFpsRange falls back to dynamic 12-plus floor within 25-30fps`() {
        val ranges = listOf(
            10 to 30,
            15 to 28,
            28 to 28
        )
        assertEquals(15 to 28, CameraScanConfig.selectOptimalScanFpsRange(ranges))
    }

    @Test
    fun `selectOptimalScanFpsRange returns null when only fixed or very low floor ranges exist`() {
        val ranges = listOf(
            7 to 30,
            30 to 30
        )
        assertNull(CameraScanConfig.selectOptimalScanFpsRange(ranges))
    }

    @Test
    fun `computeRecommendedMinDistanceCm converts diopters and clamps sensibly`() {
        assertEquals(15, CameraScanConfig.computeRecommendedMinDistanceCm(0f))
        assertEquals(15, CameraScanConfig.computeRecommendedMinDistanceCm(Float.NaN))
        // 10 diopters = 10cm physical min -> +3cm margin = 13cm
        assertEquals(13, CameraScanConfig.computeRecommendedMinDistanceCm(10.0f))
        // 20 diopters = 5cm physical min -> +3cm = 8cm -> clamped to 10cm
        assertEquals(10, CameraScanConfig.computeRecommendedMinDistanceCm(20.0f))
        // 3 diopters = 34cm physical min -> clamped to 25cm
        assertEquals(25, CameraScanConfig.computeRecommendedMinDistanceCm(3.0f))
    }
}
