package com.shelfguard.app.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CameraScanConfigTest {

    @Test
    fun `selectOptimalScanFpsRange prefers high-floor 30fps over wide low-floor ranges`() {
        val ranges = listOf(
            7 to 30,
            15 to 30,
            24 to 30,
            30 to 30,
            15 to 60
        )
        assertEquals(30 to 30, CameraScanConfig.selectOptimalScanFpsRange(ranges))
    }

    @Test
    fun `selectOptimalScanFpsRange falls back to 20-plus floor within 25-30fps`() {
        val ranges = listOf(
            12 to 30,
            20 to 28,
            15 to 30
        )
        assertEquals(20 to 28, CameraScanConfig.selectOptimalScanFpsRange(ranges))
    }

    @Test
    fun `selectOptimalScanFpsRange returns null when only low-floor ranges exist`() {
        val ranges = listOf(
            7 to 30,
            15 to 30
        )
        assertNull(CameraScanConfig.selectOptimalScanFpsRange(ranges))
    }
}
