package com.shelfguard.app.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class FocusBlurDetectorTest {

    @Test
    fun `scene jump followed by blurry frame triggers fast reset and sweep AF`() {
        val detector = FocusBlurDetector()

        // Initial far-field sharp shelf frame
        assertEquals(
            FocusTriggerDecision.NONE,
            detector.evaluateFrame(FrameFocusMetrics(meanLuma = 120f, edgeSharpness = 32f), nowMs = 1000L)
        )

        // Sudden far->near shift: close item enters frame out-of-focus (sharpness drops below 14)
        assertEquals(
            FocusTriggerDecision.NONE,
            detector.evaluateFrame(FrameFocusMetrics(meanLuma = 95f, edgeSharpness = 7f), nowMs = 1060L)
        )

        // Still blurry 280ms later -> triggers fast reset+sweep (much faster than 1.1s fallback)
        assertEquals(
            FocusTriggerDecision.TRIGGER_RESET_AND_SWEEP,
            detector.evaluateFrame(FrameFocusMetrics(meanLuma = 96f, edgeSharpness = 8f), nowMs = 1350L)
        )
    }

    @Test
    fun `sharp frame after scene jump does not trigger unnecessary focus sweep`() {
        val detector = FocusBlurDetector()

        assertEquals(
            FocusTriggerDecision.NONE,
            detector.evaluateFrame(FrameFocusMetrics(meanLuma = 120f, edgeSharpness = 30f), nowMs = 1000L)
        )
        assertEquals(
            FocusTriggerDecision.NONE,
            detector.evaluateFrame(FrameFocusMetrics(meanLuma = 85f, edgeSharpness = 28f), nowMs = 1050L)
        )
        assertEquals(
            FocusTriggerDecision.NONE,
            detector.evaluateFrame(FrameFocusMetrics(meanLuma = 86f, edgeSharpness = 26f), nowMs = 1400L)
        )
    }

    @Test
    fun `cooldown suppresses rapid consecutive focus hunting`() {
        val detector = FocusBlurDetector(minTriggerIntervalMs = 1500L)

        detector.evaluateFrame(FrameFocusMetrics(100f, 30f), nowMs = 1000L)
        detector.evaluateFrame(FrameFocusMetrics(70f, 6f), nowMs = 1050L)
        assertEquals(
            FocusTriggerDecision.TRIGGER_RESET_AND_SWEEP,
            detector.evaluateFrame(FrameFocusMetrics(70f, 6f), nowMs = 1350L)
        )

        // Within 1500ms cooldown -> NONE
        assertEquals(
            FocusTriggerDecision.NONE,
            detector.evaluateFrame(FrameFocusMetrics(70f, 5f), nowMs = 2400L)
        )
        // After cooldown -> fallback triggers
        assertEquals(
            FocusTriggerDecision.TRIGGER_RESET_AND_SWEEP,
            detector.evaluateFrame(FrameFocusMetrics(70f, 5f), nowMs = 2900L)
        )
    }

    @Test
    fun `sampleYPlaneMetrics distinguishes sharp barcode stripes from uniform blur without mutating position`() {
        val width = 120
        val height = 120

        val uniformBytes = ByteArray(width * height) { 100.toByte() }
        val uniformBuf = ByteBuffer.wrap(uniformBytes)
        uniformBuf.position(7)

        val blurryMetrics = FocusBlurDetector.sampleYPlaneMetrics(
            yBuffer = uniformBuf,
            rowStride = width,
            pixelStride = 1,
            width = width,
            height = height
        )
        assertEquals(7, uniformBuf.position())
        assertNotNull(blurryMetrics)
        assertEquals(0f, blurryMetrics!!.edgeSharpness, 0.01f)

        // High-contrast vertical stripe pattern (simulating crisp barcode bars)
        val stripeBytes = ByteArray(width * height) { idx ->
            val x = idx % width
            if ((x / 4) % 2 == 0) 20.toByte() else 220.toByte()
        }
        val sharpMetrics = FocusBlurDetector.sampleYPlaneMetrics(
            yBuffer = ByteBuffer.wrap(stripeBytes),
            rowStride = width,
            pixelStride = 1,
            width = width,
            height = height
        )
        assertNotNull(sharpMetrics)
        assertTrue("Expected sharp stripe edgeSharpness > 50, got ${sharpMetrics!!.edgeSharpness}", sharpMetrics.edgeSharpness > 50f)
    }
}
