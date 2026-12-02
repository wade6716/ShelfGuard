package com.shelfguard.app.ui.scanner

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shelfguard.app.core.auth.UserSessionManager
import com.shelfguard.app.core.config.ThresholdConfigManager
import com.shelfguard.app.core.feedback.FeedbackManager
import com.shelfguard.app.core.feedback.FeedbackMode
import com.shelfguard.app.core.feedback.FeedbackSpeechFormatter
import com.shelfguard.app.core.image.ImageStorageManager
import com.shelfguard.app.core.util.BlindKeypadParser
import com.shelfguard.app.core.util.CurrentDateProvider
import com.shelfguard.app.core.util.DateParseResult
import com.shelfguard.app.core.util.ExpiryCalculator
import com.shelfguard.app.core.util.OcrDateType
import com.shelfguard.app.core.util.ParsedDateCandidate
import com.shelfguard.app.core.util.ProductionDateParser
import com.shelfguard.app.data.local.entity.BatchEntity
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import com.shelfguard.app.data.remote.BarcodeLookupApi
import com.shelfguard.app.data.remote.ProductLookupResult
import com.shelfguard.app.data.repository.BatchCommitResult
import com.shelfguard.app.data.repository.ShelfRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

sealed interface WorkflowStage {
    data object IdleWaitBarcode : WorkflowStage
    data class ProcessingBarcode(val barcode: String) : WorkflowStage
    data class QuickArchiveNewSku(
        val barcode: String,
        val suggestedName: String,
        val imagePath: String? = null
    ) : WorkflowStage
    data class WaitProdDate(val product: ProductEntity, val existingActiveBatches: List<BatchEntity>) : WorkflowStage
    data class ExpiredInterceptAlert(
        val product: ProductEntity,
        val prodDate: LocalDate,
        val expiryDate: LocalDate,
        val daysRemaining: Long
    ) : WorkflowStage
}

data class PendingOcrDateConfirmation(
    val selectedDate: LocalDate,
    val isExpiryDate: Boolean,
    val rawSnippet: String = "",
    val typeHint: String? = null,
    val candidates: List<ParsedDateCandidate> = emptyList(),
    val roiPreviewBitmap: Bitmap? = null
)

