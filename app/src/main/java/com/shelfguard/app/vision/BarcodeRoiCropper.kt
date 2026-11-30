package com.shelfguard.app.vision

import android.graphics.ImageFormat
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import java.nio.ByteBuffer
import kotlin.math.min

data class CropRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
)

/**
 * Extracts a centered visible ROI from YUV_420_888 frames into a reusable NV21 buffer
 * (Y luminance plane only + neutral 0x80 chroma), avoiding per-frame allocations and
 * cutting off-preview pixels before ML Kit barcode inference.
 */
class BarcodeRoiCropper(
    private val horizontalKeepRatio: Float = 0.94f,
    private val verticalKeepRatio: Float = 0.52f
) {
    private var nv21Buffer: ByteArray? = null

    @OptIn(ExperimentalGetImage::class)
    fun buildInputImage(imageProxy: ImageProxy): InputImage? {
        val rotationDegrees = imageProxy.imageInfo.rotationDegrees
        if (imageProxy.format == ImageFormat.YUV_420_888 && imageProxy.planes.isNotEmpty()) {
            val yPlane = imageProxy.planes[0]
            val cropRect = computeSensorCropRect(
                imageWidth = imageProxy.width,
                imageHeight = imageProxy.height,
                rotationDegrees = rotationDegrees,
                horizontalKeepRatio = horizontalKeepRatio,
                verticalKeepRatio = verticalKeepRatio
            )
            val buffer = copyYPlaneToNv21(
                yBuffer = yPlane.buffer,
                rowStride = yPlane.rowStride,
                pixelStride = yPlane.pixelStride,
                cropRect = cropRect,
                reusableBuffer = nv21Buffer
            )
            if (buffer != null) {
                nv21Buffer = buffer
                return InputImage.fromByteBuffer(
                    ByteBuffer.wrap(buffer),
                    cropRect.width,
                    cropRect.height,
                    rotationDegrees,
                    InputImage.IMAGE_FORMAT_NV21
                )
            }
        }

        val mediaImage = imageProxy.image ?: return null
        return InputImage.fromMediaImage(mediaImage, rotationDegrees)
    }

    companion object {
        /**
         * Maps screen-oriented horizontal/vertical keep ratios back into sensor coordinates
         * with even-aligned bounds required by NV21/YUV420 layouts.
         */
        fun computeSensorCropRect(
            imageWidth: Int,
            imageHeight: Int,
            rotationDegrees: Int,
            horizontalKeepRatio: Float,
            verticalKeepRatio: Float
        ): CropRect {
            val evenImageW = imageWidth and 1.inv()
            val evenImageH = imageHeight and 1.inv()
            if (evenImageW <= 0 || evenImageH <= 0) {
                return CropRect(0, 0, 0, 0)
            }

            val normRot = ((rotationDegrees % 360) + 360) % 360
            val swapAxes = normRot == 90 || normRot == 270
            val sensorXRatio = (if (swapAxes) verticalKeepRatio else horizontalKeepRatio).coerceIn(0.1f, 1.0f)
            val sensorYRatio = (if (swapAxes) horizontalKeepRatio else verticalKeepRatio).coerceIn(0.1f, 1.0f)

            val minW = min(64, evenImageW)
            val minH = min(64, evenImageH)
            val cropW = ((evenImageW * sensorXRatio).toInt() and 1.inv()).coerceIn(minW, evenImageW)
            val cropH = ((evenImageH * sensorYRatio).toInt() and 1.inv()).coerceIn(minH, evenImageH)

            val left = ((evenImageW - cropW) / 2) and 1.inv()
            val top = ((evenImageH - cropH) / 2) and 1.inv()
            return CropRect(left = left, top = top, width = cropW, height = cropH)
        }

        /**
         * Copies only the cropped Y-plane rows into an NV21 byte array without mutating
         * the source ByteBuffer's position (preserving compatibility with ImageProxy.toBitmap).
         */
        fun copyYPlaneToNv21(
            yBuffer: ByteBuffer,
            rowStride: Int,
            pixelStride: Int,
            cropRect: CropRect,
            reusableBuffer: ByteArray?
        ): ByteArray? {
            if (pixelStride != 1 || cropRect.width <= 0 || cropRect.height <= 0) {
                return null
            }
            if ((cropRect.width and 1) != 0 || (cropRect.height and 1) != 0) {
                return null
            }
            if (rowStride < cropRect.left + cropRect.width) {
                return null
            }

            val dup = yBuffer.duplicate()
            val lastRequiredOffset = (cropRect.top + cropRect.height - 1) * rowStride + cropRect.left + cropRect.width
            if (lastRequiredOffset > dup.limit()) {
                return null
            }

            val ySize = cropRect.width * cropRect.height
            val totalSize = ySize + (ySize / 2)
            val out = if (reusableBuffer != null && reusableBuffer.size == totalSize) {
                reusableBuffer
            } else {
                ByteArray(totalSize).also { arr ->
                    // Neutral chroma (0x80) only needs to be initialized once per buffer allocation.
                    arr.fill(0x80.toByte(), ySize, totalSize)
                }
            }

            for (row in 0 until cropRect.height) {
                dup.position((cropRect.top + row) * rowStride + cropRect.left)
                dup.get(out, row * cropRect.width, cropRect.width)
            }
            return out
        }
    }
}
