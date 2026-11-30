package com.shelfguard.app.ui.dashboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.shelfguard.app.data.local.entity.BatchStatus
import com.shelfguard.app.data.local.entity.BatchWithProduct
import com.shelfguard.app.ui.common.BarcodeTailText
import com.shelfguard.app.ui.common.CompactActionButton
import com.shelfguard.app.ui.common.CompactSquareIconButton
import com.shelfguard.app.ui.common.FullscreenImageViewerDialog
import com.shelfguard.app.ui.common.QuickBarcodeScannerDialog
import com.shelfguard.app.ui.common.ThresholdRulesDialog
import com.shelfguard.app.ui.theme.ExpiredRed
import com.shelfguard.app.ui.theme.PromoAmberText
import com.shelfguard.app.ui.theme.PromoYellow
import com.shelfguard.app.ui.theme.PromoYellowContainer
import com.shelfguard.app.ui.theme.ShelfGuardGreen
import com.shelfguard.app.ui.theme.WarningOrange
import com.shelfguard.app.ui.theme.WarningOrangeContainer
import com.shelfguard.app.ui.theme.WarningOrangeText
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExpiryDashboardScreen(
    viewModel: ExpiryDashboardViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiState by viewModel.uiState.collectAsState()

    var viewingImageFile by remember { mutableStateOf<File?>(null) }
    var viewingImageTitle by remember { mutableStateOf("") }
    var viewingImageSubtitle by remember { mutableStateOf("") }
    var showThresholdRulesDialog by remember { mutableStateOf(false) }
    var showBarcodeVerifyScanner by remember { mutableStateOf(false) }
    var pendingZoneBulkRemove by remember { mutableStateOf<Pair<String, List<BatchWithProduct>>?>(null) }

    val csvExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                val content = viewModel.buildComplianceCsvContent()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("📄 效期处置台账 CSV 已导出！")
                }
            } catch (e: Exception) {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("导出失败: ${e.message}")
                }
            }
        }
    }

    val rawTierList = when (uiState.selectedTier) {
        DashboardTier.RED -> uiState.redBatches
        DashboardTier.ORANGE -> uiState.orangeBatches
        DashboardTier.YELLOW -> if (uiState.yellowSubFilter == YellowSubFilter.PENDING_DISCOUNT) {
            uiState.yellowBatches
        } else {
            uiState.discountedOnShelfBatches
        }
    }

    val barcodeFilteredList = if (uiState.searchBarcodeFilter != null) {
        rawTierList.filter { it.batch.barcode == uiState.searchBarcodeFilter }
    } else {
        rawTierList
    }

    val availableZones = remember(barcodeFilteredList) {
        barcodeFilteredList.groupBy { it.product.categoryZone }
            .map { (zone, items) -> zone to items.size }
    }

    val finalDisplayedList = if (uiState.selectedZoneFilter != null) {
        barcodeFilteredList.filter { it.product.categoryZone == uiState.selectedZoneFilter }
    } else {
        barcodeFilteredList
    }

    val groupedBatches = finalDisplayedList.groupBy { it.product.categoryZone }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {

            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "临期分级巡检",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactSquareIconButton(
                        onClick = { showBarcodeVerifyScanner = true },
                        icon = Icons.Default.QrCodeScanner,
                        contentDescription = "扫码核销",
                        size = 36.dp,
                        iconSize = 18.dp,
                        cornerRadius = 8.dp
                    )

                    CompactSquareIconButton(
                        onClick = {
                            val reportText = viewModel.buildInspectionReportText()
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("鲜盾巡检日报", reportText))
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("📋 巡检日报已复制，可直接粘贴到微信群汇报！")
                            }
                        },
                        icon = Icons.Default.ContentCopy,
                        contentDescription = "复制巡检日报",
                        size = 36.dp,
                        iconSize = 18.dp,
                        cornerRadius = 8.dp
                    )

                    CompactSquareIconButton(
                        onClick = {
                            val dateStr = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
                            csvExportLauncher.launch("shelfguard_inspection_$dateStr.csv")
                        },
                        icon = Icons.Default.Download,
                        contentDescription = "导出迎检台账CSV",
                        size = 36.dp,
                        iconSize = 18.dp,
                        cornerRadius = 8.dp
                    )

                    CompactActionButton(
                        onClick = {
                            viewModel.triggerManualInspection(context) { msg ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(msg)
                                }
                            }
                        },
                        text = "巡检",
                        icon = Icons.Default.NotificationsActive,
                        height = 36.dp,
                        containerColor = ShelfGuardGreen,
                        contentColor = Color.White,
                        horizontalPadding = 10.dp,
                        cornerRadius = 8.dp,
                        fontSize = 12.sp
                    )

                    CompactSquareIconButton(
                        onClick = { showThresholdRulesDialog = true },
                        icon = Icons.Default.Tune,
                        contentDescription = "预警阈值设置",
                        size = 36.dp,
                        iconSize = 18.dp,
                        cornerRadius = 8.dp
                    )
                }
            }

            // 3-Tier Tabs
            TabRow(selectedTabIndex = uiState.selectedTier.ordinal) {
                Tab(
                    selected = uiState.selectedTier == DashboardTier.RED,
                    onClick = { viewModel.selectTier(DashboardTier.RED) },
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("🔴 立即下架", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                            if (uiState.redCount > 0) {
                                Badge(containerColor = ExpiredRed, contentColor = Color.White) {
                                    Text("${uiState.redCount}")
                                }
                            }
                        }
                    }
                )
                Tab(
                    selected = uiState.selectedTier == DashboardTier.ORANGE,
                    onClick = { viewModel.selectTier(DashboardTier.ORANGE) },
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("🟠 临期预警", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                            if (uiState.orangeCount > 0) {
                                Badge(containerColor = WarningOrange, contentColor = Color.White) {
                                    Text("${uiState.orangeCount}")
                                }
                            }
                        }
                    }
                )
                Tab(
                    selected = uiState.selectedTier == DashboardTier.YELLOW,
                    onClick = { viewModel.selectTier(DashboardTier.YELLOW) },
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("🟡 促销打折", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                            if (uiState.yellowCount > 0) {
                                Badge(containerColor = PromoYellow, contentColor = Color.White) {
                                    Text("${uiState.yellowCount}")
                                }
                            }
                        }
                    }
                )
            }

            // Active barcode verify banner
            if (uiState.searchBarcodeFilter != null) {
                Surface(
                    color = ShelfGuardGreen.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "📷 正在核验条码: ${uiState.searchBarcodeFilter}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = ShelfGuardGreen
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ShelfGuardGreen,
                            modifier = Modifier.clickable { viewModel.setSearchBarcodeFilter(null) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("清除筛选", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Yellow Tier Sub-Filter (Pending Discount vs Already Discounted On Shelf)
            if (uiState.selectedTier == DashboardTier.YELLOW) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = uiState.yellowSubFilter == YellowSubFilter.PENDING_DISCOUNT,
                        onClick = { viewModel.selectYellowSubFilter(YellowSubFilter.PENDING_DISCOUNT) },
                        label = { Text("待贴折价签 (${uiState.yellowCount})", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PromoYellowContainer,
                            selectedLabelColor = PromoAmberText
                        )
                    )
                    FilterChip(
                        selected = uiState.yellowSubFilter == YellowSubFilter.ON_DISCOUNT,
                        onClick = { viewModel.selectYellowSubFilter(YellowSubFilter.ON_DISCOUNT) },
                        label = { Text("折价在售中 (${uiState.discountedOnShelfCount})", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ShelfGuardGreen.copy(alpha = 0.16f),
                            selectedLabelColor = ShelfGuardGreen
                        )
                    )
                }
            }

            // Horizontal Zone Quick Filter Pills
            if (availableZones.size > 1 || uiState.selectedZoneFilter != null) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        FilterChip(
                            selected = uiState.selectedZoneFilter == null,
                            onClick = { viewModel.selectZoneFilter(null) },
                            label = { Text("全部分区 (${barcodeFilteredList.size})", fontSize = 11.sp) }
                        )
                    }
                    items(availableZones) { (zone, count) ->
                        FilterChip(
                            selected = uiState.selectedZoneFilter == zone,
                            onClick = {
                                viewModel.selectZoneFilter(if (uiState.selectedZoneFilter == zone) null else zone)
                            },
                            label = { Text("$zone ($count)", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ShelfGuardGreen.copy(alpha = 0.18f),
                                selectedLabelColor = ShelfGuardGreen
                            )
                        )
                    }
                }
            }

            if (finalDisplayedList.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = ShelfGuardGreen,
                            modifier = Modifier.size(56.dp)
                        )
                        Text(
                            text = if (uiState.searchBarcodeFilter != null) "当前标签页未找到该条码商品" else "货架效期全部健康！",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (uiState.searchBarcodeFilter != null) "可切换上方标签页查看或清除扫码筛选" else "当前分类暂无待处理商品，可点击右上角复制日报",
                            color = Color.Gray,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            } else {
                val isExpiredTier = uiState.selectedTier == DashboardTier.RED
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp)
                ) {
                    groupedBatches.forEach { (zone, batchesInZone) ->
                        stickyHeader {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.96f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "📍 $zone (${batchesInZone.size} 件)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (isExpiredTier || uiState.selectedTier == DashboardTier.ORANGE) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = ExpiredRed.copy(alpha = 0.14f),
                                            modifier = Modifier.clickable {
                                                pendingZoneBulkRemove = zone to batchesInZone
                                            }
                                        ) {
                                            Text(
                                                text = "本区一键下架",
                                                color = ExpiredRed,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        items(batchesInZone, key = { it.batch.batchId }) { item ->
                            fun showUndoSnackbar(actionText: String, prevStatus: BatchStatus) {
                                coroutineScope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    val res = snackbarHostState.showSnackbar(
                                        message = "已标记「${item.product.name}」为$actionText",
                                        actionLabel = "撤销",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        if (prevStatus == BatchStatus.DISCOUNTED) {
                                            viewModel.markAsDiscounted(item.batch.batchId)
                                        } else {
                                            viewModel.restoreToActive(item.batch.batchId)
                                        }
                                    }
                                }
                            }

                            val prevStatus = item.batch.status
                            BatchCard(
                                item = item,
                                isExpiredTier = isExpiredTier,
                                isOnDiscountSubTab = uiState.selectedTier == DashboardTier.YELLOW &&
                                    uiState.yellowSubFilter == YellowSubFilter.ON_DISCOUNT,
                                onImageClick = { file, title, sub ->
                                    viewingImageFile = file
                                    viewingImageTitle = title
                                    viewingImageSubtitle = sub
                                },
                                onRemoved = {
                                    viewModel.markAsRemoved(item.batch.batchId)
                                    showUndoSnackbar("已下架", prevStatus)
                                },
                                onSoldOut = {
                                    viewModel.markAsSoldOut(item.batch.batchId)
                                    showUndoSnackbar("已售罄", prevStatus)
                                },
                                onDiscounted = {
                                    viewModel.markAsDiscounted(item.batch.batchId)
                                    showUndoSnackbar("已贴折价签", prevStatus)
                                }
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
            }
        }

        // Quick Barcode Verify Scanner
        if (showBarcodeVerifyScanner) {
            QuickBarcodeScannerDialog(
                title = "扫码核销货架临期商品",
                onBarcodeScanned = { code ->
                    showBarcodeVerifyScanner = false
                    viewModel.setSearchBarcodeFilter(code)
                },
                onDismiss = { showBarcodeVerifyScanner = false }
            )
        }

        // Bulk Zone Remove Confirmation
        if (pendingZoneBulkRemove != null) {
            val (zoneName, zoneItems) = pendingZoneBulkRemove!!
            AlertDialog(
                onDismissRequest = { pendingZoneBulkRemove = null },
                title = { Text("确认本区一键下架？", fontWeight = FontWeight.Bold) },
                text = { Text("将把「$zoneName」中当前的 ${zoneItems.size} 个批次全部标记为【已下架】。") },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.markZoneAsRemoved(zoneItems.map { it.batch.batchId })
                            pendingZoneBulkRemove = null
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("已批量下架「$zoneName」${zoneItems.size} 件商品")
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ExpiredRed)
                    ) {
                        Text("确认全部下架")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingZoneBulkRemove = null }) { Text("取消") }
                }
            )
        }

        if (viewingImageFile != null) {
            FullscreenImageViewerDialog(
                imageFile = viewingImageFile,
                title = viewingImageTitle,
                subtitle = viewingImageSubtitle,
                onDismiss = { viewingImageFile = null }
            )
        }

        if (showThresholdRulesDialog) {
            ThresholdRulesDialog(
                thresholdConfigManager = viewModel.thresholdConfigManager,
                onDismiss = { showThresholdRulesDialog = false },
                onSaveAndRecalculate = { rules ->
                    viewModel.applyThresholdRules(rules)
                }
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
        )
    }
}

