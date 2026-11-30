package com.shelfguard.app.ui.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shelfguard.app.core.auth.UserSessionManager
import com.shelfguard.app.core.config.ShelfLifeBracket
import com.shelfguard.app.core.config.ThresholdConfigManager
import com.shelfguard.app.core.image.ImageStorageManager
import com.shelfguard.app.core.util.ExpiryCalculator
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import com.shelfguard.app.data.repository.CsvCatalogImporter
import com.shelfguard.app.data.repository.ShelfRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.InputStream
import javax.inject.Inject

enum class CatalogQuickFilter(val label: String) {
    ALL("全部"),
    NO_IMAGE("缺实物图"),
    UNNAMED("待命名")
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CatalogViewModel @Inject constructor(
    private val repository: ShelfRepository,
    private val csvImporter: CsvCatalogImporter,
    private val imageStorageManager: ImageStorageManager,
    private val userSessionManager: UserSessionManager,
    val thresholdConfigManager: ThresholdConfigManager
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _quickFilter = MutableStateFlow(CatalogQuickFilter.ALL)
    val quickFilter: StateFlow<CatalogQuickFilter> = _quickFilter.asStateFlow()

    private val _selectedZone = MutableStateFlow<String?>(null)
    val selectedZone: StateFlow<String?> = _selectedZone.asStateFlow()

    private val _importStatusMessage = MutableStateFlow<String?>(null)
    val importStatusMessage: StateFlow<String?> = _importStatusMessage.asStateFlow()

    val canBulkDelete: StateFlow<Boolean> = userSessionManager.sessionFlow
        .map { !it.isLoggedIn || it.role.equals("ADMIN", ignoreCase = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val baseProductsFlow = _searchQuery.flatMapLatest { query ->
        if (query.isBlank()) {
            repository.getAllProductsFlow()
        } else {
            repository.searchProductsFlow(query)
        }
    }

    val availableZones: StateFlow<List<String>> = repository.getAllProductsFlow()
        .map { list -> list.map { it.categoryZone }.distinct().sorted() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val products: StateFlow<List<ProductEntity>> = combine(
        baseProductsFlow,
        _quickFilter,
        _selectedZone
    ) { list, filter, zone ->
        list.filter { prod ->
            val matchFilter = when (filter) {
                CatalogQuickFilter.ALL -> true
                CatalogQuickFilter.NO_IMAGE -> prod.imagePath.isNullOrBlank() || !imageStorageManager.hasImage(prod.imagePath)
                CatalogQuickFilter.UNNAMED -> prod.name.startsWith("待命名商品")
            }
            val matchZone = zone == null || prod.categoryZone == zone
            matchFilter && matchZone
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    fun onSearchQueryChanged(newQuery: String) {
        _searchQuery.value = newQuery
    }

    fun setQuickFilter(filter: CatalogQuickFilter) {
        _quickFilter.value = filter
    }

    fun setSelectedZone(zone: String?) {
        _selectedZone.value = zone
    }

    fun importCsv(inputStream: InputStream) {
        viewModelScope.launch {
            try {
                val result = csvImporter.importFromCsv(inputStream)
                _importStatusMessage.value = "导入完成: 成功 ${result.successCount} 件，失败 ${result.failedCount} 件"
            } catch (e: Exception) {
                _importStatusMessage.value = "导入失败: ${e.message}"
            }
        }
    }

    fun saveProduct(
        barcode: String,
        name: String,
        spec: String,
        categoryZone: String,
        shelfLifeValue: Int,
        shelfLifeUnit: ShelfLifeUnit,
        warningDaysBefore: Int? = null,
        discountDaysBefore: Int? = null,
        imagePath: String? = null
    ) {
        viewModelScope.launch {
            val defaultThresholds = thresholdConfigManager.getThresholdsForProduct(shelfLifeValue, shelfLifeUnit)
            val finalWarning = warningDaysBefore ?: defaultThresholds.warningDaysBefore
            val finalDiscount = discountDaysBefore ?: defaultThresholds.discountDaysBefore
            val product = ProductEntity(
                barcode = barcode,
                name = name,
                spec = spec,
                categoryZone = categoryZone.ifBlank { "默认货架" },
                shelfLifeValue = shelfLifeValue,
                shelfLifeUnit = shelfLifeUnit,
                warningDaysBefore = finalWarning,
                discountDaysBefore = finalDiscount,
                storeId = userSessionManager.getStoreId(),
                updatedAt = System.currentTimeMillis(),
                syncStatus = 1,
                imagePath = imagePath
            )
            repository.upsertProductWithOutbox(product, recalculateBatches = true)
        }
    }

    fun applyThresholdRules(thresholds: Map<ShelfLifeBracket, ExpiryCalculator.WarningThresholds>) {
        viewModelScope.launch {
            thresholdConfigManager.saveAllThresholds(thresholds)
            repository.applyThresholdRulesToAllProducts(thresholdConfigManager)
            _importStatusMessage.value = "已更新预警规则并同步重算所有在架商品批次"
        }
    }

    fun deleteProduct(barcode: String) {
        viewModelScope.launch {
            repository.deleteProductWithOutbox(barcode)
            imageStorageManager.deleteProductImage(barcode)
            _importStatusMessage.value = "商品及批次已删除"
        }
    }

    fun deleteProducts(barcodes: Set<String>) {
        if (barcodes.isEmpty()) return
        if (!userSessionManager.isAdminOrGuest()) {
            _importStatusMessage.value = "批量删除仅限店长账号操作"
            return
        }
        viewModelScope.launch {
            repository.deleteProductsWithOutbox(barcodes.toList())
            for (barcode in barcodes) {
                imageStorageManager.deleteProductImage(barcode)
            }
            _importStatusMessage.value = "已批量删除 ${barcodes.size} 件商品"
        }
    }

    fun dismissImportStatus() {
        _importStatusMessage.value = null
    }
}
