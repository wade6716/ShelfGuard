package com.shelfguard.app.vision

import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer
import kotlin.math.min
import kotlin.math.roundToInt

data class OrientedRoiMapping(
    val sensorLeft: Int,
    val sensorTop: Int,
    val sensorWidth: Int,
    val sensorHeight: Int,
    val orientedWidth: Int,
    val orientedHeight: Int
)

object RoiBitmapCropper {

    /**
     * Computes the exact sensor crop rectangle corresponding to the centered yellow OCR box
     * inside a FILL_CENTER PreviewView with aspect ratio [previewAspectRatio].
     */
    fun computeYellowBoxMapping(
        imageWidth: Int,
        imageHeight: Int,
        rotationDegrees: Int,
        previewAspectRatio: Float,
        roiWidthFraction: Float = 0.86f,
        roiHeightFraction: Float = 0.52f
    ): OrientedRoiMapping {
        if (imageWidth <= 0 || imageHeight <= 0) {
            return OrientedRoiMapping(0, 0, 0, 0, 0, 0)
        }

        val normRot = ((rotationDegrees % 360) + 360) % 360
        val swapAxes = normRot == 90 || normRot == 270
        val orientedFrameW = if (swapAxes) imageHeight else imageWidth
        val orientedFrameH = if (swapAxes) imageWidth else imageHeight

        val safeViewAspect = previewAspectRatio.takeIf { it.isFinite() && it > 0.2f && it < 5.0f } ?: 1.45f
        val frameAspect = orientedFrameW.toFloat() / orientedFrameH.toFloat()

        // Account for PreviewView.ScaleType.FILL_CENTER cropping of the camera frame.
        val visibleW: Float
        val visibleH: Float
        if (safeViewAspect > frameAspect) {
            visibleW = orientedFrameW.toFloat()
            visibleH = (orientedFrameW / safeViewAspect).coerceAtMost(orientedFrameH.toFloat())
        } else {
            visibleH = orientedFrameH.toFloat()
            visibleW = (orientedFrameH * safeViewAspect).coerceAtMost(orientedFrameW.toFloat())
        }

        val minOrientedW = min(120, orientedFrameW)
        val minOrientedH = min(64, orientedFrameH)
        val targetOrientedW = (visibleW * roiWidthFraction).roundToInt().coerceIn(minOrientedW, orientedFrameW)
        val targetOrientedH = (visibleH * roiHeightFraction).roundToInt().coerceIn(minOrientedH, orientedFrameH)

        val sensorW = if (swapAxes) targetOrientedH else targetOrientedW
        val sensorH = if (swapAxes) targetOrientedW else targetOrientedH
        val sensorLeft = ((imageWidth - sensorW) / 2).coerceIn(0, (imageWidth - sensorW).coerceAtLeast(0))
        val sensorTop = ((imageHeight - sensorH) / 2).coerceIn(0, (imageHeight - sensorH).coerceAtLeast(0))

        return OrientedRoiMapping(
            sensorLeft = sensorLeft,
            sensorTop = sensorTop,
            sensorWidth = sensorW,
            sensorHeight = sensorH,
            orientedWidth = targetOrientedW,
            orientedHeight = targetOrientedH
        )
    }

    /**
     * Gently stretches luma histogram (p5..p95 to 12..245) only when dynamic range is narrow
     * (e.g. dim packaging or faint dot-matrix ink), leaving normal/high-contrast labels untouched
     * so bright highlights are not blown out.
     */
    fun applyAdaptiveContrast(luma: ByteArray): ByteArray {
        if (luma.isEmpty()) return luma

        val histogram = IntArray(256)
        for (b in luma) {
            histogram[b.toInt() and 0xFF]++
        }

        val total = luma.size
        val lowTarget = (total * 0.05).toInt()
        val highTarget = (total * 0.95).toInt()

        var acc = 0
        var p5 = 0
        var p95 = 255
        var foundLow = false
        for (i in 0..255) {
            acc += histogram[i]
            if (!foundLow && acc >= lowTarget) {
                p5 = i
                foundLow = true
            }
            if (acc >= highTarget) {
                p95 = i
                break
            }
        }

        val span = p95 - p5
        if (span !in 15..150) {
            return luma
        }

        val lut = ByteArray(256)
        val outSpan = 233f // 245 - 12
        for (i in 0..255) {
            val mapped = (12f + ((i - p5) * outSpan / span)).roundToInt().coerceIn(0, 255)
            lut[i] = mapped.toByte()
        }

        val out = ByteArray(luma.size)
        for (i in luma.indices) {
            out[i] = lut[luma[i].toInt() and 0xFF]
        }
        return out
    }

    /**
     * Directly extracts, rotates, and downscales the yellow-box ROI from the Y luminance plane
     * without allocating or rotating a full 1080p RGB Bitmap.
     */
    fun cropCenterRoi(
        imageProxy: ImageProxy,
        previewAspectRatio: Float = 1.45f,
        maxOutputWidth: Int = 640
    ): Bitmap? {
        val rotationDegrees = imageProxy.imageInfo.rotationDegrees
        val mapping = computeYellowBoxMapping(
            imageWidth = imageProxy.width,
            imageHeight = imageProxy.height,
            rotationDegrees = rotationDegrees,
            previewAspectRatio = previewAspectRatio
        )
        if (mapping.orientedWidth <= 0 || mapping.orientedHeight <= 0) {
            return null
        }

        if (imageProxy.format == ImageFormat.YUV_420_888 && imageProxy.planes.isNotEmpty()) {
            val yPlane = imageProxy.planes[0]
            if (yPlane.pixelStride == 1) {
                val fastBitmap = cropFromYPlane(
                    yBuffer = yPlane.buffer,
                    rowStride = yPlane.rowStride,
                    imageWidth = imageProxy.width,
                    imageHeight = imageProxy.height,
                    rotationDegrees = rotationDegrees,
                    mapping = mapping,
                    maxOutputWidth = maxOutputWidth
                )
                if (fastBitmap != null) {
                    return fastBitmap
                }
            }
        }

        return cropFallbackBitmap(imageProxy, rotationDegrees, mapping, maxOutputWidth)
    }

