package com.shelfguard.app.vision

import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.shelfguard.app.core.util.DateOcrVoter
import com.shelfguard.app.core.util.DateParseResult
import com.shelfguard.app.core.util.ProductionDateParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

enum class ScanMode {
    BARCODE_MODE,
    DATE_OCR_MODE,
    NONE
}

class DualModeFrameAnalyzer(
    private val ocrEngine: OcrEngine,
    private val barcodeScannerManager: BarcodeScannerManager,
    private val analyzerExecutor: Executor,
    private val onBarcodeDetected: (String) -> Unit,
    private val onBarcodeFrameCaptured: (String, Bitmap) -> Unit,
    private val onDateDetected: (DateParseResult, Bitmap?) -> Unit,
    private val onBarcodeFocusAssistRequested: () -> Unit = {},
    private val onDateFocusAssistRequested: () -> Unit = {}
) : ImageAnalysis.Analyzer {

    private val coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var previewAspectRatio: Float = 1.45f

    @Volatile
    var currentMode: ScanMode = ScanMode.BARCODE_MODE
        set(value) {
            field = value
            dateOcrVoter.reset()
            barcodeScanStartTimeMs = 0L
            ocrScanStartTimeMs = 0L
            if (value == ScanMode.BARCODE_MODE) {
                barcodeScanGate.unlock()
            }
        }

    private val dateOcrVoter = DateOcrVoter(
        windowSize = 5,
        requiredVotes = 2,
        allowHighConfidenceBypass = false
    )
    private val isProcessingOcr = AtomicBoolean(false)
    private val isProcessingBarcode = AtomicBoolean(false)
    private val isClosed = AtomicBoolean(false)
    private val barcodeScanGate = BarcodeScanGate(sameBarcodeCooldownMs = 500L)
    private val barcodeRoiCropper = BarcodeRoiCropper(
        horizontalKeepRatio = 0.94f,
        verticalKeepRatio = 0.52f
    )

    @Volatile
    private var barcodeScanStartTimeMs: Long = 0L

    @Volatile
    private var lastFocusAssistTimeMs: Long = 0L

    @Volatile
    private var ocrScanStartTimeMs: Long = 0L

    @Volatile
    private var lastOcrFocusAssistTimeMs: Long = 0L

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        if (isClosed.get()) {
            try {
                imageProxy.close()
            } catch (_: Throwable) {
            }
            return
        }
        when (currentMode) {
            ScanMode.BARCODE_MODE -> analyzeBarcode(imageProxy)
            ScanMode.DATE_OCR_MODE -> analyzeDateOcr(imageProxy)
            ScanMode.NONE -> imageProxy.close()
        }
    }

    @OptIn(ExperimentalGetImage::class)
    private fun analyzeBarcode(imageProxy: ImageProxy) {
        if (barcodeScanGate.isLocked()) {
            imageProxy.close()
            return
        }

        if (!isProcessingBarcode.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }

        val inputImage = barcodeRoiCropper.buildInputImage(imageProxy)
        if (inputImage == null) {
            isProcessingBarcode.set(false)
            imageProxy.close()
            return
        }

        val rotationDegrees = imageProxy.imageInfo.rotationDegrees

        barcodeScannerManager.scanner.process(inputImage)
            .addOnCompleteListener(analyzerExecutor) { task ->
                try {
                    if (isClosed.get()) {
                        return@addOnCompleteListener
                    }
                    val detected = if (task.isSuccessful) {
                        task.result?.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                    } else {
                        null
                    }
                    val now = System.currentTimeMillis()
                    val accepted = barcodeScanGate.tryAcquire(detected, now)
                    if (accepted != null) {
                        currentMode = ScanMode.NONE
                        barcodeScanStartTimeMs = 0L
                        // Emit barcode immediately before bitmap conversion so beep & DB lookup start at 0ms.
                        mainHandler.post {
                            if (!isClosed.get()) {
                                onBarcodeDetected(accepted)
                            }
                        }

                        val frameBitmap = captureScaledFrameBitmap(imageProxy, rotationDegrees)
                        if (frameBitmap != null) {
                            if (!isClosed.get()) {
                                onBarcodeFrameCaptured(accepted, frameBitmap)
                            } else if (!frameBitmap.isRecycled) {
                                frameBitmap.recycle()
                            }
                        }
                    } else if (currentMode == ScanMode.BARCODE_MODE && !barcodeScanGate.isLocked()) {
                        if (barcodeScanStartTimeMs == 0L) {
                            barcodeScanStartTimeMs = now
                        } else if (now - barcodeScanStartTimeMs >= 1200L && now - lastFocusAssistTimeMs >= 2000L) {
                            lastFocusAssistTimeMs = now
                            mainHandler.post {
                                if (!isClosed.get()) {
                                    onBarcodeFocusAssistRequested()
                                }
                            }
                        }
                    }
                } finally {
                    try {
                        imageProxy.close()
                    } catch (_: Throwable) {
                    }
                    isProcessingBarcode.set(false)
                }
            }
    }

    private fun captureScaledFrameBitmap(imageProxy: ImageProxy, rotationDegrees: Int): Bitmap? {
        return try {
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
    }

    private fun analyzeDateOcr(imageProxy: ImageProxy) {
        if (!isProcessingOcr.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }

        val croppedBitmap = RoiBitmapCropper.cropCenterRoi(
            imageProxy = imageProxy,
            previewAspectRatio = previewAspectRatio
        )
        imageProxy.close()

        if (croppedBitmap == null) {
            isProcessingOcr.set(false)
            return
        }

        coroutineScope.launch {
            var transferredBitmap = false
            try {
                if (isClosed.get() || currentMode != ScanMode.DATE_OCR_MODE) {
                    return@launch
                }
                val ocrResult = ocrEngine.recognizeText(croppedBitmap)
                if (isClosed.get() || currentMode != ScanMode.DATE_OCR_MODE) {
                    return@launch
                }
                val parsed = ProductionDateParser.extractWithConfidence(ocrResult.lines, ocrResult.fullText)
                val confirmed = dateOcrVoter.submitResult(parsed)
                val now = System.currentTimeMillis()
                if (confirmed != null) {
                    // Pause OCR immediately and transfer ROI preview bitmap for manual confirmation.
                    currentMode = ScanMode.NONE
                    ocrScanStartTimeMs = 0L
                    transferredBitmap = true
                    mainHandler.post {
                        if (!isClosed.get()) {
                            onDateDetected(confirmed, croppedBitmap)
                        }
                    }
                } else if (currentMode == ScanMode.DATE_OCR_MODE) {
                    if (ocrScanStartTimeMs == 0L) {
                        ocrScanStartTimeMs = now
                    } else if (now - ocrScanStartTimeMs >= 1200L && now - lastOcrFocusAssistTimeMs >= 2000L) {
                        lastOcrFocusAssistTimeMs = now
                        mainHandler.post {
                            if (!isClosed.get()) {
                                onDateFocusAssistRequested()
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Ignore transient OCR exception
            } finally {
                if (!transferredBitmap && !croppedBitmap.isRecycled) {
                    croppedBitmap.recycle()
                }
                isProcessingOcr.set(false)
            }
        }
    }

    fun resetVoter() {
        dateOcrVoter.reset()
        barcodeScanGate.unlock()
        barcodeScanStartTimeMs = 0L
        ocrScanStartTimeMs = 0L
    }

    fun close() {
        isClosed.set(true)
        currentMode = ScanMode.NONE
        coroutineScope.cancel()
        mainHandler.removeCallbacksAndMessages(null)
    }
}
