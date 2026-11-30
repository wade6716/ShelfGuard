package com.shelfguard.app.ui.dashboard

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shelfguard.app.core.config.ShelfLifeBracket
import com.shelfguard.app.core.config.ThresholdConfigManager
import com.shelfguard.app.core.util.CurrentDateProvider
import com.shelfguard.app.core.util.ExpiryCalculator
import com.shelfguard.app.data.local.entity.BatchStatus
import com.shelfguard.app.data.local.entity.BatchWithProduct
import com.shelfguard.app.data.repository.ShelfRepository
import com.shelfguard.app.data.sync.DailyExpiryCheckWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import javax.inject.Inject

enum class DashboardTier {
    RED,       // 立即下架 (已过期/今日到期)
    ORANGE,    // 临期预警 (达下架期)
    YELLOW     // 促销打折 (达促销期)
}

enum class YellowSubFilter(val label: String) {
    PENDING_DISCOUNT("待贴折价签"),
    ON_DISCOUNT("折价在售中")
}

data class DashboardUiState(
    val selectedTier: DashboardTier = DashboardTier.RED,
    val yellowSubFilter: YellowSubFilter = YellowSubFilter.PENDING_DISCOUNT,
    val selectedZoneFilter: String? = null,
    val searchBarcodeFilter: String? = null,
    val redBatches: List<BatchWithProduct> = emptyList(),
    val orangeBatches: List<BatchWithProduct> = emptyList(),
    val yellowBatches: List<BatchWithProduct> = emptyList(),
    val discountedOnShelfBatches: List<BatchWithProduct> = emptyList(),
    val todayHandledBatches: List<BatchWithProduct> = emptyList(),
    val redCount: Int = 0,
    val orangeCount: Int = 0,
    val yellowCount: Int = 0,
    val discountedOnShelfCount: Int = 0
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ExpiryDashboardViewModel @Inject constructor(
    private val repository: ShelfRepository,
    val thresholdConfigManager: ThresholdConfigManager,
    private val currentDateProvider: CurrentDateProvider
) : ViewModel() {

    private val _selectedTier = MutableStateFlow(DashboardTier.RED)
    private val _yellowSubFilter = MutableStateFlow(YellowSubFilter.PENDING_DISCOUNT)
    private val _selectedZoneFilter = MutableStateFlow<String?>(null)
    private val _searchBarcodeFilter = MutableStateFlow<String?>(null)

    private val listsFlow = currentDateProvider.todayIsoFlow().flatMapLatest { todayIso ->
        combine(
            repository.getRedBatches(todayIso),
            repository.getOrangeBatches(todayIso),
            repository.getYellowBatches(todayIso),
            repository.getDiscountedOnShelfBatches(todayIso)
        ) { red, orange, yellow, discounted ->
            listOf(red, orange, yellow, discounted)
        }
    }

    private val countsFlow = currentDateProvider.todayIsoFlow().flatMapLatest { todayIso ->
        combine(
            repository.getRedCount(todayIso),
            repository.getOrangeCount(todayIso),
            repository.getYellowCount(todayIso)
        ) { red, orange, yellow ->
            Triple(red, orange, yellow)
        }
    }

    private val todayHandledFlow = currentDateProvider.startOfDayMillisFlow().flatMapLatest { startMillis ->
        repository.getTodayHandledBatchesFlow(startMillis)
    }

    private val filtersFlow = combine(
        _selectedTier,
        _yellowSubFilter,
        _selectedZoneFilter,
        _searchBarcodeFilter
    ) { tier, yellowSub, zone, barcode ->
        FilterParams(tier, yellowSub, zone, barcode)
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        filtersFlow,
        listsFlow,
        countsFlow,
        todayHandledFlow
    ) { filters, lists, counts, handled ->
        val red = lists[0]
        val orange = lists[1]
        val yellow = lists[2]
        val discountedOnShelf = lists[3]
        DashboardUiState(
            selectedTier = filters.tier,
            yellowSubFilter = filters.yellowSub,
            selectedZoneFilter = filters.zone,
            searchBarcodeFilter = filters.barcode,
            redBatches = red,
            orangeBatches = orange,
            yellowBatches = yellow,
            discountedOnShelfBatches = discountedOnShelf,
            todayHandledBatches = handled,
            redCount = counts.first,
            orangeCount = counts.second,
            yellowCount = counts.third,
            discountedOnShelfCount = discountedOnShelf.size
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DashboardUiState()
    )

    private data class FilterParams(
        val tier: DashboardTier,
        val yellowSub: YellowSubFilter,
        val zone: String?,
        val barcode: String?
    )

    fun selectTier(tier: DashboardTier) {
        _selectedTier.value = tier
        _selectedZoneFilter.value = null
    }

    fun selectYellowSubFilter(sub: YellowSubFilter) {
        _yellowSubFilter.value = sub
        _selectedZoneFilter.value = null
    }

    fun selectZoneFilter(zone: String?) {
        _selectedZoneFilter.value = zone
    }

    fun setSearchBarcodeFilter(barcode: String?) {
        _searchBarcodeFilter.value = barcode?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun markAsRemoved(batchId: String) {
        viewModelScope.launch {
            repository.updateBatchStatusWithOutbox(batchId, BatchStatus.REMOVED)
        }
    }

    fun markZoneAsRemoved(batchIds: List<String>) {
        if (batchIds.isEmpty()) return
        viewModelScope.launch {
            repository.updateBatchesStatusBulk(batchIds, BatchStatus.REMOVED)
        }
    }

    fun markAsSoldOut(batchId: String) {
        viewModelScope.launch {
            repository.updateBatchStatusWithOutbox(batchId, BatchStatus.SOLD_OUT)
        }
    }

    fun markAsDiscounted(batchId: String) {
        viewModelScope.launch {
            repository.updateBatchStatusWithOutbox(batchId, BatchStatus.DISCOUNTED)
        }
    }

    fun restoreToActive(batchId: String) {
        viewModelScope.launch {
            repository.updateBatchStatusWithOutbox(batchId, BatchStatus.ACTIVE)
        }
    }

    fun buildInspectionReportText(): String {
        val state = uiState.value
        val today = LocalDate.now()
        val sb = StringBuilder()
        sb.appendLine("【鲜盾 · 货架效期巡检日报】($today)")
        sb.appendLine("待处理：🔴立即下架 ${state.redCount} 件 | 🟠临期预警 ${state.orangeCount} 件 | 🟡待打折 ${state.yellowCount} 件")

        val handledRemoved = state.todayHandledBatches.count { it.batch.status == BatchStatus.REMOVED }
        val handledSoldOut = state.todayHandledBatches.count { it.batch.status == BatchStatus.SOLD_OUT }
        val handledDiscounted = state.todayHandledBatches.count { it.batch.status == BatchStatus.DISCOUNTED }
        if (handledRemoved + handledSoldOut + handledDiscounted > 0) {
            sb.appendLine("今日已处置：已下架 $handledRemoved · 已售罄 $handledSoldOut · 贴折价签 $handledDiscounted")
        }

        if (state.redBatches.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("🔴【立即下架 (${state.redBatches.size})】")
            state.redBatches.forEachIndexed { idx, item ->
                val discTag = if (item.batch.status == BatchStatus.DISCOUNTED) " [已贴折价签]" else ""
                sb.appendLine("${idx + 1}. [${item.product.categoryZone}] ${item.product.name}$discTag | 产:${item.batch.productionDate ?: "未标"} | 到期:${item.batch.expiryDate}")
            }
        }
        if (state.orangeBatches.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("🟠【临期预警 (${state.orangeBatches.size})】")
            state.orangeBatches.forEachIndexed { idx, item ->
                val days = try {
                    ChronoUnit.DAYS.between(today, LocalDate.parse(item.batch.expiryDate))
                } catch (_: Exception) { 0L }
                val discTag = if (item.batch.status == BatchStatus.DISCOUNTED) " [已贴折价签]" else ""
                sb.appendLine("${idx + 1}. [${item.product.categoryZone}] ${item.product.name}$discTag | 产:${item.batch.productionDate ?: "未标"} | 剩${days}天 (${item.batch.expiryDate})")
            }
        }
        if (state.yellowBatches.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("🟡【待贴折价签 (${state.yellowBatches.size})】")
            state.yellowBatches.forEachIndexed { idx, item ->
                val days = try {
                    ChronoUnit.DAYS.between(today, LocalDate.parse(item.batch.expiryDate))
                } catch (_: Exception) { 0L }
                sb.appendLine("${idx + 1}. [${item.product.categoryZone}] ${item.product.name} | 产:${item.batch.productionDate ?: "未标"} | 剩${days}天 (${item.batch.expiryDate})")
            }
        }
        if (state.redCount == 0 && state.orangeCount == 0 && state.yellowCount == 0) {
            sb.appendLine()
            sb.appendLine("✅ 今日货架效期状态极佳，无待下架或临期打折商品！")
        }
        return sb.toString().trim()
    }

    /**
     * Generates a UTF-8 with BOM CSV compliance ledger of today's handled batches + pending urgent items.
     */
    fun buildComplianceCsvContent(): String {
        val state = uiState.value
        val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val sb = StringBuilder("\uFEFF")
        sb.appendLine("货架分区,条形码,商品名称,规格,生产日期,到期日,处置状态,货位备注,处置时间")

        val allItems = (state.todayHandledBatches + state.redBatches + state.orangeBatches + state.yellowBatches)
            .distinctBy { it.batch.batchId }

        for (item in allItems) {
            val statusStr = when (item.batch.status) {
                BatchStatus.ACTIVE -> "待处置"
                BatchStatus.DISCOUNTED -> "折价促销"
                BatchStatus.REMOVED -> "已下架"
                BatchStatus.SOLD_OUT -> "已售罄"
            }
            val handledStr = item.batch.handledAt?.takeIf { it > 0 }?.let { timeFmt.format(Date(it)) } ?: ""
            sb.appendLine(
                listOf(
                    item.product.categoryZone,
                    item.batch.barcode,
                    item.product.name,
                    item.product.spec,
                    item.batch.productionDate ?: "",
                    item.batch.expiryDate,
                    statusStr,
                    item.batch.shelfNote,
                    handledStr
                ).joinToString(",") { escapeCsv(it) }
            )
        }
        return sb.toString()
    }

    private fun escapeCsv(raw: String): String {
        val escaped = raw.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    fun applyThresholdRules(thresholds: Map<ShelfLifeBracket, ExpiryCalculator.WarningThresholds>) {
        viewModelScope.launch {
            thresholdConfigManager.saveAllThresholds(thresholds)
            repository.applyThresholdRulesToAllProducts(thresholdConfigManager)
        }
    }

    fun triggerManualInspection(context: Context, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val red = uiState.value.redCount
            val orange = uiState.value.orangeCount
            val yellow = uiState.value.yellowCount
            val totalUrgent = red + orange

            DailyExpiryCheckWorker.showNotification(context, totalUrgent)

            val msg = if (totalUrgent > 0 || yellow > 0) {
                "巡检触发成功！检出下架 $red 件、临期 $orange 件、打折 $yellow 件，已发送系统通知。"
            } else {
                "巡检触发成功！当前所有在架商品均在安全效期内，状态良好。"
            }
            onResult(msg)
        }
    }
}
