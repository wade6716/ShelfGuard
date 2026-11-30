package com.shelfguard.app.vision

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.nio.ByteBuffer

class BarcodeRoiCropperTest {

    @Test
    fun `computeSensorCropRect swaps axes for 90 and 270 degree rotations and aligns even`() {
        val rect0 = BarcodeRoiCropper.computeSensorCropRect(
            imageWidth = 1920,
            imageHeight = 1080,
            rotationDegrees = 0,
            horizontalKeepRatio = 0.94f,
            verticalKeepRatio = 0.52f
        )
        assertEquals(0, rect0.width % 2)
        assertEquals(0, rect0.height % 2)
        assertEquals(0, rect0.left % 2)
        assertEquals(0, rect0.top % 2)
        // Sensor X is horizontal (wider), Sensor Y is vertical (shorter)
        assertEquals(1804, rect0.width)
        assertEquals(560, rect0.height)

        val rect90 = BarcodeRoiCropper.computeSensorCropRect(
            imageWidth = 1920,
            imageHeight = 1080,
            rotationDegrees = 90,
            horizontalKeepRatio = 0.94f,
            verticalKeepRatio = 0.52f
        )
        assertEquals(0, rect90.width % 2)
        assertEquals(0, rect90.height % 2)
        // Rotated 90 deg: sensor X maps to screen vertical (0.52), sensor Y maps to screen horizontal (0.94)
        assertEquals(998, rect90.width)
        assertEquals(1014, rect90.height)

        val rect270 = BarcodeRoiCropper.computeSensorCropRect(
            imageWidth = 1920,
            imageHeight = 1080,
            rotationDegrees = 270,
            horizontalKeepRatio = 0.94f,
            verticalKeepRatio = 0.52f
        )
        assertEquals(rect90, rect270)
    }

    @Test
    fun `copyYPlaneToNv21 copies exact Y region with rowStride padding and leaves source buffer position untouched`() {
        val width = 8
        val height = 6
        val rowStride = 10 // 2 bytes stride padding per row
        val srcBytes = ByteArray(height * rowStride)
        for (r in 0 until height) {
            for (c in 0 until width) {
                srcBytes[r * rowStride + c] = (r * 10 + c).toByte()
            }
        }
        val yBuffer = ByteBuffer.wrap(srcBytes)
        yBuffer.position(3) // Arbitrary initial position to verify non-mutation

        val cropRect = CropRect(left = 2, top = 2, width = 4, height = 4)
        val nv21 = BarcodeRoiCropper.copyYPlaneToNv21(
            yBuffer = yBuffer,
            rowStride = rowStride,
            pixelStride = 1,
            cropRect = cropRect,
            reusableBuffer = null
        )

        assertNotNull(nv21)
        // Source buffer position must remain completely unchanged
        assertEquals(3, yBuffer.position())

        val ySize = 4 * 4
        assertEquals(ySize + ySize / 2, nv21!!.size)

        val expectedY = byteArrayOf(
            22, 23, 24, 25,
            32, 33, 34, 35,
            42, 43, 44, 45,
            52, 53, 54, 55
        )
        assertArrayEquals(expectedY, nv21.copyOfRange(0, ySize))
        for (i in ySize until nv21.size) {
            assertEquals(0x80.toByte(), nv21[i])
        }

        // Verify buffer reuse with new data
        val srcBytes2 = ByteArray(height * rowStride) { 0x5A.toByte() }
        val nv21Reused = BarcodeRoiCropper.copyYPlaneToNv21(
            yBuffer = ByteBuffer.wrap(srcBytes2),
            rowStride = rowStride,
            pixelStride = 1,
            cropRect = cropRect,
            reusableBuffer = nv21
        )
        assertSame(nv21, nv21Reused)
        for (i in 0 until ySize) {
            assertEquals(0x5A.toByte(), nv21Reused!![i])
        }
    }

    @Test
    fun `copyYPlaneToNv21 returns null on unsupported pixelStride or out of bounds`() {
        val buf = ByteBuffer.allocate(64)
        val rect = CropRect(left = 0, top = 0, width = 4, height = 4)
        assertNull(BarcodeRoiCropper.copyYPlaneToNv21(buf, rowStride = 8, pixelStride = 2, cropRect = rect, reusableBuffer = null))
        assertNull(BarcodeRoiCropper.copyYPlaneToNv21(buf, rowStride = 32, pixelStride = 1, cropRect = rect, reusableBuffer = null))
    }
}
