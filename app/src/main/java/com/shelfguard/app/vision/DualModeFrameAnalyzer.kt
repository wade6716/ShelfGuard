package com.shelfguard.app.vision

import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.shelfguard.app.core.util.DateOcrVoter
import com.shelfguard.app.core.util.OcrDateType
import com.shelfguard.app.core.util.ProductionDateParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

enum class ScanMode {
    BARCODE_MODE,
    DATE_OCR_MODE,
    NONE
}

class DualModeFrameAnalyzer(
    private val ocrEngine: OcrEngine,
    private val onBarcodeDetected: (String, Bitmap?) -> Unit,
    private val onDateDetected: (LocalDate, OcrDateType) -> Unit
) : ImageAnalysis.Analyzer {

    private val coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var currentMode: ScanMode = ScanMode.BARCODE_MODE
        set(value) {
            field = value
            dateOcrVoter.reset()
            if (value == ScanMode.BARCODE_MODE) {
                isBarcodeLocked.set(false)
            }
        }

    private val dateOcrVoter = DateOcrVoter(windowSize = 4, requiredVotes = 2)
    private val isProcessingOcr = AtomicBoolean(false)
    private val isProcessingBarcode = AtomicBoolean(false)
    private val isBarcodeLocked = AtomicBoolean(false)
    private var lastBarcodeScannedTime = 0L

    private val barcodeScanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39,
                Barcode.FORMAT_QR_CODE
            )
            .build()
    )

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        when (currentMode) {
            ScanMode.BARCODE_MODE -> analyzeBarcode(imageProxy)
            ScanMode.DATE_OCR_MODE -> analyzeDateOcr(imageProxy)
            ScanMode.NONE -> imageProxy.close()
        }
    }

    @OptIn(ExperimentalGetImage::class)
    private fun analyzeBarcode(imageProxy: ImageProxy) {
        if (isBarcodeLocked.get()) {
            imageProxy.close()
            return
        }

        if (!isProcessingBarcode.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            isProcessingBarcode.set(false)
            imageProxy.close()
            return
        }

        val rotationDegrees = imageProxy.imageInfo.rotationDegrees
        val inputImage = InputImage.fromMediaImage(mediaImage, rotationDegrees)

        barcodeScanner.process(inputImage)
            .addOnSuccessListener { barcodes ->
                val detected = barcodes.firstOrNull()?.rawValue
                val now = System.currentTimeMillis()
                if (!detected.isNullOrBlank() && !isBarcodeLocked.get() && (now - lastBarcodeScannedTime > 800L)) {
                    isBarcodeLocked.set(true)
                    lastBarcodeScannedTime = now
                    currentMode = ScanMode.NONE

                    val frameBitmap = try {
                        val bmp = imageProxy.toBitmap()
                        val maxDim = 800f
                        val origMax = maxOf(bmp.width, bmp.height).toFloat()
                        val scale = if (origMax > maxDim) maxDim / origMax else 1.0f
                        val matrix = Matrix().apply {
                            if (rotationDegrees != 0) postRotate(rotationDegrees.toFloat())
                            if (scale < 1.0f) postScale(scale, scale)
                        }
                        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
                        if (rotated != bmp) {
                            bmp.recycle()
                        }
                        rotated
                    } catch (_: Throwable) {
                        null
                    }
                    mainHandler.post {
                        onBarcodeDetected(detected, frameBitmap)
                    }
                }
            }
            .addOnCompleteListener {
                try {
                    imageProxy.close()
                } catch (_: Throwable) {}
                isProcessingBarcode.set(false)
            }
    }

    private fun analyzeDateOcr(imageProxy: ImageProxy) {
        if (!isProcessingOcr.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }

        val croppedBitmap = RoiBitmapCropper.cropCenterRoi(imageProxy)
        imageProxy.close()

        if (croppedBitmap == null) {
            isProcessingOcr.set(false)
            return
        }

        coroutineScope.launch {
            try {
                val ocrResult = ocrEngine.recognizeText(croppedBitmap)
                val parsed = ProductionDateParser.extractWithConfidence(ocrResult.lines, ocrResult.fullText)
                val confirmed = dateOcrVoter.submitResult(parsed)
                if (confirmed != null) {
                    mainHandler.post {
                        onDateDetected(confirmed.date, confirmed.dateType)
                    }
                }
            } catch (_: Exception) {
                // Ignore transient OCR exception
            } finally {
                croppedBitmap.recycle()
                isProcessingOcr.set(false)
            }
        }
    }

    fun resetVoter() {
        dateOcrVoter.reset()
        isBarcodeLocked.set(false)
    }

    fun close() {
        coroutineScope.cancel()
        try {
            barcodeScanner.close()
        } catch (_: Throwable) {}
    }
}
