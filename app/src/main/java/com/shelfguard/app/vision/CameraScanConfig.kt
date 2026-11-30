package com.shelfguard.app.vision

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.util.Range
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.FocusMeteringResult
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

data class BackCameraCapabilities(
    val optimalFpsRange: Range<Int>? = null,
    val supportsOpticalStabilization: Boolean = false,
    val minFocusDistanceDiopters: Float = 0f
) {
    fun recommendedMinDistanceCm(): Int =
        CameraScanConfig.computeRecommendedMinDistanceCm(minFocusDistanceDiopters)
}

/**
 * Shared Camera2 tuning and closed-loop AF helper for barcode/OCR scanning surfaces.
 * Intentionally avoids overriding CameraX 3A modes (AF/AE/AWB) and avoids fixed 30fps or EIS,
 * ensuring CameraX's native startFocusAndMetering() full-sweep AF works reliably across devices.
 */
object CameraScanConfig {

    /**
     * Picks a dynamic FPS range (excluding fixed lower==upper ranges like [30, 30])
     * so vendor HALs stay in responsive still-picture AF mode rather than sluggish video-AF mode.
     */
    fun selectOptimalScanFpsRange(availableRanges: List<Pair<Int, Int>>): Pair<Int, Int>? {
        val dynamic30 = availableRanges
            .filter { it.second == 30 && it.first < it.second && it.first in 15..24 }
            .maxByOrNull { it.first }
        if (dynamic30 != null) return dynamic30

        return availableRanges
            .filter { it.second in 25..30 && it.first < it.second && it.first >= 12 }
            .maxWithOrNull(compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second })
    }

    /**
     * Converts CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE (diopters, 1/m)
     * into a practical scanning distance hint in centimeters with a small focus margin.
     */
    fun computeRecommendedMinDistanceCm(minFocusDistanceDiopters: Float): Int {
        if (!minFocusDistanceDiopters.isFinite() || minFocusDistanceDiopters <= 0.5f) {
            return 15
        }
        val physicalMinCm = ceil(100f / minFocusDistanceDiopters).toInt()
        return (physicalMinCm + 3).coerceIn(10, 25)
    }

    fun queryBackCameraCapabilities(context: Context): BackCameraCapabilities {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return BackCameraCapabilities()

            for (cameraId in cameraManager.cameraIdList) {
                val chars = cameraManager.getCameraCharacteristics(cameraId)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing != CameraCharacteristics.LENS_FACING_BACK) continue

                val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                    ?.map { it.lower to it.upper }
                    .orEmpty()
                val bestFps = selectOptimalScanFpsRange(fpsRanges)?.let { Range(it.first, it.second) }

                val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
                val supportsOis = oisModes?.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON) == true

                val minFocusDiopters = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f

                return BackCameraCapabilities(
                    optimalFpsRange = bestFps,
                    supportsOpticalStabilization = supportsOis,
                    minFocusDistanceDiopters = minFocusDiopters
                )
            }
            BackCameraCapabilities()
        } catch (_: Throwable) {
            BackCameraCapabilities()
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun <T> applyScanCamera2Options(
        extender: Camera2Interop.Extender<T>,
        capabilities: BackCameraCapabilities
    ) {
        // Do NOT statically override CONTROL_AF_MODE / AE_MODE / AWB_MODE or enable EIS,
        // so CameraX startFocusAndMetering() can transition 3A states freely and HAL stays in photo AF.
        capabilities.optimalFpsRange?.let { range ->
            extender.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, range)
        }
        if (capabilities.supportsOpticalStabilization) {
            extender.setCaptureRequestOption(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
            )
        }
    }

    fun triggerCenterFocus(
        camera: Camera?,
        previewView: PreviewView?,
        autoCancelSeconds: Long = 2L,
        resetBeforeFocus: Boolean = false,
        meteringSize: Float = 0.28f,
        includeAe: Boolean = false,
        onResult: ((Boolean) -> Unit)? = null
    ) {
        if (camera == null || previewView == null) return
        val w = previewView.width.toFloat()
        val h = previewView.height.toFloat()
        if (w <= 0f || h <= 0f) return

        try {
            if (resetBeforeFocus) {
                try {
                    camera.cameraControl.cancelFocusAndMetering()
                } catch (_: Throwable) {
                }
            }
            val point = previewView.meteringPointFactory.createPoint(w / 2f, h / 2f, meteringSize)
            val flags = if (includeAe) {
                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
            } else {
                FocusMeteringAction.FLAG_AF
            }
            val action = FocusMeteringAction.Builder(point, flags)
                .setAutoCancelDuration(autoCancelSeconds, TimeUnit.SECONDS)
                .build()
            val future = camera.cameraControl.startFocusAndMetering(action)
            if (onResult != null) {
                attachFocusResultListener(future, previewView.context, onResult)
            }
        } catch (_: Throwable) {
        }
    }

    fun attachFocusResultListener(
        future: ListenableFuture<FocusMeteringResult>,
        context: Context,
        onResult: (Boolean) -> Unit
    ) {
        future.addListener({
            try {
                val result = future.get()
                onResult(result.isFocusSuccessful)
            } catch (_: Throwable) {
                // Ignore cancelled or interrupted metering futures so they don't count as AF failures.
            }
        }, ContextCompat.getMainExecutor(context))
    }
}