data class ScannerUiState(
    val stage: WorkflowStage = WorkflowStage.IdleWaitBarcode,
    val typedDigits: String = "",
    val livePreviewExpiry: LocalDate? = null,
    val livePreviewDaysRemaining: Long? = null,
    val selectedYear: Int = LocalDate.now().year,
    val isExpOnlyInputMode: Boolean = false,
    val isTorchOn: Boolean = false,
    val selectedZone: String = "默认货架",
    val selectedShelfNote: String = "",
    val isContinuousBatchMode: Boolean = false,
    val todayCommittedCount: Int = 0,
    val recentBatches: List<com.shelfguard.app.data.local.entity.BatchWithProduct> = emptyList(),
    val lastCommittedDate: LocalDate? = null,
    val undoSnackbarMessage: String? = null,
    val undoCommitTier: ExpiryCalculator.ExpiryTier = ExpiryCalculator.ExpiryTier.NORMAL,
    val lastUndoSnapshot: BatchCommitResult? = null,
    val imageVersion: Long = System.currentTimeMillis(),
    val pendingOcrConfirmation: PendingOcrDateConfirmation? = null,
    val isOcrPausedForManualEdit: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ScannerViewModel @Inject constructor(
    private val repository: ShelfRepository,
    private val feedbackManager: FeedbackManager,
    private val barcodeLookupApi: BarcodeLookupApi,
    private val imageStorageManager: ImageStorageManager,
    private val thresholdConfigManager: ThresholdConfigManager,
    private val userSessionManager: UserSessionManager,
    private val currentDateProvider: CurrentDateProvider
) : ViewModel() {

    private val _uiState = MutableStateFlow(ScannerUiState())
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    val allProductsFlow = repository.getAllProductsFlow()
    val feedbackModeFlow: StateFlow<FeedbackMode> = feedbackManager.feedbackModeFlow

    private var debounceCommitJob: Job? = null
    private var undoDismissJob: Job? = null
    private val isHandlingBarcode = AtomicBoolean(false)
    private val pendingAutoCapturedImages = ConcurrentHashMap<String, String>()

    init {
        viewModelScope.launch {
            repository.getRecentBatchesWithProductFlow(5).collect { list ->
                _uiState.update { it.copy(recentBatches = list) }
            }
        }
        viewModelScope.launch {
            currentDateProvider.startOfDayMillisFlow()
                .flatMapLatest { startOfDayMillis ->
                    repository.getTodayCommittedCountFlow(startOfDayMillis)
                }
                .collect { count ->
                    _uiState.update { it.copy(todayCommittedCount = count) }
                }
        }
    }

    fun cycleFeedbackMode() {
        feedbackManager.cycleFeedbackMode()
    }

    fun playKeyTap() {
        feedbackManager.playKeyTap()
    }

    fun setSelectedZone(zone: String) {
        _uiState.update { it.copy(selectedZone = zone) }
    }

    fun toggleShelfNote(note: String) {
        _uiState.update { state ->
            val next = if (state.selectedShelfNote == note) "" else note
            state.copy(selectedShelfNote = next)
        }
    }

    fun toggleContinuousBatchMode() {
        _uiState.update { it.copy(isContinuousBatchMode = !it.isContinuousBatchMode) }
    }

    fun onManualBarcodeSubmit(barcode: String) {
        val trimmed = barcode.trim()
        if (trimmed.isNotEmpty()) {
            onBarcodeScanned(trimmed)
        }
    }

    fun onBarcodeScanned(barcode: String) {
        val currentStage = _uiState.value.stage
        if (currentStage !is WorkflowStage.IdleWaitBarcode) {
            return
        }

        if (!isHandlingBarcode.compareAndSet(false, true)) {
            return
        }

        feedbackManager.playBarcodeBeep()
        _uiState.update {
            it.copy(
                stage = WorkflowStage.ProcessingBarcode(barcode),
                livePreviewExpiry = null,
                livePreviewDaysRemaining = null,
                pendingOcrConfirmation = null,
                isOcrPausedForManualEdit = false
            )
        }

        viewModelScope.launch {
            try {
                val existingProduct = repository.getProduct(barcode)
                if (existingProduct != null) {
                    var currentProduct: ProductEntity = existingProduct
                    val pendingImagePath = pendingAutoCapturedImages.remove(barcode)
                    if (pendingImagePath != null &&
                        (currentProduct.imagePath.isNullOrBlank() || !imageStorageManager.hasImage(currentProduct.imagePath))
                    ) {
                        try {
                            repository.updateProductImage(barcode, pendingImagePath)
                            currentProduct = currentProduct.copy(imagePath = pendingImagePath)
                            _uiState.update { it.copy(imageVersion = System.currentTimeMillis()) }
                        } catch (_: Throwable) {}
                    }

                    val activeBatches = repository.getActiveBatchesForBarcodeSync(barcode)
                    feedbackManager.speakBarcodeScannedExisting(
                        isExpOnly = currentProduct.shelfLifeUnit == ShelfLifeUnit.EXP_ONLY
                    )
                    _uiState.update {
                        it.copy(
                            stage = WorkflowStage.WaitProdDate(currentProduct, activeBatches),
                            typedDigits = "",
                            livePreviewExpiry = null,
                            livePreviewDaysRemaining = null,
                            isExpOnlyInputMode = currentProduct.shelfLifeUnit == ShelfLifeUnit.EXP_ONLY
                        )
                    }
                } else {
                    try {
                        val session = userSessionManager.getSession()
                        when (val lookupResult = barcodeLookupApi.lookupProduct(
                            barcode = barcode,
                            storeId = session.storeId,
                            sessionToken = session.sessionToken
                        )) {
                            is ProductLookupResult.FullProduct -> {
                                val capturedPath = pendingAutoCapturedImages.remove(barcode)
                                val product = if (lookupResult.product.imagePath.isNullOrBlank() && capturedPath != null) {
                                    lookupResult.product.copy(imagePath = capturedPath)
                                } else {
                                    lookupResult.product
                                }
                                repository.upsertProductWithOutbox(product)
                                feedbackManager.speakBarcodeScannedExisting(
                                    isExpOnly = product.shelfLifeUnit == ShelfLifeUnit.EXP_ONLY
                                )
                                _uiState.update {
                                    it.copy(
                                        stage = WorkflowStage.WaitProdDate(product, emptyList()),
                                        typedDigits = "",
                                        livePreviewExpiry = null,
                                        livePreviewDaysRemaining = null,
                                        isExpOnlyInputMode = product.shelfLifeUnit == ShelfLifeUnit.EXP_ONLY
                                    )
                                }
                            }
                            is ProductLookupResult.NameOnly -> {
                                val capturedPath = pendingAutoCapturedImages.remove(barcode)
                                feedbackManager.speakBarcodeScannedNewSku()
                                _uiState.update {
                                    it.copy(
                                        stage = WorkflowStage.QuickArchiveNewSku(
                                            barcode = barcode,
                                            suggestedName = lookupResult.name,
                                            imagePath = capturedPath
                                        ),
                                        typedDigits = ""
                                    )
                                }
                            }
                            ProductLookupResult.NotFound -> {
                                val capturedPath = pendingAutoCapturedImages.remove(barcode)
                                feedbackManager.speakBarcodeScannedNewSku()
                                _uiState.update {
                                    it.copy(
                                        stage = WorkflowStage.QuickArchiveNewSku(
                                            barcode = barcode,
                                            suggestedName = "待命名商品 ($barcode)",
                                            imagePath = capturedPath
                                        ),
                                        typedDigits = ""
                                    )
                                }
                            }
                        }
                    } catch (_: Throwable) {
                        val capturedPath = pendingAutoCapturedImages.remove(barcode)
                        feedbackManager.speakBarcodeScannedNewSku()
                        _uiState.update {
                            it.copy(
                                stage = WorkflowStage.QuickArchiveNewSku(
                                    barcode = barcode,
                                    suggestedName = "待命名商品 ($barcode)",
                                    imagePath = capturedPath
                                ),
                                typedDigits = ""
                            )
                        }
                    }
                }
            } finally {
                isHandlingBarcode.set(false)
            }
        }
    }

    /**
     * Handles background frame capture off the critical scan path:
     * skips compression & disk I/O completely when the SKU already has a local photo.
     */
    fun onBarcodeFrameCaptured(barcode: String, bitmap: Bitmap) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val existingProduct = repository.getProduct(barcode)
                if (existingProduct != null &&
                    !existingProduct.imagePath.isNullOrBlank() &&
                    imageStorageManager.hasImage(existingProduct.imagePath)
                ) {
                    return@launch
                }

                val relativePath = imageStorageManager.saveProductImage(barcode, bitmap)
                val latestProduct = repository.getProduct(barcode)
                if (latestProduct != null) {
                    if (latestProduct.imagePath.isNullOrBlank() || !imageStorageManager.hasImage(latestProduct.imagePath)) {
                        repository.updateProductImage(barcode, relativePath)
                        val newVersion = System.currentTimeMillis()
                        _uiState.update { state ->
                            val updatedStage = when (val st = state.stage) {
                                is WorkflowStage.WaitProdDate -> if (st.product.barcode == barcode) {
                                    st.copy(product = st.product.copy(imagePath = relativePath))
                                } else st
                                is WorkflowStage.ExpiredInterceptAlert -> if (st.product.barcode == barcode) {
                                    st.copy(product = st.product.copy(imagePath = relativePath))
                                } else st
                                else -> st
                            }
                            state.copy(stage = updatedStage, imageVersion = newVersion)
                        }
                    }
                } else {
                    pendingAutoCapturedImages[barcode] = relativePath
                    val newVersion = System.currentTimeMillis()
                    var attachedToUi = false
                    _uiState.update { state ->
                        val st = state.stage
                        if (st is WorkflowStage.QuickArchiveNewSku && st.barcode == barcode) {
                            attachedToUi = true
                            state.copy(
                                stage = st.copy(imagePath = st.imagePath ?: relativePath),
                                imageVersion = newVersion
                            )
                        } else {
                            state
                        }
                    }
                    if (attachedToUi) {
                        pendingAutoCapturedImages.remove(barcode)
                    }
                }
            } catch (_: Throwable) {
            } finally {
                try {
                    if (!bitmap.isRecycled) {
                        bitmap.recycle()
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun onQuickArchiveSelect(shelfLifeValue: Int, shelfLifeUnit: ShelfLifeUnit) {
        val currentStage = _uiState.value.stage as? WorkflowStage.QuickArchiveNewSku ?: return
        val resolvedImagePath = currentStage.imagePath ?: pendingAutoCapturedImages.remove(currentStage.barcode)
        viewModelScope.launch {
            val thresholds = thresholdConfigManager.getThresholdsForProduct(shelfLifeValue, shelfLifeUnit)
            val newProduct = ProductEntity(
                barcode = currentStage.barcode,
                name = currentStage.suggestedName,
                spec = "",
                categoryZone = _uiState.value.selectedZone,
                shelfLifeValue = shelfLifeValue,
                shelfLifeUnit = shelfLifeUnit,
                warningDaysBefore = thresholds.warningDaysBefore,
                discountDaysBefore = thresholds.discountDaysBefore,
                imagePath = resolvedImagePath,
                storeId = userSessionManager.getStoreId(),
                updatedAt = System.currentTimeMillis(),
                syncStatus = 1
            )
            repository.upsertProductWithOutbox(newProduct)
            feedbackManager.speakQuickArchiveSuccess(
                isExpOnly = shelfLifeUnit == ShelfLifeUnit.EXP_ONLY
            )

            _uiState.update {
                it.copy(
                    stage = WorkflowStage.WaitProdDate(newProduct, emptyList()),
                    typedDigits = "",
                    livePreviewExpiry = null,
                    livePreviewDaysRemaining = null,
                    isExpOnlyInputMode = shelfLifeUnit == ShelfLifeUnit.EXP_ONLY
                )
            }
        }
    }

    fun onKeypadDigit(digit: Char) {
        val currentStage = _uiState.value.stage as? WorkflowStage.WaitProdDate ?: return
        feedbackManager.playKeyTap()
        val newDigits = _uiState.value.typedDigits + digit
        _uiState.update { it.copy(typedDigits = newDigits) }

        evaluateKeypadInput(newDigits, currentStage.product)
    }

    fun onKeypadBackspace() {
        feedbackManager.playKeyTap()
        debounceCommitJob?.cancel()
        _uiState.update {
            if (it.typedDigits.isNotEmpty()) {
                it.copy(
                    typedDigits = it.typedDigits.dropLast(1),
                    livePreviewExpiry = null,
                    livePreviewDaysRemaining = null
                )
            } else {
                it
            }
        }
    }

    fun onKeypadClear() {
        feedbackManager.playKeyTap()
        debounceCommitJob?.cancel()
        _uiState.update {
            it.copy(
                typedDigits = "",
                livePreviewExpiry = null,
                livePreviewDaysRemaining = null
            )
        }
    }

    fun toggleTorch() {
        _uiState.update { it.copy(isTorchOn = !it.isTorchOn) }
    }

    fun toggleExpInputMode() {
        debounceCommitJob?.cancel()
        _uiState.update {
            it.copy(
                isExpOnlyInputMode = !it.isExpOnlyInputMode,
                livePreviewExpiry = null,
                livePreviewDaysRemaining = null
            )
        }
        val st = _uiState.value.stage as? WorkflowStage.WaitProdDate ?: return
        if (_uiState.value.typedDigits.isNotEmpty()) {
            evaluateKeypadInput(_uiState.value.typedDigits, st.product)
        }
    }

    fun onQuickDateToday() {
        debounceCommitJob?.cancel()
        commitInputDate(LocalDate.now())
    }

    fun onQuickDateYesterday() {
        debounceCommitJob?.cancel()
        commitInputDate(LocalDate.now().minusDays(1))
    }

    fun onQuickDateSameAsLast() {
        debounceCommitJob?.cancel()
        _uiState.value.lastCommittedDate?.let { lastDate ->
            commitInputDate(lastDate)
        }
    }

    fun onDateOcrDetected(result: DateParseResult, roiBitmap: Bitmap? = null) {
        val st = _uiState.value.stage as? WorkflowStage.WaitProdDate ?: return
        if (_uiState.value.pendingOcrConfirmation != null || _uiState.value.isOcrPausedForManualEdit) {
            return
        }
        debounceCommitJob?.cancel()
        feedbackManager.playOcrDetectedHint()
        feedbackManager.speakOcrDateDetected()

        val defaults = ProductionDateParser.resolveConfirmationDefaults(
            result = result,
            shelfLifeUnit = st.product.shelfLifeUnit,
            currentIsExpMode = _uiState.value.isExpOnlyInputMode
        )

        _uiState.update {
            it.copy(
                pendingOcrConfirmation = PendingOcrDateConfirmation(
                    selectedDate = defaults.selectedDate,
                    isExpiryDate = defaults.isExpiryDate,
                    rawSnippet = result.rawSnippet,
                    typeHint = defaults.typeHint,
                    candidates = defaults.candidates,
                    roiPreviewBitmap = roiBitmap
                )
            )
        }
    }

    fun setPendingOcrDateType(isExpiry: Boolean) {
        _uiState.update { state ->
            val pending = state.pendingOcrConfirmation ?: return@update state
            val updatedHint = if (!isExpiry && pending.selectedDate.isAfter(LocalDate.now().plusDays(1))) {
                "注意：所选日期晚于今天，通常应为到期日期"
            } else {
                pending.typeHint?.takeIf { !it.contains("自动") && !it.contains("归类") }
            }
            state.copy(
                pendingOcrConfirmation = pending.copy(
                    isExpiryDate = isExpiry,
                    typeHint = updatedHint
                )
            )
        }
    }

    fun selectPendingOcrCandidate(candidate: ParsedDateCandidate) {
        _uiState.update { state ->
            val pending = state.pendingOcrConfirmation ?: return@update state
            val st = state.stage as? WorkflowStage.WaitProdDate
            val nextIsExp = when {
                st?.product?.shelfLifeUnit == ShelfLifeUnit.EXP_ONLY -> true
                candidate.dateType == OcrDateType.EXPIRY -> true
                candidate.dateType == OcrDateType.PRODUCTION -> false
                candidate.date.isAfter(LocalDate.now().plusDays(1)) -> true
                else -> pending.isExpiryDate
            }
            val nextHint = candidate.reasonHint ?: when (candidate.dateType) {
                OcrDateType.EXPIRY -> "已切换为到期日期"
                OcrDateType.PRODUCTION -> "已切换为生产日期"
                OcrDateType.UNKNOWN -> null
            }
            state.copy(
                pendingOcrConfirmation = pending.copy(
                    selectedDate = candidate.date,
                    isExpiryDate = nextIsExp,
                    rawSnippet = candidate.rawSnippet.ifBlank { pending.rawSnippet },
                    typeHint = nextHint
                )
            )
        }
    }

    fun adjustPendingOcrDateByDays(deltaDays: Long) {
        _uiState.update { state ->
            val pending = state.pendingOcrConfirmation ?: return@update state
            val today = LocalDate.now()
            val minDate = today.minusYears(5)
            val maxDate = today.plusYears(4)
            val shifted = pending.selectedDate.plusDays(deltaDays)
            if (shifted.isBefore(minDate) || shifted.isAfter(maxDate)) {
                return@update state
            }
            val autoExp = if (shifted.isAfter(today.plusDays(1))) true else pending.isExpiryDate
            state.copy(
                pendingOcrConfirmation = pending.copy(
                    selectedDate = shifted,
                    isExpiryDate = autoExp
                )
            )
        }
    }

    fun confirmPendingOcrDate() {
        val pending = _uiState.value.pendingOcrConfirmation ?: return
        _uiState.update {
            it.copy(
                pendingOcrConfirmation = null,
                isOcrPausedForManualEdit = false
            )
        }
        commitInputDate(pending.selectedDate, overrideExpMode = pending.isExpiryDate)
    }

    fun dismissPendingOcrAndRescan() {
        _uiState.update {
            it.copy(
                pendingOcrConfirmation = null,
                isOcrPausedForManualEdit = false
            )
        }
    }

    fun editPendingOcrDateManually() {
        val pending = _uiState.value.pendingOcrConfirmation ?: return
        val product = (_uiState.value.stage as? WorkflowStage.WaitProdDate)?.product ?: return
        debounceCommitJob?.cancel()

        val prefillDigits = pending.selectedDate.format(DateTimeFormatter.ofPattern("yyMMdd"))
        val expiryDate = if (pending.isExpiryDate) {
            pending.selectedDate
        } else {
            ExpiryCalculator.calculateExpiryDate(pending.selectedDate, product.shelfLifeValue, product.shelfLifeUnit)
        }
        val daysRemaining = ChronoUnit.DAYS.between(LocalDate.now(), expiryDate)

        _uiState.update {
            it.copy(
                pendingOcrConfirmation = null,
                isOcrPausedForManualEdit = true,
                isExpOnlyInputMode = pending.isExpiryDate,
                typedDigits = prefillDigits,
                livePreviewExpiry = expiryDate,
                livePreviewDaysRemaining = daysRemaining
            )
        }
    }

    fun resumeDateOcr() {
        debounceCommitJob?.cancel()
        _uiState.update {
            it.copy(
                isOcrPausedForManualEdit = false,
                typedDigits = "",
                livePreviewExpiry = null,
                livePreviewDaysRemaining = null
            )
        }
    }

    fun onProductImageCaptured(bitmap: Bitmap) {
        val currentStage = _uiState.value.stage
        val barcode = when (currentStage) {
            is WorkflowStage.WaitProdDate -> currentStage.product.barcode
            is WorkflowStage.ExpiredInterceptAlert -> currentStage.product.barcode
            is WorkflowStage.QuickArchiveNewSku -> currentStage.barcode
            else -> return
        }

        viewModelScope.launch {
            val relativePath = withContext(Dispatchers.IO) {
                imageStorageManager.saveProductImage(barcode, bitmap)
            }
            repository.updateProductImage(barcode, relativePath)
            feedbackManager.playSuccessCommit()

            val newVersion = System.currentTimeMillis()
            _uiState.update { state ->
                val newStage = when (val st = state.stage) {
                    is WorkflowStage.WaitProdDate -> st.copy(product = st.product.copy(imagePath = relativePath))
                    is WorkflowStage.ExpiredInterceptAlert -> st.copy(product = st.product.copy(imagePath = relativePath))
                    is WorkflowStage.QuickArchiveNewSku -> st.copy(imagePath = relativePath)
                    else -> st
                }
                state.copy(stage = newStage, imageVersion = newVersion)
            }
        }
    }

    fun setSelectedYear(year: Int) {
        _uiState.update { it.copy(selectedYear = year) }
        val digits = _uiState.value.typedDigits
        val stage = _uiState.value.stage
        if (digits.length == 4 && stage is WorkflowStage.WaitProdDate) {
            evaluateKeypadInput(digits, stage.product)
        }
    }

    private fun evaluateKeypadInput(digits: String, product: ProductEntity) {
        debounceCommitJob?.cancel()

        val isExpMode = _uiState.value.isExpOnlyInputMode || product.shelfLifeUnit == ShelfLifeUnit.EXP_ONLY
        val selectedYear = _uiState.value.selectedYear

        val candidateDate: LocalDate? = when {
            BlindKeypadParser.isYearFirstInput(digits) -> {
                if (digits.length == 6 || digits.length >= 8) {
                    BlindKeypadParser.parse(digits, isExpMode, selectedYear)
                } else null
            }
            digits.length == 4 -> BlindKeypadParser.parse(digits, isExpMode, selectedYear)
            else -> null
        }

        if (candidateDate == null) {
            _uiState.update { it.copy(livePreviewExpiry = null, livePreviewDaysRemaining = null) }
            return
        }

        val expiryDate = if (isExpMode) {
            candidateDate
        } else {
            ExpiryCalculator.calculateExpiryDate(candidateDate, product.shelfLifeValue, product.shelfLifeUnit)
        }
        val daysRemaining = ChronoUnit.DAYS.between(LocalDate.now(), expiryDate)

        _uiState.update {
            it.copy(
                livePreviewExpiry = expiryDate,
                livePreviewDaysRemaining = daysRemaining
            )
        }

        // Brief 350ms live preview debounce so clerk sees calculated expiry and can tap Backspace if mistyped
        debounceCommitJob = viewModelScope.launch {
            delay(350)
            commitInputDate(candidateDate)
        }
    }

    fun commitInputDate(
        inputDate: LocalDate,
        forceCommit: Boolean = false,
        overrideExpMode: Boolean? = null
    ) {
        val currentStage = _uiState.value.stage
        val product = when (currentStage) {
            is WorkflowStage.WaitProdDate -> currentStage.product
            is WorkflowStage.ExpiredInterceptAlert -> currentStage.product
            else -> return
        }

        val isExpMode = overrideExpMode
            ?: (_uiState.value.isExpOnlyInputMode || product.shelfLifeUnit == ShelfLifeUnit.EXP_ONLY)
        val (prodDate, expiryDate) = if (isExpMode) {
            Pair(null, inputDate)
        } else {
            val exp = ExpiryCalculator.calculateExpiryDate(inputDate, product.shelfLifeValue, product.shelfLifeUnit)
            Pair(inputDate, exp)
        }

        val today = LocalDate.now()
        val daysRemaining = ChronoUnit.DAYS.between(today, expiryDate)

        if (!forceCommit && daysRemaining <= 0) {
            feedbackManager.playExpiredAlert()
            feedbackManager.speakExpiredAlert()
            _uiState.update {
                it.copy(
                    stage = WorkflowStage.ExpiredInterceptAlert(
                        product = product,
                        prodDate = prodDate ?: inputDate,
                        expiryDate = expiryDate,
                        daysRemaining = daysRemaining
                    ),
                    typedDigits = "",
                    livePreviewExpiry = null,
                    livePreviewDaysRemaining = null
                )
            }
            return
        }

        val (warningTrigger, discountTrigger) = ExpiryCalculator.calculateTriggerDates(
            expiryDate = expiryDate,
            warningDaysBefore = product.warningDaysBefore,
            discountDaysBefore = product.discountDaysBefore
        )

        val tier = ExpiryCalculator.determineExpiryTier(
            today = today,
            expiryDate = expiryDate,
            warningTriggerDate = warningTrigger,
            discountTriggerDate = discountTrigger
        )

        viewModelScope.launch {
            val commitResult = repository.recordBatchWithOutbox(
                barcode = product.barcode,
                productionDate = prodDate?.toString(),
                expiryDate = expiryDate.toString(),
                warningTriggerDate = warningTrigger.toString(),
                discountTriggerDate = discountTrigger.toString(),
                shelfNote = _uiState.value.selectedShelfNote
            )

            if (tier == ExpiryCalculator.ExpiryTier.ORANGE || tier == ExpiryCalculator.ExpiryTier.RED) {
                feedbackManager.playWarningAlert()
            } else {
                feedbackManager.playSuccessCommit()
            }
            feedbackManager.speakCommitTier(
                expirySpeechText = FeedbackSpeechFormatter.formatDateForSpeech(expiryDate, today),
                tier = tier,
                daysRemaining = daysRemaining
            )

            val prefix = when {
                tier == ExpiryCalculator.ExpiryTier.ORANGE -> "⚠️ 临期上货: "
                tier == ExpiryCalculator.ExpiryTier.YELLOW -> "🏷️ 打折期: "
                commitResult.wasMerged -> "已合并同批次: "
                else -> "已录入: "
            }
            val message = "$prefix${product.name} (到期 $expiryDate · 剩${daysRemaining}天)"

            val nextStage = if (_uiState.value.isContinuousBatchMode) {
                val refreshedBatches = repository.getActiveBatchesForBarcodeSync(product.barcode)
                WorkflowStage.WaitProdDate(product, refreshedBatches)
            } else {
                WorkflowStage.IdleWaitBarcode
            }

            _uiState.update {
                it.copy(
                    stage = nextStage,
                    typedDigits = "",
                    livePreviewExpiry = null,
                    livePreviewDaysRemaining = null,
                    selectedShelfNote = "",
                    lastCommittedDate = inputDate,
                    undoSnackbarMessage = message,
                    undoCommitTier = tier,
                    lastUndoSnapshot = commitResult,
                    pendingOcrConfirmation = null,
                    isOcrPausedForManualEdit = false
                )
            }

            undoDismissJob?.cancel()
            undoDismissJob = viewModelScope.launch {
                delay(4000)
                _uiState.update { it.copy(undoSnackbarMessage = null, lastUndoSnapshot = null) }
            }
        }
    }

    fun undoLastCommit() {
        val snapshot = _uiState.value.lastUndoSnapshot ?: return
        undoDismissJob?.cancel()
        viewModelScope.launch {
            repository.rollbackBatchCommit(snapshot)
            _uiState.update { state ->
                val refreshedStage = when (val st = state.stage) {
                    is WorkflowStage.WaitProdDate -> {
                        val updatedBatches = repository.getActiveBatchesForBarcodeSync(st.product.barcode)
                        st.copy(existingActiveBatches = updatedBatches)
                    }
                    else -> st
                }
                state.copy(
                    stage = refreshedStage,
                    undoSnackbarMessage = "已撤销上次录入",
                    undoCommitTier = ExpiryCalculator.ExpiryTier.NORMAL,
                    lastUndoSnapshot = null
                )
            }
            delay(1500)
            _uiState.update { it.copy(undoSnackbarMessage = null) }
        }
    }

    fun resetToIdle() {
        debounceCommitJob?.cancel()
        isHandlingBarcode.set(false)
        _uiState.update {
            it.copy(
                stage = WorkflowStage.IdleWaitBarcode,
                typedDigits = "",
                livePreviewExpiry = null,
                livePreviewDaysRemaining = null,
                isExpOnlyInputMode = false,
                pendingOcrConfirmation = null,
                isOcrPausedForManualEdit = false
            )
        }
    }

    fun updateCurrentProductName(newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val currentStage = _uiState.value.stage
        when (currentStage) {
            is WorkflowStage.WaitProdDate -> {
                val updatedProduct = currentStage.product.copy(name = trimmed)
                _uiState.update { it.copy(stage = currentStage.copy(product = updatedProduct)) }
                viewModelScope.launch {
                    repository.updateProductName(currentStage.product.barcode, trimmed)
                }
            }
            is WorkflowStage.ExpiredInterceptAlert -> {
                val updatedProduct = currentStage.product.copy(name = trimmed)
                _uiState.update { it.copy(stage = currentStage.copy(product = updatedProduct)) }
                viewModelScope.launch {
                    repository.updateProductName(currentStage.product.barcode, trimmed)
                }
            }
            is WorkflowStage.QuickArchiveNewSku -> {
                _uiState.update { it.copy(stage = currentStage.copy(suggestedName = trimmed)) }
            }
            else -> {}
        }
    }

    fun updateCurrentProductShelfLifeAndZone(zone: String, value: Int, unit: ShelfLifeUnit) {
        val st = _uiState.value.stage as? WorkflowStage.WaitProdDate ?: return
        viewModelScope.launch {
            val updated = repository.updateProductShelfLifeAndZone(
                barcode = st.product.barcode,
                categoryZone = zone,
                shelfLifeValue = value,
                shelfLifeUnit = unit,
                thresholdConfigManager = thresholdConfigManager
            )
            if (updated != null) {
                val activeBatches = repository.getActiveBatchesForBarcodeSync(updated.barcode)
                _uiState.update {
                    it.copy(
                        stage = WorkflowStage.WaitProdDate(updated, activeBatches),
                        isExpOnlyInputMode = updated.shelfLifeUnit == ShelfLifeUnit.EXP_ONLY
                    )
                }
            }
        }
    }

    fun dismissExpiredAlert() {
        resetToIdle()
    }

    fun dismissUndoSnackbar() {
        undoDismissJob?.cancel()
        _uiState.update { it.copy(undoSnackbarMessage = null, lastUndoSnapshot = null) }
    }
}
