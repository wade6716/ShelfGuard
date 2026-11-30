package com.shelfguard.app.vision

import android.graphics.Bitmap
import androidx.compose.runtime.staticCompositionLocalOf
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared CompositionLocal so modal dialogs such as QuickBarcodeScannerDialog
 * can reuse the warmed-up singleton BarcodeScannerManager without extra DI boilerplate.
 */
val LocalBarcodeScannerManager = staticCompositionLocalOf<BarcodeScannerManager?> { null }

/**
 * Singleton manager for ML Kit 1D barcode scanning.
 * Eliminates repeated native model initialization across tab switches and dialog opens.
 */
@Singleton
class BarcodeScannerManager @Inject constructor() {

    private val warmUpScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val hasWarmedUp = AtomicBoolean(false)

    val scanner: BarcodeScanner by lazy {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39
            )
            .build()
        BarcodeScanning.getClient(options)
    }

    /**
     * Triggers background warm-up once so the native barcode engine is loaded
     * before the first real camera frame arrives.
     */
    fun warmUp() {
        if (!hasWarmedUp.compareAndSet(false, true)) return
        warmUpScope.launch {
            val dummyBitmap = try {
                Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            } catch (_: Throwable) {
                return@launch
            }
            try {
                val inputImage = InputImage.fromBitmap(dummyBitmap, 0)
                scanner.process(inputImage)
                    .addOnCompleteListener {
                        if (!dummyBitmap.isRecycled) {
                            dummyBitmap.recycle()
                        }
                    }
            } catch (_: Throwable) {
                if (!dummyBitmap.isRecycled) {
                    dummyBitmap.recycle()
                }
            }
        }
    }
}
