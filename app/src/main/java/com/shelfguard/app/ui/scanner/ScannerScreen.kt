package com.shelfguard.app.ui.scanner

import android.annotation.SuppressLint
import android.util.Size
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items as lazyListItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.shelfguard.app.core.feedback.FeedbackMode
import com.shelfguard.app.core.util.ExpiryCalculator
import com.shelfguard.app.core.util.OcrDateType
import com.shelfguard.app.core.util.ParsedDateCandidate
import com.shelfguard.app.data.local.entity.BatchWithProduct
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import com.shelfguard.app.ui.common.BarcodeTailText
import com.shelfguard.app.ui.common.FullscreenImageViewerDialog
import com.shelfguard.app.ui.common.InfoIconButton
import com.shelfguard.app.ui.theme.ExpiredRed
import com.shelfguard.app.ui.theme.ExpiredRedContainer
import com.shelfguard.app.ui.theme.PromoAmberText
import com.shelfguard.app.ui.theme.ShelfGuardGreen
import com.shelfguard.app.ui.theme.WarningOrange
import com.shelfguard.app.vision.BarcodeScannerManager
import com.shelfguard.app.vision.CameraScanConfig
import com.shelfguard.app.vision.DualModeFrameAnalyzer
import com.shelfguard.app.vision.OcrEngine
import com.shelfguard.app.vision.SafeCameraExecutor
import com.shelfguard.app.vision.ScanMode
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

private val PRESET_SHELF_ZONES = listOf(
    "默认货架", "乳品冷柜", "饮料酒水", "休闲零食",
    "粮油调味", "速冻生鲜", "日化百货", "收银台"
)

private val PRESET_SHELF_NOTES = listOf("底层", "端架", "堆头", "冷柜深处")

