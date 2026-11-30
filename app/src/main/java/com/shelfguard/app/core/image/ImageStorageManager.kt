package com.shelfguard.app.core.image

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class ImageStorageStats(
    val imageCount: Int,
    val totalSizeBytes: Long
) {
    val formattedSize: String
        get() = when {
            totalSizeBytes < 1024 -> "$totalSizeBytes B"
            totalSizeBytes < 1024 * 1024 -> String.format("%.1f KB", totalSizeBytes / 1024f)
            else -> String.format("%.1f MB", totalSizeBytes / (1024f * 1024f))
        }
}

@Singleton
class ImageStorageManager @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private val imageDir: File
        get() = File(context.filesDir, "product_images").apply {
            if (!exists()) mkdirs()
        }

    fun hasImage(relativePath: String?): Boolean {
        if (relativePath.isNullOrBlank()) return false
        val file = File(context.filesDir, relativePath)
        return file.exists() && file.length() > 0
    }

    /**
     * Resizes the bitmap to max dimension 800px, compresses it as lossy WebP (quality 75),
     * and saves it to local app-private storage.
     * @return The relative storage path e.g. "product_images/{barcode}.webp"
     */
    fun saveProductImage(barcode: String, bitmap: Bitmap): String {
        val destFile = File(imageDir, "${barcode}.webp")
        val existedBefore = destFile.exists() && destFile.length() > 0

        val maxDimension = 800
        val width = bitmap.width
        val height = bitmap.height

        val scaledBitmap = if (width > maxDimension || height > maxDimension) {
            val ratio = minOf(maxDimension.toFloat() / width, maxDimension.toFloat() / height)
            val targetW = (width * ratio).toInt().coerceAtLeast(1)
            val targetH = (height * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        } else {
            bitmap
        }

        FileOutputStream(destFile).use { out ->
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            scaledBitmap.compress(format, 75, out)
            out.flush()
        }

        if (scaledBitmap != bitmap) {
            scaledBitmap.recycle()
        }

        if (existedBefore) {
            try {
                coil.Coil.imageLoader(context).memoryCache?.clear()
            } catch (_: Throwable) {}
        }

        return "product_images/${destFile.name}"
    }

    /**
     * Resolves the actual File on disk from relative or absolute path.
     */
    fun getProductImageFile(path: String?): File? {
        if (path.isNullOrBlank()) return null

        val file = if (path.startsWith("/")) {
            File(path)
        } else {
            File(context.filesDir, path)
        }

        return if (file.exists() && file.length() > 0) file else null
    }

    /**
     * Calculates total count and size of saved product images.
     */
    fun getStorageStatistics(): ImageStorageStats {
        val files = imageDir.listFiles() ?: emptyArray()
        var totalBytes = 0L
        var count = 0
        for (f in files) {
            if (f.isFile && f.length() > 0) {
                count++
                totalBytes += f.length()
            }
        }
        return ImageStorageStats(imageCount = count, totalSizeBytes = totalBytes)
    }

    /**
     * Returns all image files currently stored in local product_images directory.
     */
    fun getAllImageFiles(): List<File> {
        return imageDir.listFiles()?.filter { it.isFile && it.length() > 0 } ?: emptyList()
    }

    /**
     * Deletes an image file for a given barcode if it exists.
     */
    fun deleteProductImage(barcode: String): Boolean {
        val file = File(imageDir, "${barcode}.webp")
        return if (file.exists()) file.delete() else false
    }
}