    private fun cropFromYPlane(
        yBuffer: ByteBuffer,
        rowStride: Int,
        imageWidth: Int,
        imageHeight: Int,
        rotationDegrees: Int,
        mapping: OrientedRoiMapping,
        maxOutputWidth: Int
    ): Bitmap? {
        if (mapping.sensorLeft + mapping.sensorWidth > imageWidth ||
            mapping.sensorTop + mapping.sensorHeight > imageHeight
        ) {
            return null
        }

        val dup = yBuffer.duplicate()
        val maxRequiredIndex =
            (mapping.sensorTop + mapping.sensorHeight - 1) * rowStride +
                mapping.sensorLeft + mapping.sensorWidth - 1
        if (maxRequiredIndex < 0 || maxRequiredIndex >= dup.limit()) {
            return null
        }

        val scale = if (mapping.orientedWidth > maxOutputWidth) {
            maxOutputWidth.toFloat() / mapping.orientedWidth.toFloat()
        } else {
            1.0f
        }
        val outW = (mapping.orientedWidth * scale).roundToInt().coerceAtLeast(32)
        val outH = (mapping.orientedHeight * scale).roundToInt().coerceAtLeast(32)

        val rxLut = IntArray(outW) { ox ->
            ((ox.toLong() * mapping.orientedWidth) / outW).toInt().coerceIn(0, mapping.orientedWidth - 1)
        }
        val ryLut = IntArray(outH) { oy ->
            ((oy.toLong() * mapping.orientedHeight) / outH).toInt().coerceIn(0, mapping.orientedHeight - 1)
        }

        val normRot = ((rotationDegrees % 360) + 360) % 360
        val luma = ByteArray(outW * outH)
        var dstIdx = 0

        when (normRot) {
            0 -> {
                for (oy in 0 until outH) {
                    val sy = mapping.sensorTop + ryLut[oy]
                    val rowBase = sy * rowStride + mapping.sensorLeft
                    for (ox in 0 until outW) {
                        luma[dstIdx++] = dup.get(rowBase + rxLut[ox])
                    }
                }
            }
            90 -> {
                val maxRx = mapping.sensorHeight - 1
                for (oy in 0 until outH) {
                    val sx = mapping.sensorLeft + ryLut[oy]
                    for (ox in 0 until outW) {
                        val sy = mapping.sensorTop + (maxRx - rxLut[ox])
                        luma[dstIdx++] = dup.get(sy * rowStride + sx)
                    }
                }
            }
            180 -> {
                val maxRx = mapping.sensorWidth - 1
                val maxRy = mapping.sensorHeight - 1
                for (oy in 0 until outH) {
                    val sy = mapping.sensorTop + (maxRy - ryLut[oy])
                    val rowBase = sy * rowStride + mapping.sensorLeft
                    for (ox in 0 until outW) {
                        luma[dstIdx++] = dup.get(rowBase + (maxRx - rxLut[ox]))
                    }
                }
            }
            270 -> {
                val maxRy = mapping.sensorWidth - 1
                for (oy in 0 until outH) {
                    val sx = mapping.sensorLeft + (maxRy - ryLut[oy])
                    for (ox in 0 until outW) {
                        val sy = mapping.sensorTop + rxLut[ox]
                        luma[dstIdx++] = dup.get(sy * rowStride + sx)
                    }
                }
            }
            else -> return null
        }

        val enhanced = applyAdaptiveContrast(luma)
        val pixels = IntArray(outW * outH)
        for (i in enhanced.indices) {
            val v = enhanced[i].toInt() and 0xFF
            pixels[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return Bitmap.createBitmap(pixels, outW, outH, Bitmap.Config.ARGB_8888)
    }

    private fun cropFallbackBitmap(
        imageProxy: ImageProxy,
        rotationDegrees: Int,
        mapping: OrientedRoiMapping,
        maxOutputWidth: Int
    ): Bitmap? {
        val originalBitmap = try {
            imageProxy.toBitmap()
        } catch (_: Exception) {
            return null
        }

        val croppedSensor = try {
            Bitmap.createBitmap(
                originalBitmap,
                mapping.sensorLeft,
                mapping.sensorTop,
                mapping.sensorWidth,
                mapping.sensorHeight
            )
        } catch (_: Throwable) {
            originalBitmap.recycle()
            return null
        }
        if (croppedSensor != originalBitmap) {
            originalBitmap.recycle()
        }

        val scale = if (mapping.orientedWidth > maxOutputWidth) {
            maxOutputWidth.toFloat() / mapping.orientedWidth.toFloat()
        } else {
            1.0f
        }
        if (rotationDegrees == 0 && scale >= 1.0f) {
            return croppedSensor
        }

        val matrix = Matrix().apply {
            if (rotationDegrees != 0) postRotate(rotationDegrees.toFloat())
            if (scale < 1.0f) postScale(scale, scale)
        }
        val transformed = Bitmap.createBitmap(
            croppedSensor,
            0,
            0,
            croppedSensor.width,
            croppedSensor.height,
            matrix,
            true
        )
        if (transformed != croppedSensor) {
            croppedSensor.recycle()
        }
        return transformed
    }
}
