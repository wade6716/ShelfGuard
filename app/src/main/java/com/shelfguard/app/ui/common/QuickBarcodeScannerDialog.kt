package com.shelfguard.app.ui.common

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.os.Handler
import android.os.Looper
import android.util.Size
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.shelfguard.app.vision.BarcodeRoiCropper
import com.shelfguard.app.vision.BarcodeScannerManager
import com.shelfguard.app.vision.CameraScanConfig
import com.shelfguard.app.vision.FocusBlurDetector
import com.shelfguard.app.vision.FocusTriggerDecision
import com.shelfguard.app.vision.LocalBarcodeScannerManager
import com.shelfguard.app.vision.SafeCameraExecutor
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight modal barcode scanner for quick lookup/verification in Dashboard, Batches, and Catalog.
 * Reuses the singleton BarcodeScannerManager, Camera2 high-FPS/AF tuning, and ROI Y-plane cropper.
 */
@SuppressLint("ClickableViewAccessibility")
@OptIn(ExperimentalGetImage::class, ExperimentalCamera2Interop::class)
@Composable
fun QuickBarcodeScannerDialog(
    title: String = "对准商品条码快速查找",
    onBarcodeScanned: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hasPermission = remember {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    var camera by remember { mutableStateOf<Camera?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var imageAnalysisRef by remember { mutableStateOf<ImageAnalysis?>(null) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var isTorchOn by remember { mutableStateOf(false) }
    var consecutiveAfFailures by remember { mutableIntStateOf(0) }
    var showFocusHint by remember { mutableStateOf(false) }
    var recommendedDistanceCm by remember { mutableIntStateOf(15) }

    val cameraExecutor = remember { SafeCameraExecutor() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val isDisposed = remember { AtomicBoolean(false) }
    val hasEmitted = remember { AtomicBoolean(false) }
    val isProcessing = remember { AtomicBoolean(false) }
    val focusDetector = remember { FocusBlurDetector() }
    val roiCropper = remember {
        BarcodeRoiCropper(horizontalKeepRatio = 0.92f, verticalKeepRatio = 0.60f)
    }

    val handleFocusResult: (Boolean) -> Unit = remember {
        { success ->
            if (!isDisposed.get()) {
                if (success) {
                    consecutiveAfFailures = 0
                    showFocusHint = false
                } else {
                    consecutiveAfFailures += 1
                    if (consecutiveAfFailures >= 2) {
                        showFocusHint = true
                    }
                }
            }
        }
    }

    val sharedScannerManager = LocalBarcodeScannerManager.current
    val scannerManager = remember(sharedScannerManager) {
        sharedScannerManager ?: BarcodeScannerManager().apply { warmUp() }
    }

    LaunchedEffect(isTorchOn, camera) {
        camera?.cameraControl?.enableTorch(isTorchOn)
    }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1500)
            focusPoint = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Never close the shared singleton scanner; orderly unbind + stop analyzer before shutting down executor.
            isDisposed.set(true)
            mainHandler.removeCallbacksAndMessages(null)
            try {
                imageAnalysisRef?.clearAnalyzer()
            } catch (_: Throwable) {
            }
            try {
                cameraProviderRef?.unbindAll()
            } catch (_: Throwable) {
            }
            imageAnalysisRef = null
            cameraProviderRef = null
            camera = null
            previewViewRef = null
            cameraExecutor.shutdown()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (!hasPermission) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("需要相机权限以进行扫码查找", color = Color.White, fontSize = 16.sp)
                    Button(onClick = onDismiss) {
                        Text("关闭")
                    }
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        val previewView = PreviewView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                        }
                        previewViewRef = previewView

                        previewView.setOnTouchListener { v, event ->
                            if (event.action == MotionEvent.ACTION_UP) {
                                focusDetector.noteManualFocus()
                                consecutiveAfFailures = 0
                                showFocusHint = false
                                val factory = previewView.meteringPointFactory
                                val point = factory.createPoint(event.x, event.y)
                                val action = FocusMeteringAction.Builder(
                                    point,
                                    FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                                )
                                    .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                    .build()
                                camera?.cameraControl?.startFocusAndMetering(action)?.let { future ->
                                    CameraScanConfig.attachFocusResultListener(future, ctx, handleFocusResult)
                                }
                                focusPoint = Offset(event.x, event.y)
                                v.performClick()
                            }
                            true
                        }

                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                        cameraProviderFuture.addListener({
                            if (isDisposed.get()) return@addListener
                            val cameraProvider = try {
                                cameraProviderFuture.get()
                            } catch (_: Exception) {
                                return@addListener
                            }
                            if (isDisposed.get()) return@addListener
                            cameraProviderRef = cameraProvider

                            val resolutionSelector = ResolutionSelector.Builder()
                                .setResolutionStrategy(
                                    ResolutionStrategy(
                                        Size(1280, 720),
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                                    )
                                )
                                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                                .build()

                            val capabilities = CameraScanConfig.queryBackCameraCapabilities(ctx)
                            recommendedDistanceCm = capabilities.recommendedMinDistanceCm()

                            val previewBuilder = Preview.Builder().setResolutionSelector(resolutionSelector)
                            CameraScanConfig.applyScanCamera2Options(
                                Camera2Interop.Extender(previewBuilder),
                                capabilities
                            )
                            val preview = previewBuilder.build().also {
                                it.setSurfaceProvider(previewView.surfaceProvider)
                            }

                            val imageAnalysisBuilder = ImageAnalysis.Builder()
                                .setResolutionSelector(resolutionSelector)
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            CameraScanConfig.applyScanCamera2Options(
                                Camera2Interop.Extender(imageAnalysisBuilder),
                                capabilities
                            )
                            val imageAnalysis = imageAnalysisBuilder.build().also { analysis ->
                                analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                                    if (isDisposed.get() || hasEmitted.get() || !isProcessing.compareAndSet(false, true)) {
                                        imageProxy.close()
                                        return@setAnalyzer
                                    }

                                    val focusMetrics = if (imageProxy.format == ImageFormat.YUV_420_888 && imageProxy.planes.isNotEmpty()) {
                                        val yPlane = imageProxy.planes[0]
                                        FocusBlurDetector.sampleYPlaneMetrics(
                                            yBuffer = yPlane.buffer,
                                            rowStride = yPlane.rowStride,
                                            pixelStride = yPlane.pixelStride,
                                            width = imageProxy.width,
                                            height = imageProxy.height
                                        )
                                    } else {
                                        null
                                    }

                                    val inputImage = roiCropper.buildInputImage(imageProxy)
                                    if (inputImage == null) {
                                        isProcessing.set(false)
                                        imageProxy.close()
                                        return@setAnalyzer
                                    }

                                    scannerManager.scanner.process(inputImage)
                                        .addOnCompleteListener(cameraExecutor) { task ->
                                            try {
                                                if (isDisposed.get()) {
                                                    return@addOnCompleteListener
                                                }
                                                val code = if (task.isSuccessful) {
                                                    task.result?.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue?.trim()
                                                } else {
                                                    null
                                                }

                                                if (!code.isNullOrEmpty() && hasEmitted.compareAndSet(false, true)) {
                                                    focusDetector.reset()
                                                    mainHandler.post {
                                                        if (!isDisposed.get()) {
                                                            showFocusHint = false
                                                            onBarcodeScanned(code)
                                                        }
                                                    }
                                                } else if (!hasEmitted.get()) {
                                                    val decision = focusDetector.evaluateFrame(focusMetrics)
                                                    if (decision != FocusTriggerDecision.NONE) {
                                                        val resetBeforeFocus = decision == FocusTriggerDecision.TRIGGER_RESET_AND_SWEEP
                                                        mainHandler.post {
                                                            if (!isDisposed.get()) {
                                                                CameraScanConfig.triggerCenterFocus(
                                                                    camera = camera,
                                                                    previewView = previewViewRef,
                                                                    resetBeforeFocus = resetBeforeFocus,
                                                                    onResult = handleFocusResult
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            } finally {
                                                try {
                                                    imageProxy.close()
                                                } catch (_: Throwable) {
                                                }
                                                isProcessing.set(false)
                                            }
                                        }
                                }
                            }
                            imageAnalysisRef = imageAnalysis

                            try {
                                cameraProvider.unbindAll()
                                val cam = cameraProvider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    imageAnalysis
                                )
                                camera = cam
                                previewView.post {
                                    if (!isDisposed.get()) {
                                        CameraScanConfig.triggerCenterFocus(cam, previewView, onResult = handleFocusResult)
                                    }
                                }
                            } catch (_: Exception) {}
                        }, ContextCompat.getMainExecutor(ctx))
                        previewView
                    },
                    modifier = Modifier.fillMaxSize()
                )

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    drawLine(
                        color = Color(0xFF00E676),
                        start = Offset(w * 0.12f, h * 0.5f),
                        end = Offset(w * 0.88f, h * 0.5f),
                        strokeWidth = 3.dp.toPx()
                    )

                    focusPoint?.let { pt ->
                        val boxSize = 64.dp.toPx()
                        val half = boxSize / 2f
                        drawRoundRect(
                            color = Color(0xFFFFEB3B),
                            topLeft = Offset(pt.x - half, pt.y - half),
                            size = androidx.compose.ui.geometry.Size(boxSize, boxSize),
                            cornerRadius = CornerRadius(8.dp.toPx()),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }
            }

            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.65f)
                ) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.65f), CircleShape)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color.White)
                }
            }

            if (hasPermission && showFocusHint) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xCC92400E),
                    border = BorderStroke(1.dp, Color(0xFFFFD600).copy(alpha = 0.7f)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 28.dp)
                ) {
                    Text(
                        text = "未对上焦，请移远至约${recommendedDistanceCm}cm或点画面重对焦",
                        color = Color.White,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            if (hasPermission) {
                IconButton(
                    onClick = { isTorchOn = !isTorchOn },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(24.dp)
                        .size(48.dp)
                        .background(
                            if (isTorchOn) Color(0xFFFFD600).copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.6f),
                            CircleShape
                        )
                ) {
                    Icon(
                        imageVector = if (isTorchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                        contentDescription = "手电筒",
                        tint = if (isTorchOn) Color(0xFFFFD600) else Color.White
                    )
                }
            }
        }
    }
}
