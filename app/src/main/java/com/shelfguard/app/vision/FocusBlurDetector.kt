package com.shelfguard.app.vision

import java.nio.ByteBuffer
import kotlin.math.abs

enum class FocusTriggerDecision {
    NONE,
    TRIGGER_SOFT,
    TRIGGER_RESET_AND_SWEEP
}

data class FrameFocusMetrics(
    val meanLuma: Float,
    val edgeSharpness: Float
)

/**
 * Lightweight Y-plane center sharpness & scene-change detector.
 * Detects far-to-near subject transitions that leave the camera stuck out of focus
 * and requests a reset+sweep AF within ~300ms instead of waiting passively.
 */
class FocusBlurDetector(
    private val blurSharpnessThreshold: Float = 14f,
    private val sceneChangeLumaDelta: Float = 12f,
    private val sceneChangeSharpnessDelta: Float = 10f,
    private val postChangeDelayMs: Long = 280L,
    private val idleFallbackDelayMs: Long = 1100L,
    private val minTriggerIntervalMs: Long = 1500L
) {
    private var scanStartMs: Long = 0L
    private var sceneChangedAtMs: Long = 0L
    private var lastTriggerMs: Long = 0L
    private var prevMetrics: FrameFocusMetrics? = null

    @Synchronized
    fun evaluateFrame(
        metrics: FrameFocusMetrics?,
        nowMs: Long = System.currentTimeMillis()
    ): FocusTriggerDecision {
        if (scanStartMs == 0L) {
            scanStartMs = nowMs
            prevMetrics = metrics
            return FocusTriggerDecision.NONE
        }

        val previous = prevMetrics
        if (metrics != null && previous != null) {
            val lumaJump = abs(metrics.meanLuma - previous.meanLuma)
            val sharpnessJump = abs(metrics.edgeSharpness - previous.edgeSharpness)
            if (lumaJump >= sceneChangeLumaDelta || sharpnessJump >= sceneChangeSharpnessDelta) {
                sceneChangedAtMs = nowMs
            }
        }
        prevMetrics = metrics

        if (lastTriggerMs > 0L && (nowMs - lastTriggerMs) < minTriggerIntervalMs) {
            return FocusTriggerDecision.NONE
        }

        // Fast path: scene recently shifted (e.g. far shelf -> close item) and center stays blurry.
        if (metrics != null &&
            sceneChangedAtMs > 0L &&
            (nowMs - sceneChangedAtMs) >= postChangeDelayMs &&
            metrics.edgeSharpness < blurSharpnessThreshold
        ) {
            lastTriggerMs = nowMs
            sceneChangedAtMs = 0L
            return FocusTriggerDecision.TRIGGER_RESET_AND_SWEEP
        }

        // Fallback path: steady failure to decode after idleFallbackDelayMs.
        if ((nowMs - scanStartMs) >= idleFallbackDelayMs) {
            lastTriggerMs = nowMs
            return if (metrics != null && metrics.edgeSharpness < blurSharpnessThreshold + 4f) {
                FocusTriggerDecision.TRIGGER_RESET_AND_SWEEP
            } else {
                FocusTriggerDecision.TRIGGER_SOFT
            }
        }

        return FocusTriggerDecision.NONE
    }

    @Synchronized
    fun noteManualFocus(nowMs: Long = System.currentTimeMillis()) {
        lastTriggerMs = nowMs
        sceneChangedAtMs = 0L
    }

    @Synchronized
    fun reset() {
        scanStartMs = 0L
        sceneChangedAtMs = 0L
        prevMetrics = null
    }

    companion object {
        /**
         * Samples a centered 40% x 40% grid from a Y-plane ByteBuffer without mutating its position.
         */
        fun sampleYPlaneMetrics(
            yBuffer: ByteBuffer,
            rowStride: Int,
            pixelStride: Int,
            width: Int,
            height: Int
        ): FrameFocusMetrics? {
            if (pixelStride != 1 || width < 32 || height < 32) {
                return null
            }

            val left = (width * 3) / 10
            val right = (width * 7) / 10
            val top = (height * 3) / 10
            val bottom = (height * 7) / 10
            val step = maxOf(4, minOf(width, height) / 48)

            if (right + step >= width || bottom + step >= height || rowStride < width) {
                return null
            }

            val dup = yBuffer.duplicate()
            val maxRequiredIndex = (bottom + step) * rowStride + right + step
            if (maxRequiredIndex >= dup.limit()) {
                return null
            }

            var lumaSum = 0L
            var gradSum = 0L
            var count = 0

            var y = top
            while (y <= bottom) {
                val rowBase = y * rowStride
                val nextRowBase = (y + step) * rowStride
                var x = left
                while (x <= right) {
                    val center = dup.get(rowBase + x).toInt() and 0xFF
                    val rightPx = dup.get(rowBase + x + step).toInt() and 0xFF
                    val bottomPx = dup.get(nextRowBase + x).toInt() and 0xFF
                    lumaSum += center
                    gradSum += abs(rightPx - center) + abs(bottomPx - center)
                    count++
                    x += step
                }
                y += step
            }

            if (count == 0) return null
            return FrameFocusMetrics(
                meanLuma = lumaSum.toFloat() / count,
                edgeSharpness = gradSum.toFloat() / count
            )
        }
    }
}
