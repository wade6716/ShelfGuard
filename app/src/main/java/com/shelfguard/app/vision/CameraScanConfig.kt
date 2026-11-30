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
import androidx.camera.view.PreviewView
import java.util.concurrent.TimeUnit

data class BackCameraCapabilities(
    val optimalFpsRange: Range<Int>? = null,
    val supportsOpticalStabilization: Boolean = false,
    val supportsVideoStabilization: Boolean = false
)

/**
 * Shared Camera2 tuning and center-AF helper for barcode scanning surfaces.
 */
object CameraScanConfig {

    /**
     * Picks a high-floor FPS range (preferring [24..30] or [30..30]) so indoor low-light
     * exposure stays short enough to prevent barcode motion blur.
     */
    fun selectOptimalScanFpsRange(availableRanges: List<Pair<Int, Int>>): Pair<Int, Int>? {
        val exact30HighFloor = availableRanges
            .filter { it.second == 30 && it.first >= 24 }
            .maxByOrNull { it.first }
        if (exact30HighFloor != null) return exact30HighFloor

        return availableRanges
            .filter { it.second in 25..30 && it.first >= 20 }
            .maxWithOrNull(compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second })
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

                val eisModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
                val supportsEis = eisModes?.contains(CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_ON) == true

                return BackCameraCapabilities(
                    optimalFpsRange = bestFps,
                    supportsOpticalStabilization = supportsOis,
                    supportsVideoStabilization = supportsEis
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
        extender.setCaptureRequestOption(
            CaptureRequest.CONTROL_AF_MODE,
            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
        )
        extender.setCaptureRequestOption(
            CaptureRequest.CONTROL_AE_MODE,
            CaptureRequest.CONTROL_AE_MODE_ON
        )
        extender.setCaptureRequestOption(
            CaptureRequest.CONTROL_AWB_MODE,
            CaptureRequest.CONTROL_AWB_MODE_AUTO
        )
        capabilities.optimalFpsRange?.let { range ->
            extender.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, range)
        }
        if (capabilities.supportsOpticalStabilization) {
            extender.setCaptureRequestOption(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
            )
        } else if (capabilities.supportsVideoStabilization) {
            extender.setCaptureRequestOption(
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
            )
        }
    }

    fun triggerCenterFocus(
        camera: Camera?,
        previewView: PreviewView?,
        autoCancelSeconds: Long = 2L
    ) {
        if (camera == null || previewView == null) return
        val w = previewView.width.toFloat()
        val h = previewView.height.toFloat()
        if (w <= 0f || h <= 0f) return

        try {
            val point = previewView.meteringPointFactory.createPoint(w / 2f, h / 2f)
            val action = FocusMeteringAction.Builder(
                point,
                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
            )
                .setAutoCancelDuration(autoCancelSeconds, TimeUnit.SECONDS)
                .build()
            camera.cameraControl.startFocusAndMetering(action)
        } catch (_: Throwable) {
        }
    }
}
