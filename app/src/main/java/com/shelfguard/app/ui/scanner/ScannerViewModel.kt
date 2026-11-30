package com.shelfguard.app.ui.scanner

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shelfguard.app.core.auth.UserSessionManager
import com.shelfguard.app.core.config.ThresholdConfigManager
import com.shelfguard.app.core.feedback.FeedbackManager
import com.shelfguard.app.core.feedback.FeedbackMode
import com.shelfguard.app.core.image.ImageStorageManager
import com.shelfguard.app.core.util.BlindKeypadParser
import com.shelfguard.app.core.util.CurrentDateProvider
import com.shelfguard.app.core.util.ExpiryCalculator
import com.shelfguard.app.core.util.OcrDateType
import com.shelfguard.app.data.local.entity.BatchEntity
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import com.shelfguard.app.data.remote.BarcodeLookupApi
import com.shelfguard.app.data.remote.ProductLookupResult
import com.shelfguard.app.data.repository.BatchCommitResult
import com.shelfguard.app.data.repository.ShelfRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit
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
    val imageVersion: Long = System.currentTimeMillis()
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
            onBarcodeScanned(trimmed, null)
        }
    }

    fun onBarcodeScanned(barcode: String, autoCaptureBitmap: Bitmap? = null) {
        val currentStage = _uiState.value.stage
        if (currentStage !is WorkflowStage.IdleWaitBarcode) {
            autoCaptureBitmap?.recycle()
            return
        }

        if (!isHandlingBarcode.compareAndSet(false, true)) {
            autoCaptureBitmap?.recycle()
            return
        }

        feedbackManager.playBarcodeBeep()
        _uiState.update {
            it.copy(
                stage = WorkflowStage.ProcessingBarcode(barcode),
                livePreviewExpiry = null,
                livePreviewDaysRemaining = null
            )
        }

        viewModelScope.launch {
            try {
                val existingProduct = repository.getProduct(barcode)
                if (existingProduct != null) {
                    var currentProduct: ProductEntity = existingProduct
                    if (autoCaptureBitmap != null &&
                        (currentProduct.imagePath.isNullOrBlank() || !imageStorageManager.hasImage(currentProduct.imagePath))
                    ) {
                        try {
                            val relativePath = imageStorageManager.saveProductImage(barcode, autoCaptureBitmap)
                            repository.updateProductImage(barcode, relativePath)
                            currentProduct = currentProduct.copy(imagePath = relativePath)
                            _uiState.update { it.copy(imageVersion = System.currentTimeMillis()) }
                        } catch (_: Throwable) {}
                    }

                    val activeBatches = repository.getActiveBatchesForBarcodeSync(barcode)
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
                    val autoCapturedImagePath = if (autoCaptureBitmap != null) {
                        try {
                            imageStorageManager.saveProductImage(barcode, autoCaptureBitmap)
                        } catch (_: Throwable) {
                            null
                        }
                    } else null

                    if (autoCapturedImagePath != null) {
                        _uiState.update { it.copy(imageVersion = System.currentTimeMillis()) }
                    }

                    try {
                        val session = userSessionManager.getSession()
                        when (val lookupResult = barcodeLookupApi.lookupProduct(
                            barcode = barcode,
                            storeId = session.storeId,
                            sessionToken = session.sessionToken
                        )) {
                            is ProductLookupResult.FullProduct -> {
                                val product = if (lookupResult.product.imagePath.isNullOrBlank() && autoCapturedImagePath != null) {
                                    lookupResult.product.copy(imagePath = autoCapturedImagePath)
                                } else {
                                    lookupResult.product
                                }
                                repository.upsertProductWithOutbox(product)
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
                                _uiState.update {
                                    it.copy(
                                        stage = WorkflowStage.QuickArchiveNewSku(
                                            barcode = barcode,
                                            suggestedName = lookupResult.name,
                                            imagePath = autoCapturedImagePath
                                        ),
                                        typedDigits = ""
                                    )
                                }
                            }
                            ProductLookupResult.NotFound -> {
                                _uiState.update {
                                    it.copy(
                                        stage = WorkflowStage.QuickArchiveNewSku(
                                            barcode = barcode,
                                            suggestedName = "待命名商品 ($barcode)",
                                            imagePath = autoCapturedImagePath
                                        ),
                                        typedDigits = ""
                                    )
                                }
                            }
                        }
                    } catch (_: Throwable) {
                        _uiState.update {
                            it.copy(
                                stage = WorkflowStage.QuickArchiveNewSku(
                                    barcode = barcode,
                                    suggestedName = "待命名商品 ($barcode)",
                                    imagePath = autoCapturedImagePath
                                ),
                                typedDigits = ""
                            )
                        }
                    }
                }
            } finally {
                try {
                    if (autoCaptureBitmap != null && !autoCaptureBitmap.isRecycled) {
                        autoCaptureBitmap.recycle()
                    }
                } catch (_: Throwable) {}
                isHandlingBarcode.set(false)
            }
        }
    }

    fun onQuickArchiveSelect(shelfLifeValue: Int, shelfLifeUnit: ShelfLifeUnit) {
        val currentStage = _uiState.value.stage as? WorkflowStage.QuickArchiveNewSku ?: return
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
                imagePath = currentStage.imagePath,
                storeId = userSessionManager.getStoreId(),
                updatedAt = System.currentTimeMillis(),
                syncStatus = 1
            )
            repository.upsertProductWithOutbox(newProduct)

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

    fun onDateOcrDetected(date: LocalDate, dateType: OcrDateType = OcrDateType.UNKNOWN) {
        if (_uiState.value.stage !is WorkflowStage.WaitProdDate) return
        debounceCommitJob?.cancel()
        val overrideExpMode = when (dateType) {
            OcrDateType.EXPIRY -> true
            OcrDateType.PRODUCTION -> false
            OcrDateType.UNKNOWN -> null
        }
        commitInputDate(date, overrideExpMode = overrideExpMode)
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
            val relativePath = imageStorageManager.saveProductImage(barcode, bitmap)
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
                expirySpeechText = "${expiryDate.monthValue}月${expiryDate.dayOfMonth}日",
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
                    lastUndoSnapshot = commitResult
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
                isExpOnlyInputMode = false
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
