package com.shelfguard.app.vision

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

data class OcrVisionResult(
    val fullText: String = "",
    val lines: List<String> = emptyList()
)

interface OcrEngine {
    suspend fun recognizeText(bitmap: Bitmap): OcrVisionResult
}

@Singleton
class MlKitOcrEngine @Inject constructor() : OcrEngine {
    // Chinese text recognition engine: supports Simplified Chinese, Traditional Chinese, Latin letters, and numbers
    private val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())

    override suspend fun recognizeText(bitmap: Bitmap): OcrVisionResult = suspendCancellableCoroutine { continuation ->
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                if (continuation.isActive) {
                    val lines = visionText.textBlocks.flatMap { block -> block.lines.map { it.text } }
                    continuation.resume(
                        OcrVisionResult(
                            fullText = visionText.text,
                            lines = lines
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
