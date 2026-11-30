package com.shelfguard.app.vision

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

data class OcrVisionResult(
    val fullText: String = "",
    val lines: List<String> = emptyList()
)

interface OcrEngine {
    fun warmUp() {}
    suspend fun recognizeText(bitmap: Bitmap): OcrVisionResult
}

@Singleton
class MlKitOcrEngine @Inject constructor() : OcrEngine {
    // Keep Chinese text recognition engine (supports Simplified/Traditional Chinese, Latin letters, and digits).
    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }
    private val warmUpScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val hasWarmedUp = AtomicBoolean(false)

    override fun warmUp() {
        if (!hasWarmedUp.compareAndSet(false, true)) return
        warmUpScope.launch {
            val dummyBitmap = try {
                Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            } catch (_: Throwable) {
                return@launch
            }
            try {
                val inputImage = InputImage.fromBitmap(dummyBitmap, 0)
                recognizer.process(inputImage)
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

    override suspend fun recognizeText(bitmap: Bitmap): OcrVisionResult = suspendCancellableCoroutine { continuation ->
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                if (continuation.isActive) {
                    // Sort lines top-to-bottom, then left-to-right so cross-line keyword anchors are deterministic.
                    val sortedLines = visionText.textBlocks
                        .flatMap { it.lines }
                        .sortedWith(
                            compareBy<com.google.mlkit.vision.text.Text.Line>(
                                { it.boundingBox?.top ?: Int.MAX_VALUE },
                                { it.boundingBox?.left ?: Int.MAX_VALUE }
                            )
                        )
                        .map { it.text }
                    continuation.resume(
                        OcrVisionResult(
                            fullText = visionText.text,
                            lines = sortedLines
                        )
                    )
                }
            }
            .addOnFailureListener {
                if (continuation.isActive) {
                    continuation.resume(OcrVisionResult("", emptyList()))
                }
            }
    }
}
