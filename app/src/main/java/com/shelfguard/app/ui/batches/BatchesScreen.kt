package com.shelfguard.app.ui.batches

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.shelfguard.app.data.local.entity.BatchEntity
import com.shelfguard.app.data.local.entity.BatchStatus
import com.shelfguard.app.data.local.entity.BatchWithProduct
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import com.shelfguard.app.ui.common.BarcodeTailText
import com.shelfguard.app.ui.common.CompactSearchField
import com.shelfguard.app.ui.common.CompactSquareIconButton
import com.shelfguard.app.ui.common.FullscreenImageViewerDialog
import com.shelfguard.app.ui.common.InfoIconButton
import com.shelfguard.app.ui.common.QuickBarcodeScannerDialog
import com.shelfguard.app.ui.common.ThresholdRulesDialog
import com.shelfguard.app.ui.theme.ExpiredRed
import com.shelfguard.app.ui.theme.PromoAmberText
import com.shelfguard.app.ui.theme.PromoYellowContainer
import com.shelfguard.app.ui.theme.ShelfGuardGreen
import com.shelfguard.app.ui.theme.WarningOrange
import com.shelfguard.app.ui.theme.WarningOrangeText
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

@Composable
fun BatchesScreen(
    viewModel: BatchesViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    var viewingImageFile by remember { mutableStateOf<File?>(null) }
    var viewingImageTitle by remember { mutableStateOf("") }
    var viewingImageSubtitle by remember { mutableStateOf("") }

    var showThresholdRulesDialog by remember { mutableStateOf(false) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var editingProductThreshold by remember { mutableStateOf<ProductEntity?>(null) }
    var batchToDelete by remember { mutableStateOf<BatchEntity?>(null) }
    var batchToEditDate by remember { mutableStateOf<BatchWithProduct?>(null) }

    val expandedProductBarcodes = remember { mutableStateOf(setOf<String>()) }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompactSearchField(
                    value = uiState.searchQuery,
                    onValueChange = { viewModel.setSearchQuery(it) },
                    placeholder = "搜条码、品名或货位",
                    height = 44.dp,
                    onScanClick = { showBarcodeScanner = true },
                    modifier = Modifier.weight(1f)
                )

                CompactSquareIconButton(
                    onClick = { showThresholdRulesDialog = true },
                    icon = Icons.Default.Tune,
                    contentDescription = "预警阈值设置",
                    size = 44.dp,
                    iconSize = 20.dp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            TabRow(
                selectedTabIndex = uiState.viewMode.ordinal,
                modifier = Modifier.clip(RoundedCornerShape(8.dp))
            ) {
                BatchesViewMode.values().forEach { mode ->
                    Tab(
                        selected = uiState.viewMode == mode,
                        onClick = { viewModel.setViewMode(mode) },
                        text = {
                            Text(
                                text = mode.label,
                                fontWeight = if (uiState.viewMode == mode) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 13.sp
                            )
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(BatchStatusFilter.values()) { filter ->
                    FilterChip(
                        selected = uiState.statusFilter == filter,
                        onClick = { viewModel.setStatusFilter(filter) },
                        label = { Text(filter.label, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ShelfGuardGreen.copy(alpha = 0.2f),
                            selectedLabelColor = ShelfGuardGreen
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "在架批次: ${uiState.activeBatchCount} · 累计收录: ${uiState.totalBatchCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.Gray
                )
                Text(
                    text = if (uiState.viewMode == BatchesViewMode.TIMELINE)
                        "共显示 ${uiState.timelineBatches.size} 条记录"
                    else
                        "共 ${uiState.productGroups.size} 种商品",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.Gray
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (uiState.viewMode == BatchesViewMode.TIMELINE) {
                if (uiState.timelineBatches.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("暂无符合条件的批次记录", color = Color.Gray, fontSize = 14.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(uiState.timelineBatches, key = { it.batch.batchId }) { item ->
                            val imageFile = item.product.imagePath?.let { File(context.filesDir, it) }?.takeIf { it.exists() }
                            TimelineBatchCard(
                                item = item,
                                today = uiState.today,
                                imageFile = imageFile,
                                onImageClick = { file, title, sub ->
                                    viewingImageFile = file
                                    viewingImageTitle = title
                                    viewingImageSubtitle = sub
                                },
                                onStatusChange = { status -> viewModel.updateBatchStatus(item.batch.batchId, status) },
                                onEditDate = { batchToEditDate = item },
                                onDelete = { batchToDelete = item.batch }
                            )
                        }
                    }
                }
            } else {
                if (uiState.productGroups.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("暂无符合条件的商品批次", color = Color.Gray, fontSize = 14.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(uiState.productGroups, key = { it.product.barcode }) { group ->
                            val isExpanded = expandedProductBarcodes.value.contains(group.product.barcode)
                            val imageFile = group.product.imagePath?.let { File(context.filesDir, it) }?.takeIf { it.exists() }

                            ProductBatchGroupCard(
                                group = group,
                                today = uiState.today,
                                imageFile = imageFile,
                                isExpanded = isExpanded,
                                onToggleExpand = {
                                    val current = expandedProductBarcodes.value
                                    expandedProductBarcodes.value = if (isExpanded) {
                                        current - group.product.barcode
                                    } else {
                                        current + group.product.barcode
                                    }
                                },
                                onEditThresholds = { editingProductThreshold = group.product },
                                onImageClick = { file, title, sub ->
                                    viewingImageFile = file
                                    viewingImageTitle = title
                                    viewingImageSubtitle = sub
                                },
                                onStatusChange = { batchId, status -> viewModel.updateBatchStatus(batchId, status) },
                                onDeleteBatch = { batch -> batchToDelete = batch }
                            )
                        }
                    }
                }
            }
        }

        if (showBarcodeScanner) {
            QuickBarcodeScannerDialog(
                title = "扫码查找台账批次",
                onBarcodeScanned = { code ->
                    showBarcodeScanner = false
                    viewModel.setSearchQuery(code)
                },
                onDismiss = { showBarcodeScanner = false }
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

        if (editingProductThreshold != null) {
            val prod = editingProductThreshold!!
            ProductThresholdDialog(
                product = prod,
                onDismiss = { editingProductThreshold = null },
                onSave = { warn, disc ->
                    viewModel.updateProductThresholds(prod.barcode, warn, disc)
                    editingProductThreshold = null
                }
            )
        }

        if (batchToDelete != null) {
            AlertDialog(
                onDismissRequest = { batchToDelete = null },
                title = { Text("确认删除该批次记录？") },
                text = { Text("条码: ${batchToDelete?.barcode}\n到期日: ${batchToDelete?.expiryDate}\n删除后该批次将从货架记录中移除。") },
                confirmButton = {
                    Button(
                        onClick = {
                            batchToDelete?.let { viewModel.deleteBatch(it.batchId) }
                            batchToDelete = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("确认删除")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { batchToDelete = null }) {
                        Text("取消")
                    }
                }
            )
        }

        if (batchToEditDate != null) {
            val target = batchToEditDate!!
            EditBatchDateDialog(
                item = target,
                onDismiss = { batchToEditDate = null },
                onSave = { newDate ->
                    viewModel.updateBatchProductionDate(target, newDate)
                    batchToEditDate = null
                }
            )
        }
    }
}

@Composable
private fun EditBatchDateDialog(
    item: BatchWithProduct,
    onDismiss: () -> Unit,
    onSave: (LocalDate) -> Unit
) {
    val isExpOnly = item.product.shelfLifeUnit == ShelfLifeUnit.EXP_ONLY
    val initialDateStr = if (isExpOnly) item.batch.expiryDate else (item.batch.productionDate ?: item.batch.expiryDate)
    var dateInput by remember { mutableStateOf(initialDateStr) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (isExpOnly) "修改到期日期" else "修改生产日期", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                InfoIconButton(
                    title = "修改日期说明",
                    message = "修改后会自动重新计算到期日和临期提醒日期。\n支持输入如 2026-11-15、20261115 或 261115 格式。"
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("商品: ${item.product.name}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                OutlinedTextField(
                    value = dateInput,
                    onValueChange = {
                        dateInput = it.trim()
                        errorMsg = null
                    },
                    label = { Text(if (isExpOnly) "到期日期" else "生产日期") },
                    placeholder = { Text(if (isExpOnly) "如 2026-12-31" else "如 2026-11-15") },
                    singleLine = true,
                    isError = errorMsg != null,
                    supportingText = { Text(errorMsg ?: "支持格式：2026-11-15 或 261115") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleaned = dateInput.replace("-", "").replace("/", "").replace(".", "")
                    val parsed = try {
                        when {
                            dateInput.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) -> LocalDate.parse(dateInput)
                            cleaned.length == 8 -> LocalDate.of(
                                cleaned.substring(0, 4).toInt(),
                                cleaned.substring(4, 6).toInt(),
                                cleaned.substring(6, 8).toInt()
                            )
                            cleaned.length == 6 -> LocalDate.of(
                                2000 + cleaned.substring(0, 2).toInt(),
                                cleaned.substring(2, 4).toInt(),
                                cleaned.substring(4, 6).toInt()
                            )
                            else -> null
                        }
                    } catch (_: Exception) {
                        null
                    }
                    if (parsed != null) {
                        onSave(parsed)
                    } else {
                        errorMsg = "日期格式有误，请输入如 2026-11-15 或 261115"
                    }
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun TimelineBatchCard(
    item: BatchWithProduct,
    today: LocalDate,
    imageFile: File?,
    onImageClick: (File, String, String) -> Unit,
    onStatusChange: (BatchStatus) -> Unit,
    onEditDate: () -> Unit,
    onDelete: () -> Unit
) {
    val expiryDate = try { LocalDate.parse(item.batch.expiryDate) } catch (_: Exception) { today }
    val daysRemaining = ChronoUnit.DAYS.between(today, expiryDate)

    val (statusBg, statusTextColor, statusLabel) = when (item.batch.status) {
        BatchStatus.ACTIVE -> Triple(ShelfGuardGreen.copy(alpha = 0.14f), ShelfGuardGreen, "在架正常")
        BatchStatus.DISCOUNTED -> Triple(PromoYellowContainer, PromoAmberText, "折价中")
        BatchStatus.REMOVED -> Triple(ExpiredRed.copy(alpha = 0.14f), ExpiredRed, "已下架")
        BatchStatus.SOLD_OUT -> Triple(Color.Gray.copy(alpha = 0.14f), Color.Gray, "已售罄")
    }

    val (tierBg, tierColor, tierLabel) = when {
        daysRemaining <= 0 -> Triple(ExpiredRed.copy(alpha = 0.14f), ExpiredRed, "已过期 ${-daysRemaining}天")
        daysRemaining <= item.product.warningDaysBefore -> Triple(WarningOrange.copy(alpha = 0.15f), WarningOrangeText, "临期 剩${daysRemaining}天")
        daysRemaining <= item.product.discountDaysBefore -> Triple(PromoYellowContainer, PromoAmberText, "促销 剩${daysRemaining}天")
        else -> Triple(ShelfGuardGreen.copy(alpha = 0.14f), ShelfGuardGreen, "正常 剩${daysRemaining}天")
    }

    val timeFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    val timeStr = remember(item.batch.createdAt) { timeFormat.format(Date(item.batch.createdAt)) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🕒 $timeStr",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Color.Gray
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(4.dp), color = tierBg) {
                        Text(
                            text = tierLabel,
                            color = tierColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    Surface(shape = RoundedCornerShape(4.dp), color = statusBg) {
                        Text(
                            text = statusLabel,
                            color = statusTextColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = imageFile != null) {
                            imageFile?.let {
                                onImageClick(it, item.product.name, "条码: ${item.batch.barcode}  到期: ${item.batch.expiryDate}")
                            }
                        },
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
                        Icon(
                            Icons.Default.Inventory2,
                            contentDescription = null,
                            tint = Color.Gray,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.product.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    BarcodeTailText(
                        barcode = item.batch.barcode,
                        prefix = "条码 ",
                        suffix = if (item.batch.shelfNote.isNotBlank()) " · 📌${item.batch.shelfNote}" else ""
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "生产: ${item.batch.productionDate ?: "未录入"}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "到期: ${item.batch.expiryDate}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = tierColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Ergonomic Bottom Actions (>=38dp height, safe separation from Delete)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (item.batch.status != BatchStatus.ACTIVE) {
                        OutlinedButton(
                            onClick = { onStatusChange(BatchStatus.ACTIVE) },
                            modifier = Modifier.height(38.dp),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Text("恢复在架", fontSize = 12.sp)
                        }
                    }
                    if (item.batch.status != BatchStatus.DISCOUNTED) {
                        OutlinedButton(
                            onClick = { onStatusChange(BatchStatus.DISCOUNTED) },
                            modifier = Modifier.height(38.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PromoAmberText),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Text("折价", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (item.batch.status != BatchStatus.REMOVED) {
                        OutlinedButton(
                            onClick = { onStatusChange(BatchStatus.REMOVED) },
                            modifier = Modifier.height(38.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpiredRed),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Text("下架", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (item.batch.status != BatchStatus.SOLD_OUT) {
                        OutlinedButton(
                            onClick = { onStatusChange(BatchStatus.SOLD_OUT) },
                            modifier = Modifier.height(38.dp),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Text("售罄", fontSize = 12.sp)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onEditDate,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "修改日期", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "删除批次", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProductBatchGroupCard(
    group: ProductBatchGroup,
    today: LocalDate,
    imageFile: File?,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onEditThresholds: () -> Unit,
    onImageClick: (File, String, String) -> Unit,
    onStatusChange: (String, BatchStatus) -> Unit,
    onDeleteBatch: (BatchEntity) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpand() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = imageFile != null) {
                            imageFile?.let {
                                onImageClick(it, group.product.name, "条码: ${group.product.barcode}")
                            }
                        },
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    if (imageFile != null) {
                        AsyncImage(
                            model = imageFile,
                            contentDescription = group.product.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(Icons.Default.Inventory2, contentDescription = null, tint = Color.Gray, modifier = Modifier.padding(10.dp))
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.product.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    BarcodeTailText(barcode = group.product.barcode, prefix = "条码 ")
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = ShelfGuardGreen.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = "在架 ${group.activeCount} 批",
                                color = ShelfGuardGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }

                        if (group.earliestActiveExpiryDate != null) {
                            Text(
                                text = "最早到期: ${group.earliestActiveExpiryDate}",
                                fontSize = 11.sp,
                                color = WarningOrangeText,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onEditThresholds,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = "设置该商品预警", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }

                IconButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (isExpanded) "收起" else "展开"
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 56.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val unitStr = when (group.product.shelfLifeUnit) {
                    ShelfLifeUnit.DAY -> "天"
                    ShelfLifeUnit.MONTH -> "个月"
                    ShelfLifeUnit.YEAR -> "年"
                    ShelfLifeUnit.EXP_ONLY -> "仅到期日"
                }
                Text(
                    text = "保质期: ${if (group.product.shelfLifeUnit == ShelfLifeUnit.EXP_ONLY) "仅到期日" else "${group.product.shelfLifeValue}$unitStr"} · 提前${group.product.warningDaysBefore}天预警",
                    fontSize = 11.sp,
                    color = Color.Gray
                )
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    group.batches.forEach { batch ->
                        val expiryDate = try { LocalDate.parse(batch.expiryDate) } catch (_: Exception) { today }
                        val daysRemaining = ChronoUnit.DAYS.between(today, expiryDate)

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "到期: ${batch.expiryDate} (产: ${batch.productionDate ?: "未标"})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace
                                    )

                                    val (badgeBg, badgeColor, badgeText) = when {
                                        daysRemaining <= 0 -> Triple(ExpiredRed.copy(alpha = 0.14f), ExpiredRed, "已超期 ${-daysRemaining}天")
                                        daysRemaining <= group.product.warningDaysBefore -> Triple(WarningOrange.copy(alpha = 0.15f), WarningOrangeText, "临期 ${daysRemaining}天")
                                        daysRemaining <= group.product.discountDaysBefore -> Triple(PromoYellowContainer, PromoAmberText, "打折 ${daysRemaining}天")
                                        else -> Triple(ShelfGuardGreen.copy(alpha = 0.14f), ShelfGuardGreen, "剩 ${daysRemaining}天")
                                    }

                                    Surface(shape = RoundedCornerShape(4.dp), color = badgeBg) {
                                        Text(
                                            text = badgeText,
                                            color = badgeColor,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (batch.status != BatchStatus.ACTIVE) {
                                            OutlinedButton(
                                                onClick = { onStatusChange(batch.batchId, BatchStatus.ACTIVE) },
                                                modifier = Modifier.height(34.dp),
                                                shape = RoundedCornerShape(6.dp),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                            ) {
                                                Text("恢复在架", fontSize = 12.sp)
                                            }
                                        }
                                        if (batch.status != BatchStatus.DISCOUNTED) {
                                            OutlinedButton(
                                                onClick = { onStatusChange(batch.batchId, BatchStatus.DISCOUNTED) },
                                                modifier = Modifier.height(34.dp),
                                                shape = RoundedCornerShape(6.dp),
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PromoAmberText),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                            ) {
                                                Text("折价", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        if (batch.status != BatchStatus.REMOVED) {
                                            OutlinedButton(
                                                onClick = { onStatusChange(batch.batchId, BatchStatus.REMOVED) },
                                                modifier = Modifier.height(34.dp),
                                                shape = RoundedCornerShape(6.dp),
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpiredRed),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                            ) {
                                                Text("下架", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }

                                    IconButton(
                                        onClick = { onDeleteBatch(batch) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "删除批次", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProductThresholdDialog(
    product: ProductEntity,
    onDismiss: () -> Unit,
    onSave: (Int, Int) -> Unit
) {
    var warningDays by remember { mutableStateOf(product.warningDaysBefore.toString()) }
    var discountDays by remember { mutableStateOf(product.discountDaysBefore.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("调节商品预警阈值") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("商品: ${product.name}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("条码: ${product.barcode}", fontSize = 12.sp, color = Color.Gray, fontFamily = FontFamily.Monospace)

                OutlinedTextField(
                    value = warningDays,
                    onValueChange = { warningDays = it.filter { ch -> ch.isDigit() } },
                    label = { Text("临期提前天数") },
                    placeholder = { Text("单位：天") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = discountDays,
                    onValueChange = { discountDays = it.filter { ch -> ch.isDigit() } },
                    label = { Text("打折提前天数") },
                    placeholder = { Text("单位：天") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("常用预设 (点击快速填入):", fontSize = 11.sp, color = Color.Gray)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { warningDays = "60"; discountDays = "90" },
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("60/90天", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { warningDays = "30"; discountDays = "45" },
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("30/45天", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { warningDays = "15"; discountDays = "20" },
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("15/20天", fontSize = 11.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val warn = warningDays.toIntOrNull() ?: product.warningDaysBefore
                    val disc = discountDays.toIntOrNull() ?: product.discountDaysBefore
                    onSave(warn, disc)
                }
            ) {
                Text("保存并生效")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