@Composable
private fun BatchCard(
    item: BatchWithProduct,
    isExpiredTier: Boolean,
    isOnDiscountSubTab: Boolean,
    onImageClick: (File, String, String) -> Unit,
    onRemoved: () -> Unit,
    onSoldOut: () -> Unit,
    onDiscounted: () -> Unit
) {
    val expiryDate = try {
        LocalDate.parse(item.batch.expiryDate)
    } catch (_: Exception) {
        LocalDate.now()
    }
    val today = LocalDate.now()
    val daysRemaining = ChronoUnit.DAYS.between(today, expiryDate)

    val (accentColor, readableTextColor) = when {
        daysRemaining <= 0 -> ExpiredRed to ExpiredRed
        daysRemaining <= item.product.warningDaysBefore -> WarningOrange to WarningOrangeText
        else -> PromoYellow to PromoAmberText
    }

    val ctx = LocalContext.current
    val imageFile = remember(item.product.imagePath) {
        item.product.imagePath?.let { File(ctx.filesDir, it) }?.takeIf { it.exists() }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            // Left 4dp Tier Color Accent Bar
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(accentColor)
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            if (imageFile != null) Modifier.clickable {
                                onImageClick(
                                    imageFile,
                                    item.product.name,
                                    "条码: ${item.batch.barcode}  到期: ${item.batch.expiryDate}"
                                )
                            } else Modifier
                        ),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    if (imageFile != null) {
                        AsyncImage(
                            model = imageFile,
                            contentDescription = item.product.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = item.product.name.take(1),
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.product.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        Text(
                            text = if (daysRemaining <= 0) "已过期 ${-daysRemaining}天" else "剩 ${daysRemaining}天",
                            color = readableTextColor,
                            fontWeight = FontWeight.ExtraBold,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    // Prominent Discounted-Still-Unsold Food Safety Tag + Shelf Note
                    if (item.batch.status == BatchStatus.DISCOUNTED || item.batch.shelfNote.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (item.batch.status == BatchStatus.DISCOUNTED) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = if (isExpiredTier) ExpiredRed.copy(alpha = 0.14f) else PromoYellowContainer
                                ) {
                                    Text(
                                        text = if (isExpiredTier) "🏷️ 折价在售·已到期速撤" else "🏷️ 已贴折价签·仍未售出",
                                        color = if (isExpiredTier) ExpiredRed else PromoAmberText,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (item.batch.shelfNote.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = "📌 ${item.batch.shelfNote}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    BarcodeTailText(
                        barcode = item.batch.barcode,
                        prefix = "条码 ",
                        suffix = " · ${item.product.spec.ifEmpty { "标品" }}"
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // Emphasize Production Date (what clerk looks for on shelf package!)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
                        ) {
                            Text(
                                text = "产: ${item.batch.productionDate ?: "未标"}",
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = "到期: ${item.batch.expiryDate}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = readableTextColor
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Action Buttons (42dp height, high-contrast labels)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isExpiredTier) {
                            Button(
                                onClick = onRemoved,
                                modifier = Modifier.weight(1.2f).height(42.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ExpiredRed, contentColor = Color.White),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text("立即下架", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onSoldOut,
                                modifier = Modifier.weight(1f).height(42.dp),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text("架上已售罄", fontSize = 12.sp)
                            }
                        } else if (isOnDiscountSubTab) {
                            OutlinedButton(
                                onClick = onRemoved,
                                modifier = Modifier.weight(1f).height(42.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpiredRed),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Text("已下架", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = onSoldOut,
                                modifier = Modifier.weight(1.2f).height(42.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ShelfGuardGreen),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Text("折价已售罄", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            OutlinedButton(
                                onClick = onRemoved,
                                modifier = Modifier.weight(1f).height(42.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpiredRed),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Text("已下架", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onSoldOut,
                                modifier = Modifier.weight(1f).height(42.dp),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Text("已售罄", fontSize = 12.sp)
                            }
                            if (item.batch.status != BatchStatus.DISCOUNTED) {
                                OutlinedButton(
                                    onClick = onDiscounted,
                                    modifier = Modifier.weight(1.1f).height(42.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = WarningOrangeContainer.let { PromoAmberText }),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("贴折价签", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
