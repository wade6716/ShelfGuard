package com.shelfguard.app.vision

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RoiBitmapCropperTest {

    @Test
    fun `computeYellowBoxMapping matches FILL_CENTER visible box across rotations`() {
        // 1920x1080 landscape sensor rotated 90 deg -> upright 1080x1920
        // PreviewView occupies top 35% of screen -> aspect ~1.45 (wider than 1080/1920=0.5625)
        // So FILL_CENTER visible area in upright frame is 1080 x (1080/1.45 = 745)
        val mapping = RoiBitmapCropper.computeYellowBoxMapping(
            imageWidth = 1920,
            imageHeight = 1080,
            rotationDegrees = 90,
            previewAspectRatio = 1.45f,
            roiWidthFraction = 0.86f,
            roiHeightFraction = 0.52f
        )

        assertTrue(mapping.orientedWidth in 920..940)
        assertTrue(mapping.orientedHeight in 380..400)
        // Crucial: sensorWidth (which maps to upright height) is much tighter than old 40% of 1920 (768)!
        assertEquals(mapping.orientedHeight, mapping.sensorWidth)
        assertEquals(mapping.orientedWidth, mapping.sensorHeight)
        assertTrue(mapping.sensorLeft >= 0)
        assertTrue(mapping.sensorTop >= 0)
        assertTrue(mapping.sensorLeft + mapping.sensorWidth <= 1920)
        assertTrue(mapping.sensorTop + mapping.sensorHeight <= 1080)
    }

    @Test
    fun `computeYellowBoxMapping handles 0 degree orientation cleanly`() {
        val mapping = RoiBitmapCropper.computeYellowBoxMapping(
            imageWidth = 1280,
            imageHeight = 720,
            rotationDegrees = 0,
            previewAspectRatio = 1.5f
        )
        assertEquals(mapping.orientedWidth, mapping.sensorWidth)
        assertEquals(mapping.orientedHeight, mapping.sensorHeight)
        assertTrue(mapping.sensorLeft + mapping.sensorWidth <= 1280)
        assertTrue(mapping.sensorTop + mapping.sensorHeight <= 720)
    }

    @Test
    fun `applyAdaptiveContrast stretches narrow low-contrast histogram and preserves wide contrast`() {
        // Low contrast data in range [90..130] (span = 40)
        val lowContrast = ByteArray(100) { i -> (90 + (i % 41)).toByte() }
        val stretched = RoiBitmapCropper.applyAdaptiveContrast(lowContrast)

        var minVal = 255
        var maxVal = 0
        for (b in stretched) {
            val v = b.toInt() and 0xFF
            if (v < minVal) minVal = v
            if (v > maxVal) maxVal = v
        }
        assertTrue("Expected stretched min <= 20, got $minVal", minVal <= 20)
        assertTrue("Expected stretched max >= 230, got $maxVal", maxVal >= 230)

        // Wide contrast data [10..240] (span = 230 > 150) should be returned untouched
        val highContrast = ByteArray(100) { i -> (10 + (i * 230) / 99).toByte() }
        val untouched = RoiBitmapCropper.applyAdaptiveContrast(highContrast)
        assertSame(highContrast, untouched)
        assertArrayEquals(highContrast, untouched)
    }
}