@SuppressLint("ClickableViewAccessibility")
@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun ScannerScreen(
    viewModel: ScannerViewModel,
    ocrEngine: OcrEngine,
    barcodeScannerManager: BarcodeScannerManager,
    hasCameraPermission: Boolean = true,
    onRequestCameraPermission: (() -> Unit)? = null,
    onOpenAppSettings: (() -> Unit)? = null,
    onOpenGuide: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val feedbackMode by viewModel.feedbackModeFlow.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current

    var camera by remember { mutableStateOf<Camera?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var imageAnalysisRef by remember { mutableStateOf<ImageAnalysis?>(null) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var currentZoomRatio by remember { mutableFloatStateOf(1.0f) }
    var consecutiveAfFailures by remember { mutableIntStateOf(0) }
    var showFocusHint by remember { mutableStateOf(false) }
    var recommendedDistanceCm by remember { mutableIntStateOf(15) }
    val isDisposed = remember { AtomicBoolean(false) }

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

    var isViewingProductImage by remember { mutableStateOf(false) }
    var isPhotoCaptureMode by remember { mutableStateOf(false) }

    var showEditNameDialog by remember { mutableStateOf(false) }
    var currentEditingName by remember { mutableStateOf("") }
    var showManualBarcodeDialog by remember { mutableStateOf(false) }
    var showZonePickerDialog by remember { mutableStateOf(false) }
    var showCustomShelfLifeDialog by remember { mutableStateOf(false) }
    var showEditProductMetaDialog by remember { mutableStateOf(false) }
    val allProducts by viewModel.allProductsFlow.collectAsState(initial = emptyList())

    val cameraExecutor = remember { SafeCameraExecutor() }

    val analyzer = remember {
        DualModeFrameAnalyzer(
            ocrEngine = ocrEngine,
            barcodeScannerManager = barcodeScannerManager,
            analyzerExecutor = cameraExecutor,
            onBarcodeDetected = { barcode -> viewModel.onBarcodeScanned(barcode) },
            onBarcodeFrameCaptured = { barcode, frameBitmap -> viewModel.onBarcodeFrameCaptured(barcode, frameBitmap) },
            onDateDetected = { result, roiBitmap -> viewModel.onDateOcrDetected(result, roiBitmap) },
            onBarcodeFocusAssistRequested = { resetBeforeFocus ->
                if (!isDisposed.get()) {
                    CameraScanConfig.triggerCenterFocus(
                        camera = camera,
                        previewView = previewViewRef,
                        resetBeforeFocus = resetBeforeFocus,
                        onResult = handleFocusResult
                    )
                }
            },
            onDateFocusAssistRequested = { resetBeforeFocus ->
                if (!isDisposed.get()) {
                    CameraScanConfig.triggerCenterFocus(
                        camera = camera,
                        previewView = previewViewRef,
                        resetBeforeFocus = resetBeforeFocus,
                        onResult = handleFocusResult
                    )
                }
            }
        )
    }

    val currentBarcode = when (val st = uiState.stage) {
        is WorkflowStage.WaitProdDate -> st.product.barcode
        is WorkflowStage.ExpiredInterceptAlert -> st.product.barcode
        is WorkflowStage.QuickArchiveNewSku -> st.barcode
        is WorkflowStage.ProcessingBarcode -> st.barcode
        else -> null
    }

    val currentDisplayName = when (val st = uiState.stage) {
        is WorkflowStage.WaitProdDate -> st.product.name
        is WorkflowStage.ExpiredInterceptAlert -> st.product.name
        is WorkflowStage.QuickArchiveNewSku -> st.suggestedName
        else -> ""
    }

    val currentImagePath = when (val st = uiState.stage) {
        is WorkflowStage.WaitProdDate -> st.product.imagePath
        is WorkflowStage.ExpiredInterceptAlert -> st.product.imagePath
        is WorkflowStage.QuickArchiveNewSku -> st.imagePath
        else -> null
    }

    val currentImageFile = remember(currentImagePath, uiState.imageVersion) {
        currentImagePath?.let { File(context.filesDir, it) }?.takeIf { it.exists() }
    }

    val currentImageRequest = remember(currentImageFile, uiState.imageVersion) {
        currentImageFile?.let { file ->
            ImageRequest.Builder(context)
                .data(file)
                .memoryCacheKey("${file.absolutePath}?v=${uiState.imageVersion}")
                .diskCacheKey("${file.absolutePath}?v=${uiState.imageVersion}")
                .build()
        }
    }

    LaunchedEffect(
        uiState.stage,
        uiState.pendingOcrConfirmation,
        uiState.isOcrPausedForManualEdit,
        isPhotoCaptureMode
    ) {
        consecutiveAfFailures = 0
        showFocusHint = false

        if (uiState.stage is WorkflowStage.IdleWaitBarcode) {
            isViewingProductImage = false
            isPhotoCaptureMode = false
            analyzer.resetVoter()
        }

        val shouldPauseOcr = uiState.pendingOcrConfirmation != null || uiState.isOcrPausedForManualEdit
        analyzer.currentMode = if (isPhotoCaptureMode) {
            ScanMode.NONE
        } else {
            when (uiState.stage) {
                is WorkflowStage.IdleWaitBarcode -> ScanMode.BARCODE_MODE
                is WorkflowStage.WaitProdDate -> if (shouldPauseOcr) ScanMode.NONE else ScanMode.DATE_OCR_MODE
                else -> ScanMode.NONE
            }
        }

        if (uiState.stage is WorkflowStage.WaitProdDate && !shouldPauseOcr) {
            analyzer.resetVoter()
        }

        if (!isPhotoCaptureMode && camera != null && previewViewRef != null) {
            when (uiState.stage) {
                is WorkflowStage.IdleWaitBarcode -> {
                    // Reset any close macro focus from date OCR and run a clean center AF sweep.
                    CameraScanConfig.triggerCenterFocus(
                        camera = camera,
                        previewView = previewViewRef,
                        resetBeforeFocus = true,
                        onResult = handleFocusResult
                    )
                }
                is WorkflowStage.WaitProdDate -> {
                    if (!shouldPauseOcr) {
                        val pv = previewViewRef ?: return@LaunchedEffect
                        val w = pv.width.toFloat()
                        val h = pv.height.toFloat()
                        if (w > 0 && h > 0) {
                            CameraScanConfig.triggerCenterFocus(
                                camera = camera,
                                previewView = pv,
                                autoCancelSeconds = 3L,
                                resetBeforeFocus = true,
                                onResult = handleFocusResult
                            )
                            focusPoint = Offset(w / 2f, h / 2f)
                        }
                    }
                }
                else -> {}
            }
        }
    }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1500)
            focusPoint = null
        }
    }

    LaunchedEffect(uiState.isTorchOn, camera) {
        camera?.cameraControl?.enableTorch(uiState.isTorchOn)
    }

    DisposableEffect(Unit) {
        onDispose {
            isDisposed.set(true)
            analyzer.close()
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

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        Column(modifier = Modifier.fillMaxSize()) {

            // Top Camera Preview Box (35%, expands to 65% in photo capture mode)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (isPhotoCaptureMode) 0.65f else 0.35f)
            ) {
                if (!hasCameraPermission) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF1A1F24))
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "📷 相机权限未开启",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "开启相机即可扫码识别，也可点击下方手动输入",
                                color = Color.LightGray,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (onRequestCameraPermission != null) {
                                    Button(
                                        onClick = onRequestCameraPermission,
                                        colors = ButtonDefaults.buttonColors(containerColor = ShelfGuardGreen),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text("授予权限", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (onOpenAppSettings != null) {
                                    OutlinedButton(
                                        onClick = onOpenAppSettings,
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text("去设置", fontSize = 12.sp)
                                    }
                                }
                            }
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
                                addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                                    if (v.width > 0 && v.height > 0) {
                                        analyzer.previewAspectRatio = v.width.toFloat() / v.height.toFloat()
                                    }
                                }
                            }
                            previewViewRef = previewView

                            val scaleGestureDetector = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                                override fun onScale(detector: ScaleGestureDetector): Boolean {
                                    val current = camera?.cameraInfo?.zoomState?.value?.zoomRatio ?: 1f
                                    val newZoom = (current * detector.scaleFactor).coerceIn(1f, 5f)
                                    currentZoomRatio = newZoom
                                    camera?.cameraControl?.setZoomRatio(newZoom)
                                    return true
                                }
                            })

                            previewView.setOnTouchListener { v, event ->
                                scaleGestureDetector.onTouchEvent(event)
                                if (event.action == MotionEvent.ACTION_UP && !scaleGestureDetector.isInProgress) {
                                    analyzer.notifyManualFocusTriggered()
                                    consecutiveAfFailures = 0
                                    showFocusHint = false
                                    val factory = previewView.meteringPointFactory
                                    val point = factory.createPoint(event.x, event.y)
                                    val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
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
                                            Size(1920, 1080),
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
                                val imageAnalysis = imageAnalysisBuilder.build().also {
                                    it.setAnalyzer(cameraExecutor, analyzer)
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
                                    cam.cameraControl.setZoomRatio(1.0f)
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

                    // Laser / OCR ROI / Focus reticle overlay
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height

                        when (uiState.stage) {
                            is WorkflowStage.IdleWaitBarcode -> {
                                drawLine(
                                    color = Color(0xFF00E676),
                                    start = Offset(w * 0.15f, h * 0.5f),
                                    end = Offset(w * 0.85f, h * 0.5f),
                                    strokeWidth = 3.dp.toPx()
                                )
                            }
                            is WorkflowStage.WaitProdDate -> {
                                val roiW = w * 0.80f
                                val roiH = h * 0.40f
                                val roiLeft = (w - roiW) / 2f
                                val roiTop = (h - roiH) / 2f
                                val boxColor = when {
                                    uiState.pendingOcrConfirmation != null -> ShelfGuardGreen
                                    uiState.isOcrPausedForManualEdit -> Color.LightGray.copy(alpha = 0.65f)
                                    else -> Color(0xFFFFD600)
                                }
                                drawRoundRect(
                                    color = boxColor,
                                    topLeft = Offset(roiLeft, roiTop),
                                    size = androidx.compose.ui.geometry.Size(roiW, roiH),
                                    cornerRadius = CornerRadius(12.dp.toPx()),
                                    style = Stroke(width = 2.5.dp.toPx())
                                )
                            }
                            else -> {}
                        }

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

                // Top-right Controls: 3-Mode Sound Pill + Guide Button
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.58f),
                        modifier = Modifier.clickable { viewModel.cycleFeedbackMode() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = when (feedbackMode) {
                                    FeedbackMode.VOICE -> Icons.Default.VolumeUp
                                    FeedbackMode.BEEP_ONLY -> Icons.Default.Notifications
                                    FeedbackMode.SILENT_VIBRATE -> Icons.Default.Vibration
                                },
                                contentDescription = "声音反馈模式",
                                tint = when (feedbackMode) {
                                    FeedbackMode.VOICE -> Color(0xFF00E676)
                                    FeedbackMode.BEEP_ONLY -> Color(0xFFFFD600)
                                    FeedbackMode.SILENT_VIBRATE -> Color.LightGray
                                },
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = feedbackMode.label,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (onOpenGuide != null) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.58f),
                            modifier = Modifier
                                .size(32.dp)
                                .clickable { onOpenGuide() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.HelpOutline,
                                    contentDescription = "使用教程",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Bottom-left Ergonomic Controls: Active Shelf Zone Lock + Quick Zoom Pill
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.62f),
                        modifier = Modifier.clickable { showZonePickerDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocationOn,
                                contentDescription = "切换分区",
                                tint = ShelfGuardGreen,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "${uiState.selectedZone} ▾",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier.clickable {
                            currentZoomRatio = when {
                                currentZoomRatio < 1.3f -> 1.5f
                                currentZoomRatio < 1.8f -> 2.0f
                                else -> 1.0f
                            }
                            camera?.cameraControl?.setZoomRatio(currentZoomRatio)
                        }
                    ) {
                        Text(
                            text = String.format("%.1fx", currentZoomRatio),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                // Bottom-right Torch Toggle
                IconButton(
                    onClick = { viewModel.toggleTorch() },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .background(
                            if (uiState.isTorchOn) Color(0xFFFFD600).copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.55f),
                            CircleShape
                        )
                ) {
                    Icon(
                        imageVector = if (uiState.isTorchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                        contentDescription = "手电筒开关",
                        tint = if (uiState.isTorchOn) Color(0xFFFFD600) else Color.White
                    )
                }

                if (showFocusHint &&
                    !isPhotoCaptureMode &&
                    uiState.undoSnackbarMessage == null &&
                    uiState.pendingOcrConfirmation == null &&
                    (uiState.stage is WorkflowStage.IdleWaitBarcode || uiState.stage is WorkflowStage.WaitProdDate)
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xCC92400E),
                        border = BorderStroke(1.dp, Color(0xFFFFD600).copy(alpha = 0.7f)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "未对上焦，请移远至约${recommendedDistanceCm}cm或点画面重对焦",
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                if (isPhotoCaptureMode) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.Black.copy(alpha = 0.65f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "📸 请将商品包装正面居中对齐",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                } else if (uiState.stage is WorkflowStage.WaitProdDate && uiState.undoSnackbarMessage == null) {
                    val statusText = when {
                        uiState.pendingOcrConfirmation != null -> "✓ 已识别日期，请在下方核对"
                        uiState.isOcrPausedForManualEdit -> "手改中 · 点击恢复识日"
                        else -> "将日期对准黄框自动识别"
                    }
                    val statusColor = when {
                        uiState.pendingOcrConfirmation != null -> ShelfGuardGreen.copy(alpha = 0.88f)
                        uiState.isOcrPausedForManualEdit -> MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)
                        else -> Color.Black.copy(alpha = 0.58f)
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = statusColor,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp)
                            .then(
                                if (uiState.isOcrPausedForManualEdit) {
                                    Modifier.clickable { viewModel.resumeDateOcr() }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        Text(
                            text = statusText,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // 4-second Undo Toast anchored at the bottom of camera preview so it NEVER blocks bottom keypad!
                androidx.compose.animation.AnimatedVisibility(
                    visible = uiState.undoSnackbarMessage != null && !isPhotoCaptureMode,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    val accentColor = when (uiState.undoCommitTier) {
                        ExpiryCalculator.ExpiryTier.ORANGE, ExpiryCalculator.ExpiryTier.RED -> WarningOrange
                        ExpiryCalculator.ExpiryTier.YELLOW -> PromoAmberText
                        ExpiryCalculator.ExpiryTier.NORMAL -> ShelfGuardGreen
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xEE1F2937),
                        border = BorderStroke(1.5.dp, accentColor),
                        shadowElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = uiState.undoSnackbarMessage.orEmpty(),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (uiState.lastUndoSnapshot != null) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = WarningOrange,
                                    modifier = Modifier.clickable { viewModel.undoLastCommit() }
                                ) {
                                    Text(
                                        text = "撤销",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (isPhotoCaptureMode) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.35f),
                    color = Color(0xFF1E1E1E)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Text(
                            text = "正在拍摄: $currentDisplayName",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "对准商品正面，点击下方快门拍摄",
                            color = Color.LightGray,
                            fontSize = 12.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    isPhotoCaptureMode = false
                                    if (currentImageFile != null) {
                                        isViewingProductImage = true
                                    }
                                }
                            ) {
                                Text("返回预览", color = Color.LightGray, fontSize = 14.sp)
                            }

                            Surface(
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        previewViewRef?.bitmap?.let { bmp ->
                                            viewModel.onProductImageCaptured(bmp)
                                            isPhotoCaptureMode = false
                                            isViewingProductImage = true
                                        }
                                    },
                                shape = CircleShape,
                                color = Color.Transparent,
                                border = BorderStroke(4.dp, Color.White)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(6.dp)
                                        .background(Color.White, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CameraAlt,
                                        contentDescription = "拍摄",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(68.dp))
                        }
                    }
                }
            } else {
                // Middle 20%: Active SKU Card & Live Expiry Preview
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.21f)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Box(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                        when (val stage = uiState.stage) {
                            is WorkflowStage.IdleWaitBarcode -> {
                                Column(
                                    modifier = Modifier.align(Alignment.Center),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "请对准商品条形码",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            is WorkflowStage.ProcessingBarcode -> {
                                Column(
                                    modifier = Modifier.align(Alignment.Center),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "⚡ 正在识别商品信息...",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    BarcodeTailText(barcode = stage.barcode, prefix = "条码: ")
                                }
                            }
                            is WorkflowStage.QuickArchiveNewSku -> {
                                val isUnnamed = stage.suggestedName.startsWith("待命名商品")
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "🆕 新商品建档 · 归入「${uiState.selectedZone}」",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = WarningOrange,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                                            modifier = Modifier.clickable { viewModel.resetToIdle() }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "取消建档",
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Spacer(modifier = Modifier.width(2.dp))
                                                Text(
                                                    text = "放弃重扫",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.error,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ProductThumbnailButton(
                                            imageRequest = currentImageRequest,
                                            onClick = {
                                                if (currentImageFile != null) isViewingProductImage = true
                                                else isPhotoCaptureMode = true
                                            }
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(
                                                        if (isUnnamed) WarningOrange.copy(alpha = 0.12f)
                                                        else Color.Transparent
                                                    )
                                                    .clickable {
                                                        currentEditingName = if (isUnnamed) "" else stage.suggestedName
                                                        showEditNameDialog = true
                                                    }
                                                    .padding(horizontal = if (isUnnamed) 6.dp else 0.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = if (isUnnamed) "点击输入品名（可语音输入）" else stage.suggestedName,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isUnnamed) WarningOrange else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Icon(
                                                    imageVector = Icons.Default.Edit,
                                                    contentDescription = "修改品名",
                                                    tint = if (isUnnamed) WarningOrange else MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            BarcodeTailText(barcode = stage.barcode, prefix = "条码: ")
                                        }
                                    }
                                    Spacer(modifier = Modifier.weight(1f))
                                    Text(
                                        text = "请在下方选择保质期",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            is WorkflowStage.WaitProdDate -> {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ProductThumbnailButton(
                                            imageRequest = currentImageRequest,
                                            onClick = {
                                                if (currentImageFile != null) isViewingProductImage = true
                                                else isPhotoCaptureMode = true
                                            }
                                        )

                                        Spacer(modifier = Modifier.width(8.dp))

                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clickable {
                                                            currentEditingName = stage.product.name
                                                            showEditNameDialog = true
                                                        },
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = stage.product.name,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    Spacer(modifier = Modifier.width(3.dp))
                                                    Icon(
                                                        imageVector = Icons.Default.Edit,
                                                        contentDescription = "修改品名",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }

                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    // Clickable Shelf-life & Zone Badge
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = ShelfGuardGreen.copy(alpha = 0.15f),
                                                        modifier = Modifier.clickable { showEditProductMetaDialog = true }
                                                    ) {
                                                        val unitStr = when (stage.product.shelfLifeUnit) {
                                                            ShelfLifeUnit.DAY -> "天"
                                                            ShelfLifeUnit.MONTH -> "个月"
                                                            ShelfLifeUnit.YEAR -> "年"
                                                            ShelfLifeUnit.EXP_ONLY -> "仅到期日"
                                                        }
                                                        Text(
                                                            text = if (stage.product.shelfLifeUnit == ShelfLifeUnit.EXP_ONLY)
                                                                "仅到期日 ✎"
                                                            else
                                                                "${stage.product.shelfLifeValue}$unitStr ✎",
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = ShelfGuardGreen,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }

                                                    Spacer(modifier = Modifier.width(6.dp))

                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                                        modifier = Modifier.clickable { viewModel.resetToIdle() }
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Close,
                                                                contentDescription = "重头开始",
                                                                tint = MaterialTheme.colorScheme.error,
                                                                modifier = Modifier.size(12.dp)
                                                            )
                                                            Spacer(modifier = Modifier.width(2.dp))
                                                            Text(
                                                                text = "重选",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.error,
                                                                fontWeight = FontWeight.Bold
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    BarcodeTailText(barcode = stage.product.barcode)
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                                        modifier = Modifier.clickable { showEditProductMetaDialog = true }
                                                    ) {
                                                        Text(
                                                            text = "📍${stage.product.categoryZone}",
                                                            fontSize = 10.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                                if (stage.existingActiveBatches.isNotEmpty()) {
                                                    Text(
                                                        text = "架上 ${stage.existingActiveBatches.size} 批",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = WarningOrange,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.weight(1f))

                                    // Live Big Display for typed digits + real-time expiry preview
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val pendingConf = uiState.pendingOcrConfirmation
                                        if (pendingConf != null) {
                                            Text(
                                                text = "✓ 已识别，请在下方核对并确认录入",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = ShelfGuardGreen
                                            )
                                        } else {
                                            val modeLabel = if (uiState.isExpOnlyInputMode) "到期日" else "产日"
                                            Text(
                                                text = "[$modeLabel]: ",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = Color.Gray
                                            )
                                            val previewText = when {
                                                uiState.typedDigits.isEmpty() -> "对准黄框 或 输入4位/6位日期"
                                                uiState.typedDigits.length == 6 && uiState.typedDigits.startsWith("2") ->
                                                    "20${uiState.typedDigits.substring(0, 2)}-${uiState.typedDigits.substring(2, 4)}-${uiState.typedDigits.substring(4, 6)}"
                                                uiState.typedDigits.length == 4 && !uiState.typedDigits.startsWith("2") ->
                                                    "${uiState.selectedYear}-${uiState.typedDigits.substring(0, 2)}-${uiState.typedDigits.substring(2, 4)}"
                                                else -> uiState.typedDigits
                                            }
                                            Text(
                                                text = previewText,
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace,
                                                color = if (uiState.typedDigits.isNotEmpty())
                                                    MaterialTheme.colorScheme.primary
                                                else
                                                    Color.Gray
                                            )

                                            val exp = uiState.livePreviewExpiry
                                            val days = uiState.livePreviewDaysRemaining
                                            if (exp != null && days != null) {
                                                Spacer(modifier = Modifier.width(8.dp))
                                                val previewColor = when {
                                                    days <= 0 -> ExpiredRed
                                                    days <= stage.product.warningDaysBefore -> WarningOrange
                                                    days <= stage.product.discountDaysBefore -> PromoAmberText
                                                    else -> ShelfGuardGreen
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = previewColor.copy(alpha = 0.14f)
                                                ) {
                                                    Text(
                                                        text = if (days <= 0) "已超期${-days}天" else "到期${exp.monthValue}/${exp.dayOfMonth} · 剩${days}天",
                                                        color = previewColor,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            is WorkflowStage.ExpiredInterceptAlert -> {
                                Text(
                                    text = "⚠️ 警报: 录入批次已过期!",
                                    color = ExpiredRed,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                    }
                }

                // Bottom 44%: Thumb Action Zone
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.44f),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    when (uiState.stage) {
                        is WorkflowStage.QuickArchiveNewSku -> {
                            QuickArchiveShelfLifeSelector(
                                onSelect = { value, unit -> viewModel.onQuickArchiveSelect(value, unit) },
                                onCustomClick = { showCustomShelfLifeDialog = true }
                            )
                        }
                        is WorkflowStage.WaitProdDate -> {
                            val pendingConfirmation = uiState.pendingOcrConfirmation
                            val waitStage = uiState.stage as WorkflowStage.WaitProdDate
                            if (pendingConfirmation != null) {
                                OcrDateConfirmationPanel(
                                    confirmation = pendingConfirmation,
                                    product = waitStage.product,
                                    onSelectCandidate = { viewModel.selectPendingOcrCandidate(it) },
                                    onAdjustDays = { viewModel.adjustPendingOcrDateByDays(it) },
                                    onToggleDateType = { isExp -> viewModel.setPendingOcrDateType(isExp) },
                                    onRescan = { viewModel.dismissPendingOcrAndRescan() },
                                    onEditManually = { viewModel.editPendingOcrDateManually() },
                                    onConfirm = { viewModel.confirmPendingOcrDate() }
                                )
                            } else {
                                KeypadActionZone(
                                    selectedYear = uiState.selectedYear,
                                    isExpMode = uiState.isExpOnlyInputMode,
                                    isContinuousMode = uiState.isContinuousBatchMode,
                                    lastCommittedDate = uiState.lastCommittedDate,
                                    selectedShelfNote = uiState.selectedShelfNote,
                                    onDigit = { viewModel.onKeypadDigit(it) },
                                    onBackspace = { viewModel.onKeypadBackspace() },
                                    onClear = { viewModel.onKeypadClear() },
                                    onToggleMode = { viewModel.toggleExpInputMode() },
                                    onToggleContinuous = { viewModel.toggleContinuousBatchMode() },
                                    onToggleShelfNote = { viewModel.toggleShelfNote(it) },
                                    onSelectYear = { viewModel.setSelectedYear(it) },
                                    onToday = { viewModel.onQuickDateToday() },
                                    onYesterday = { viewModel.onQuickDateYesterday() },
                                    onSameAsLast = { viewModel.onQuickDateSameAsLast() }
                                )
                            }
                        }
                        else -> {
                            IdleThumbActionZone(
                                todayCount = uiState.todayCommittedCount,
                                recentBatches = uiState.recentBatches,
                                onManualEntryClick = { showManualBarcodeDialog = true },
                                onRecentProductClick = { barcode -> viewModel.onManualBarcodeSubmit(barcode) }
                            )
                        }
                    }
                }
            }
        }

        // Expired Interception Modal Dialog
        if (uiState.stage is WorkflowStage.ExpiredInterceptAlert) {
            val alert = uiState.stage as WorkflowStage.ExpiredInterceptAlert
            ExpiredInterceptDialog(
                alert = alert,
                onForceCommit = { viewModel.commitInputDate(alert.prodDate, forceCommit = true) },
                onDismiss = { viewModel.dismissExpiredAlert() }
            )
        }

        // Fullscreen Image Viewer Dialog
        if (isViewingProductImage && currentImageFile != null && currentBarcode != null) {
            FullscreenImageViewerDialog(
                imageFile = currentImageFile,
                title = currentDisplayName,
                subtitle = "条码: $currentBarcode",
                imageVersion = uiState.imageVersion,
                onDismiss = { isViewingProductImage = false },
                onRetake = {
                    isViewingProductImage = false
                    isPhotoCaptureMode = true
                }
            )
        }

        // Quick Edit Product Name Dialog
        if (showEditNameDialog) {
            AlertDialog(
                onDismissRequest = { showEditNameDialog = false },
                title = { Text("修改商品名称") },
                text = {
                    OutlinedTextField(
                        value = currentEditingName,
                        onValueChange = { currentEditingName = it },
                        label = { Text("商品名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.updateCurrentProductName(currentEditingName)
                            showEditNameDialog = false
                        }
                    ) {
                        Text("保存")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showEditNameDialog = false }) {
                        Text("取消")
                    }
                }
            )
        }

        // In-place Shelf-Life & Zone Edit Dialog for WaitProdDate
        if (showEditProductMetaDialog && uiState.stage is WorkflowStage.WaitProdDate) {
            val prod = (uiState.stage as WorkflowStage.WaitProdDate).product
            QuickEditProductMetaDialog(
                product = prod,
                onDismiss = { showEditProductMetaDialog = false },
                onSave = { zone, value, unit ->
                    viewModel.updateCurrentProductShelfLifeAndZone(zone, value, unit)
                    showEditProductMetaDialog = false
                }
            )
        }

        // Manual Barcode / Product Search Dialog
        if (showManualBarcodeDialog) {
            ManualBarcodeSearchDialog(
                allProducts = allProducts,
                onDismiss = { showManualBarcodeDialog = false },
                onSelectBarcode = { barcode ->
                    showManualBarcodeDialog = false
                    viewModel.onManualBarcodeSubmit(barcode)
                }
            )
        }

        // Shelf Zone Picker Dialog
        if (showZonePickerDialog) {
            ZonePickerDialog(
                currentZone = uiState.selectedZone,
                onDismiss = { showZonePickerDialog = false },
                onSelectZone = { zone ->
                    viewModel.setSelectedZone(zone)
                    showZonePickerDialog = false
                }
            )
        }

        // Custom Shelf Life Dialog
        if (showCustomShelfLifeDialog) {
            CustomShelfLifeDialog(
                onDismiss = { showCustomShelfLifeDialog = false },
                onConfirm = { value, unit ->
                    showCustomShelfLifeDialog = false
                    viewModel.onQuickArchiveSelect(value, unit)
                }
            )
        }
    }
}

@Composable
private fun ProductThumbnailButton(
    imageRequest: ImageRequest?,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(46.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp)
    ) {
        if (imageRequest != null) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = "商品实物照 (点击放大/重拍)",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(14.dp),
                    shape = RoundedCornerShape(topStart = 4.dp),
                    color = Color.Black.copy(alpha = 0.6f)
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.padding(1.dp)
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = "拍实物",
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text("拍实物", fontSize = 8.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun QuickEditProductMetaDialog(
    product: ProductEntity,
    onDismiss: () -> Unit,
    onSave: (String, Int, ShelfLifeUnit) -> Unit
) {
    var selectedZone by remember { mutableStateOf(product.categoryZone) }
    var valueText by remember { mutableStateOf(product.shelfLifeValue.toString()) }
    var selectedUnit by remember { mutableStateOf(product.shelfLifeUnit) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("快速调整保质期与货架分区", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(product.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

                Text("货架分区:", fontSize = 12.sp, color = Color.Gray)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    lazyListItems(PRESET_SHELF_ZONES) { zone ->
                        val isSel = selectedZone == zone
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSel) ShelfGuardGreen else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clickable { selectedZone = zone }
                        ) {
                            Text(
                                text = zone,
                                color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
                                fontSize = 12.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                if (selectedUnit != ShelfLifeUnit.EXP_ONLY) {
                    OutlinedTextField(
                        value = valueText,
                        onValueChange = { valueText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("保质期") },
                        placeholder = { Text("请输入数字") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "天" to ShelfLifeUnit.DAY,
                        "月" to ShelfLifeUnit.MONTH,
                        "年" to ShelfLifeUnit.YEAR,
                        "仅到期" to ShelfLifeUnit.EXP_ONLY
                    ).forEach { (label, unit) ->
                        val isSel = selectedUnit == unit
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSel) ShelfGuardGreen else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clickable { selectedUnit = unit }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val num = valueText.toIntOrNull() ?: product.shelfLifeValue
            Button(
                onClick = {
                    val safeVal = if (selectedUnit == ShelfLifeUnit.EXP_ONLY) 0 else num.coerceAtLeast(1)
                    onSave(selectedZone, safeVal, selectedUnit)
                }
            ) {
                Text("保存生效")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun IdleThumbActionZone(
    todayCount: Int,
    recentBatches: List<BatchWithProduct>,
    onManualEntryClick: () -> Unit,
    onRecentProductClick: (String) -> Unit
) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ShelfGuardGreen.copy(alpha = 0.12f),
                modifier = Modifier.height(44.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = ShelfGuardGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "今日已录 $todayCount 批",
                        color = ShelfGuardGreen,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }

            Button(
                onClick = onManualEntryClick,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
            ) {
                Icon(Icons.Default.Keyboard, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("手动输条码 / 搜商品", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        if (recentBatches.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "对准条码即可扫码，或点击上方手动输入",
                    textAlign = TextAlign.Center,
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else {
            Text(
                text = "最近录入流水 (点击商品可再录一批):",
                style = MaterialTheme.typography.labelSmall,
                color = Color.Gray
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                lazyListItems(recentBatches, key = { it.batch.batchId }) { item ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onRecentProductClick(item.product.barcode) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.product.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "到期: ${item.batch.expiryDate}  ·  ${item.product.categoryZone}${if (item.batch.shelfNote.isNotBlank()) " (${item.batch.shelfNote})" else ""}",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color.Gray
                                )
                            }
                            Text(
                                text = timeFormatter.format(Date(item.batch.createdAt)),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualBarcodeSearchDialog(
    allProducts: List<ProductEntity>,
    onDismiss: () -> Unit,
    onSelectBarcode: (String) -> Unit
) {
    var input by remember { mutableStateOf("") }
    val matchedProducts = remember(input, allProducts) {
        val q = input.trim()
        if (q.isEmpty()) allProducts.take(6)
        else allProducts.filter {
            it.barcode.contains(q, ignoreCase = true) || it.name.contains(q, ignoreCase = true)
        }.take(8)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("手动输入条码 / 搜商品", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("条码或品名") },
                    placeholder = { Text("支持后4位搜索") },
                    supportingText = { Text("可输入完整条码、后4位或商品名称") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (input.isNotEmpty()) {
                            IconButton(onClick = { input = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "清除", modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (matchedProducts.isNotEmpty()) {
                    Text("匹配到的店内商品 (点击直接录入):", fontSize = 11.sp, color = Color.Gray)
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        lazyListItems(matchedProducts, key = { it.barcode }) { prod ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectBarcode(prod.barcode) }
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                    Text(prod.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    BarcodeTailText(barcode = prod.barcode)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (input.isNotBlank()) onSelectBarcode(input.trim()) },
                enabled = input.isNotBlank()
            ) {
                Text("直接按此条码录入")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun ZonePickerDialog(
    currentZone: String,
    onDismiss: () -> Unit,
    onSelectZone: (String) -> Unit
) {
    var customZone by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("选择当前分区", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                InfoIconButton(
                    title = "分区说明",
                    message = "选择分区后，接下来扫码新建的商品会自动归入该分区，便于后续按区查看和巡检。"
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(176.dp)
                ) {
                    items(PRESET_SHELF_ZONES) { zone ->
                        val selected = zone == currentZone
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) ShelfGuardGreen else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .height(38.dp)
                                .clickable { onSelectZone(zone) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = zone,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customZone,
                        onValueChange = { customZone = it },
                        label = { Text("自定义分区") },
                        placeholder = { Text("如 A区03架") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { if (customZone.isNotBlank()) onSelectZone(customZone.trim()) },
                        enabled = customZone.isNotBlank(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text("使用")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
private fun CustomShelfLifeDialog(
    onDismiss: () -> Unit,
    onConfirm: (Int, ShelfLifeUnit) -> Unit
) {
    var valueText by remember { mutableStateOf("") }
    var selectedUnit by remember { mutableStateOf(ShelfLifeUnit.DAY) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义商品保质期", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("保质期数值") },
                    placeholder = { Text("如 21、45、120") },
                    supportingText = { Text("输入数字后在下方选择单位") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Pair("天", ShelfLifeUnit.DAY),
                        Pair("个月", ShelfLifeUnit.MONTH),
                        Pair("年", ShelfLifeUnit.YEAR)
                    ).forEach { (label, unit) ->
                        val isSel = selectedUnit == unit
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSel) ShelfGuardGreen else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clickable { selectedUnit = unit }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val num = valueText.toIntOrNull()
            Button(
                onClick = { if (num != null && num > 0) onConfirm(num, selectedUnit) },
                enabled = num != null && num > 0
            ) {
                Text("确认建档")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun QuickArchiveShelfLifeSelector(
    onSelect: (Int, ShelfLifeUnit) -> Unit,
    onCustomClick: () -> Unit
) {
    val options = listOf(
        Pair("7天", Pair(7, ShelfLifeUnit.DAY)),
        Pair("14天", Pair(14, ShelfLifeUnit.DAY)),
        Pair("21天", Pair(21, ShelfLifeUnit.DAY)),
        Pair("30天", Pair(30, ShelfLifeUnit.DAY)),
        Pair("45天", Pair(45, ShelfLifeUnit.DAY)),
        Pair("3个月", Pair(3, ShelfLifeUnit.MONTH)),
        Pair("6个月", Pair(6, ShelfLifeUnit.MONTH)),
        Pair("9个月", Pair(9, ShelfLifeUnit.MONTH)),
        Pair("12个月", Pair(12, ShelfLifeUnit.MONTH)),
        Pair("18个月", Pair(18, ShelfLifeUnit.MONTH)),
        Pair("24个月", Pair(24, ShelfLifeUnit.MONTH)),
        Pair("36个月", Pair(36, ShelfLifeUnit.MONTH)),
        Pair("仅录到期日", Pair(0, ShelfLifeUnit.EXP_ONLY))
    )

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(
            text = "快速设定该商品保质期 (一键录入):",
            style = MaterialTheme.typography.labelMedium,
            color = Color.Gray
        )
        Spacer(modifier = Modifier.height(6.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(options) { (label, config) ->
                Button(
                    onClick = { onSelect(config.first, config.second) },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ShelfGuardGreen),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(text = label, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                }
            }
            item {
                OutlinedButton(
                    onClick = onCustomClick,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(text = "自定义", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun OcrDateConfirmationPanel(
    confirmation: PendingOcrDateConfirmation,
    product: ProductEntity,
    onSelectCandidate: (ParsedDateCandidate) -> Unit,
    onAdjustDays: (Long) -> Unit,
    onToggleDateType: (Boolean) -> Unit,
    onRescan: () -> Unit,
    onEditManually: () -> Unit,
    onConfirm: () -> Unit
) {
    val today = remember { LocalDate.now() }
    val expiryDate = remember(confirmation.selectedDate, confirmation.isExpiryDate, product) {
        if (confirmation.isExpiryDate) {
            confirmation.selectedDate
        } else {
            ExpiryCalculator.calculateExpiryDate(
                confirmation.selectedDate,
                product.shelfLifeValue,
                product.shelfLifeUnit
            )
        }
    }
    val daysRemaining = remember(expiryDate, today) {
        ChronoUnit.DAYS.between(today, expiryDate)
    }
    val statusColor = when {
        daysRemaining <= 0 -> ExpiredRed
        daysRemaining <= product.warningDaysBefore -> WarningOrange
        daysRemaining <= product.discountDaysBefore -> PromoAmberText
        else -> ShelfGuardGreen
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 1. Cropped ink-jet ROI preview strip for immediate visual verification
        val previewBmp = confirmation.roiPreviewBitmap
        if (previewBmp != null && !previewBmp.isRecycled) {
            val imageBitmap = remember(previewBmp) { previewBmp.asImageBitmap() }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF12161A)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = "喷码原图对照",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    shape = RoundedCornerShape(bottomEnd = 6.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier.align(Alignment.TopStart)
                ) {
                    Text(
                        text = "喷码原图",
                        color = Color.LightGray,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }

        // 2. Dual-date candidate switcher (shown when both production & expiry dates are detected)
        if (confirmation.candidates.size >= 2) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                lazyListItems(confirmation.candidates, key = { it.date.toString() }) { candidate ->
                    val isSelected = candidate.date == confirmation.selectedDate
                    val roleTag = when (candidate.dateType) {
                        OcrDateType.PRODUCTION -> "产日"
                        OcrDateType.EXPIRY -> "到期"
                        OcrDateType.UNKNOWN -> "候选"
                    }
                    val chipAccent = if (candidate.dateType == OcrDateType.EXPIRY) WarningOrange else ShelfGuardGreen
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) chipAccent else MaterialTheme.colorScheme.surfaceVariant,
                        border = if (isSelected) null else BorderStroke(1.dp, chipAccent.copy(alpha = 0.4f)),
                        modifier = Modifier.clickable { onSelectCandidate(candidate) }
                    ) {
                        Text(
                            text = "${candidate.date} · $roleTag",
                            color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // 3. Large recognized date + quick -1/+1 day adjust
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { onAdjustDays(-1) },
                modifier = Modifier.height(36.dp),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
            ) {
                Text("-1天", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = confirmation.selectedDate.toString(),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = if (confirmation.isExpiryDate) WarningOrange else MaterialTheme.colorScheme.primary
                )
            }

            OutlinedButton(
                onClick = { onAdjustDays(1) },
                modifier = Modifier.height(36.dp),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
            ) {
                Text("+1天", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        // 4. Segmented [生产日期 | 到期日期] toggle + intelligent type hint
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (!confirmation.isExpiryDate) ShelfGuardGreen else Color.Transparent)
                        .clickable { onToggleDateType(false) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "生产日期",
                        fontSize = 13.sp,
                        fontWeight = if (!confirmation.isExpiryDate) FontWeight.Bold else FontWeight.Medium,
                        color = if (!confirmation.isExpiryDate) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (confirmation.isExpiryDate) WarningOrange else Color.Transparent)
                        .clickable { onToggleDateType(true) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "到期日期",
                        fontSize = 13.sp,
                        fontWeight = if (confirmation.isExpiryDate) FontWeight.Bold else FontWeight.Medium,
                        color = if (confirmation.isExpiryDate) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (!confirmation.typeHint.isNullOrBlank()) {
            Text(
                text = "💡 ${confirmation.typeHint}",
                fontSize = 11.sp,
                color = if (confirmation.isExpiryDate) WarningOrange else MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // 5. Real-time calculated expiry & remaining days banner
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = statusColor.copy(alpha = 0.13f),
            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            val shelfDesc = if (confirmation.isExpiryDate || product.shelfLifeUnit == ShelfLifeUnit.EXP_ONLY) {
                "直接按到期日录入"
            } else {
                val unitStr = when (product.shelfLifeUnit) {
                    ShelfLifeUnit.DAY -> "天"
                    ShelfLifeUnit.MONTH -> "个月"
                    ShelfLifeUnit.YEAR -> "年"
                    ShelfLifeUnit.EXP_ONLY -> ""
                }
                "保质期 ${product.shelfLifeValue}$unitStr"
            }
            val remainText = if (daysRemaining <= 0) "已超期 ${-daysRemaining} 天" else "剩 $daysRemaining 天"
            Text(
                text = "$shelfDesc → 到期 $expiryDate · $remainText",
                color = statusColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }

        Spacer(modifier = Modifier.weight(1f, fill = false))

        // 6. Thumb-friendly bottom action row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onRescan,
                modifier = Modifier
                    .weight(0.85f)
                    .height(44.dp),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 6.dp)
            ) {
                Text("重扫", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            OutlinedButton(
                onClick = onEditManually,
                modifier = Modifier
                    .weight(0.85f)
                    .height(44.dp),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 6.dp)
            ) {
                Text("手改", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .weight(1.5f)
                    .height(44.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ShelfGuardGreen),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Text("✓ 确认录入", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun KeypadActionZone(
    selectedYear: Int,
    isExpMode: Boolean,
    isContinuousMode: Boolean,
    lastCommittedDate: LocalDate?,
    selectedShelfNote: String,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onToggleMode: () -> Unit,
    onToggleContinuous: () -> Unit,
    onToggleShelfNote: (String) -> Unit,
    onSelectYear: (Int) -> Unit,
    onToday: () -> Unit,
    onYesterday: () -> Unit,
    onSameAsLast: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        // Row 1: Quick date shortcuts + Segmented [产日 | 到期] mode toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onSameAsLast,
                enabled = lastCommittedDate != null,
                modifier = Modifier.weight(1.05f).height(38.dp),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) {
                val label = if (lastCommittedDate != null) {
                    "同上 ${lastCommittedDate.monthValue}/${lastCommittedDate.dayOfMonth}"
                } else {
                    "同上件"
                }
                Text(label, maxLines = 1, fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = onToday,
                modifier = Modifier.weight(0.85f).height(38.dp),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) {
                Text("今天", maxLines = 1, fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = onYesterday,
                modifier = Modifier.weight(0.85f).height(38.dp),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) {
                Text("昨天", maxLines = 1, fontSize = 12.sp)
            }

            // Segmented toggle pill: [产日 | 到期] (Amber highlight ONLY when EXP mode is active!)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .weight(1.25f)
                    .height(38.dp)
                    .clickable { onToggleMode() }
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (!isExpMode) MaterialTheme.colorScheme.surface else Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "产日",
                            fontSize = 12.sp,
                            fontWeight = if (!isExpMode) FontWeight.Bold else FontWeight.Normal,
                            color = if (!isExpMode) MaterialTheme.colorScheme.primary else Color.Gray
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isExpMode) WarningOrange else Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "到期",
                            fontSize = 12.sp,
                            fontWeight = if (isExpMode) FontWeight.Bold else FontWeight.Normal,
                            color = if (isExpMode) Color.White else Color.Gray
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Row 2: Year pills + Optional Shelf Position Note + Continuous Mode toggle
        val currentYear = remember { LocalDate.now().year }
        val years = listOf(currentYear, currentYear - 1, currentYear - 2)
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                lazyListItems(years) { yr ->
                    val isSelected = selectedYear == yr
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.clickable { onSelectYear(yr) }
                    ) {
                        Text(
                            text = if (yr == currentYear) "${yr}今" else "$yr",
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
                lazyListItems(PRESET_SHELF_NOTES) { note ->
                    val isNoteSel = selectedShelfNote == note
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isNoteSel) WarningOrange.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.clickable { onToggleShelfNote(note) }
                    ) {
                        Text(
                            text = note,
                            fontSize = 10.sp,
                            fontWeight = if (isNoteSel) FontWeight.Bold else FontWeight.Normal,
                            color = if (isNoteSel) WarningOrange else Color.Gray,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isContinuousMode) ShelfGuardGreen else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.clickable { onToggleContinuous() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Repeat,
                        contentDescription = null,
                        tint = if (isContinuousMode) Color.White else Color.Gray,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = if (isContinuousMode) "连录:开" else "连录",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isContinuousMode) Color.White else Color.Gray
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // 3x4 large numeric keypad
        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("CLEAR", "0", "BACKSPACE")
        )

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    row.forEach { key ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable {
                                    when (key) {
                                        "CLEAR" -> onClear()
                                        "BACKSPACE" -> onBackspace()
                                        else -> onDigit(key[0])
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            when (key) {
                                "CLEAR" -> Text("清空", fontSize = 17.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                                "BACKSPACE" -> Icon(imageVector = Icons.Default.Backspace, contentDescription = "退格", tint = Color.Gray)
                                else -> Text(text = key, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpiredInterceptDialog(
    alert: WorkflowStage.ExpiredInterceptAlert,
    onForceCommit: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f)),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .padding(16.dp),
            colors = CardDefaults.cardColors(containerColor = ExpiredRedContainer),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = "警报",
                    tint = ExpiredRed,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "🚨 临期/过期严重拦截",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = ExpiredRed
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "商品: ${alert.product.name}",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = "计算到期日: ${alert.expiryDate} (已超期 ${-alert.daysRemaining} 天)",
                    color = ExpiredRed,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("放弃并重扫")
                    }
                    Button(
                        onClick = onForceCommit,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = ExpiredRed)
                    ) {
                        Text("强制录入")
                    }
                }
            }
        }
    }
}
