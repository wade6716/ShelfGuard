package com.shelfguard.app.ui.batches

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shelfguard.app.core.config.ShelfLifeBracket
import com.shelfguard.app.core.config.ThresholdConfigManager
import com.shelfguard.app.core.util.CurrentDateProvider
import com.shelfguard.app.core.util.ExpiryCalculator
import com.shelfguard.app.data.local.entity.BatchEntity
import com.shelfguard.app.data.local.entity.BatchStatus
import com.shelfguard.app.data.local.entity.BatchWithProduct
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import com.shelfguard.app.data.repository.ShelfRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

enum class BatchesViewMode(val label: String) {
    TIMELINE("🕒 录入时间倒序"),
    BY_PRODUCT("📦 按商品维度")
}

enum class BatchStatusFilter(val label: String) {
    ALL("全部"),
    ACTIVE("在架正常"),
    DISCOUNTED("折价促销"),
    REMOVED("已下架"),
    SOLD_OUT("已售罄")
}

data class ProductBatchGroup(
    val product: ProductEntity,
    val batches: List<BatchEntity>,
    val activeCount: Int,
    val totalCount: Int,
    val earliestActiveExpiryDate: String?
)

data class BatchesUiState(
    val viewMode: BatchesViewMode = BatchesViewMode.TIMELINE,
    val searchQuery: String = "",
    val statusFilter: BatchStatusFilter = BatchStatusFilter.ALL,
    val today: LocalDate = LocalDate.now(),
    val timelineBatches: List<BatchWithProduct> = emptyList(),
    val productGroups: List<ProductBatchGroup> = emptyList(),
    val totalBatchCount: Int = 0,
    val activeBatchCount: Int = 0
)

@HiltViewModel
class BatchesViewModel @Inject constructor(
    private val repository: ShelfRepository,
    val thresholdConfigManager: ThresholdConfigManager,
    currentDateProvider: CurrentDateProvider
) : ViewModel() {

    private val _viewMode = MutableStateFlow(BatchesViewMode.TIMELINE)
    private val _searchQuery = MutableStateFlow("")
    private val _statusFilter = MutableStateFlow(BatchStatusFilter.ALL)

    private val allBatchesFlow = repository.getAllBatchesWithProductFlow()

    val uiState: StateFlow<BatchesUiState> = combine(
        _viewMode,
        _searchQuery,
        _statusFilter,
        currentDateProvider.todayFlow,
        allBatchesFlow
    ) { mode, query, filter, today, allBatches ->
        val trimmedQuery = query.trim().lowercase()

        val filteredList = allBatches.filter { item ->
            val matchQuery = if (trimmedQuery.isEmpty()) {
                true
            } else {
                item.product.name.lowercase().contains(trimmedQuery) ||
                    item.batch.barcode.lowercase().contains(trimmedQuery) ||
                    item.product.spec.lowercase().contains(trimmedQuery) ||
                    item.batch.shelfNote.lowercase().contains(trimmedQuery)
            }

            val matchStatus = when (filter) {
                BatchStatusFilter.ALL -> true
                BatchStatusFilter.ACTIVE -> item.batch.status == BatchStatus.ACTIVE
                BatchStatusFilter.DISCOUNTED -> item.batch.status == BatchStatus.DISCOUNTED
                BatchStatusFilter.REMOVED -> item.batch.status == BatchStatus.REMOVED
                BatchStatusFilter.SOLD_OUT -> item.batch.status == BatchStatus.SOLD_OUT
            }

            matchQuery && matchStatus
        }

        val totalCount = allBatches.size
        val activeCount = allBatches.count {
            it.batch.status == BatchStatus.ACTIVE || it.batch.status == BatchStatus.DISCOUNTED
        }

        val timelineBatches = filteredList.sortedByDescending { it.batch.createdAt }

        val productGroups = filteredList
            .groupBy { it.product.barcode }
            .map { (_, items) ->
                val prod = items.first().product
                val batchList = items.map { it.batch }.sortedBy { it.expiryDate }
                val activeItems = batchList.filter {
                    it.status == BatchStatus.ACTIVE || it.status == BatchStatus.DISCOUNTED
                }
                ProductBatchGroup(
                    product = prod,
                    batches = batchList,
                    activeCount = activeItems.size,
                    totalCount = batchList.size,
                    earliestActiveExpiryDate = activeItems.minOfOrNull { it.expiryDate }
                )
            }
            .sortedBy { group ->
                group.earliestActiveExpiryDate ?: "9999-99-99"
            }

        BatchesUiState(
            viewMode = mode,
            searchQuery = query,
            statusFilter = filter,
            today = today,
            timelineBatches = timelineBatches,
            productGroups = productGroups,
            totalBatchCount = totalCount,
            activeBatchCount = activeCount
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = BatchesUiState()
    )

    fun setViewMode(mode: BatchesViewMode) {
        _viewMode.value = mode
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setStatusFilter(filter: BatchStatusFilter) {
        _statusFilter.value = filter
    }

    fun updateBatchStatus(batchId: String, status: BatchStatus) {
        viewModelScope.launch {
            repository.updateBatchStatusWithOutbox(batchId, status)
        }
    }

    fun deleteBatch(batchId: String) {
        viewModelScope.launch {
            repository.undoBatch(batchId)
        }
    }

    fun updateBatchProductionDate(item: BatchWithProduct, newDate: LocalDate) {
        viewModelScope.launch {
            val product = item.product
            val isExpOnly = product.shelfLifeUnit == ShelfLifeUnit.EXP_ONLY
            val prodDateStr = if (isExpOnly) null else newDate.toString()
            val expiryDate = if (isExpOnly) {
                newDate
            } else {
                ExpiryCalculator.calculateExpiryDate(newDate, product.shelfLifeValue, product.shelfLifeUnit)
            }
            val (warningTrigger, discountTrigger) = ExpiryCalculator.calculateTriggerDates(
                expiryDate = expiryDate,
                warningDaysBefore = product.warningDaysBefore,
                discountDaysBefore = product.discountDaysBefore
            )
            repository.updateBatchDates(
                batchId = item.batch.batchId,
                productionDate = prodDateStr,
                expiryDate = expiryDate.toString(),
                warningTriggerDate = warningTrigger.toString(),
                discountTriggerDate = discountTrigger.toString()
            )
        }
    }

    fun updateProductThresholds(barcode: String, warningDays: Int, discountDays: Int) {
        viewModelScope.launch {
            repository.updateProductThresholdsAndRecalculateBatches(barcode, warningDays, discountDays)
        }
    }

    fun applyThresholdRules(thresholds: Map<ShelfLifeBracket, ExpiryCalculator.WarningThresholds>) {
        viewModelScope.launch {
            thresholdConfigManager.saveAllThresholds(thresholds)
            repository.applyThresholdRulesToAllProducts(thresholdConfigManager)
        }
    }
}
