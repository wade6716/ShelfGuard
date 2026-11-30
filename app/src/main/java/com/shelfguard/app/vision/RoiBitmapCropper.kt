package com.shelfguard.app.vision

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import androidx.camera.core.ImageProxy

object RoiBitmapCropper {

    /**
     * Converts CameraX ImageProxy to an oriented and cropped Bitmap focused on an expanded scanning zone:
     * - width: 80% of frame (horizontal center)
     * - height: 40% of frame (vertical center)
     * Applies lightweight contrast enhancement for dot-matrix inkjet readability.
     */
    fun cropCenterRoi(imageProxy: ImageProxy): Bitmap? {
        val originalBitmap = try {
            imageProxy.toBitmap()
        } catch (e: Exception) {
            return null
        }

        val rotationDegrees = imageProxy.imageInfo.rotationDegrees
        val orientedBitmap = if (rotationDegrees != 0) {
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            val rotated = Bitmap.createBitmap(
                originalBitmap,
                0,
                0,
                originalBitmap.width,
                originalBitmap.height,
                matrix,
                true
            )
            if (rotated != originalBitmap) {
                originalBitmap.recycle()
            }
            rotated
        } else {
            originalBitmap
        }

        val width = orientedBitmap.width
        val height = orientedBitmap.height

        // Generous, robust ROI: 80% width, 40% height centered
        val cropLeft = (width * 0.10f).toInt().coerceAtLeast(0)
        val cropTop = (height * 0.30f).toInt().coerceAtLeast(0)
        val cropWidth = (width * 0.80f).toInt().coerceAtMost(width - cropLeft)
        val cropHeight = (height * 0.40f).toInt().coerceAtMost(height - cropTop)

        if (cropWidth <= 0 || cropHeight <= 0) {
            return orientedBitmap
        }

        val cropped = Bitmap.createBitmap(orientedBitmap, cropLeft, cropTop, cropWidth, cropHeight)
        if (cropped != orientedBitmap) {
            orientedBitmap.recycle()
        }

        // Contrast enhancement to improve dot-matrix inkjet edge definition
        return enhanceContrast(cropped)
    }

    private fun enhanceContrast(src: Bitmap): Bitmap {
        val enhanced = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(enhanced)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Increase contrast by 1.35x and slightly brighten for dark packaging
        val contrast = 1.35f
        val brightness = 10f
        val cm = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, brightness,
                0f, contrast, 0f, 0f, brightness,
                0f, 0f, contrast, 0f, brightness,
                0f, 0f, 0f, 1f, 0f
            )
        )
        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(src, 0f, 0f, paint)
        src.recycle()
        return enhanced
    }
}
