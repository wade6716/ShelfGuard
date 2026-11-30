package com.shelfguard.app.ui.catalog

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import com.shelfguard.app.ui.common.BarcodeTailText
import com.shelfguard.app.ui.common.CompactActionButton
import com.shelfguard.app.ui.common.CompactSearchField
import com.shelfguard.app.ui.common.CompactSquareIconButton
import com.shelfguard.app.ui.common.FullscreenImageViewerDialog
import com.shelfguard.app.ui.common.InfoIconButton
import com.shelfguard.app.ui.common.QuickBarcodeScannerDialog
import com.shelfguard.app.ui.common.ThresholdRulesDialog
import com.shelfguard.app.ui.theme.ShelfGuardGreen
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun CatalogScreen(
    viewModel: CatalogViewModel,
    modifier: Modifier = Modifier
) {
    val products by viewModel.products.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val quickFilter by viewModel.quickFilter.collectAsState()
    val selectedZone by viewModel.selectedZone.collectAsState()
    val availableZones by viewModel.availableZones.collectAsState()
    val canBulkDelete by viewModel.canBulkDelete.collectAsState()
    val importMessage by viewModel.importStatusMessage.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var showEditDialog by remember { mutableStateOf<ProductEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showThresholdRulesDialog by remember { mutableStateOf(false) }
    var showBarcodeScanner by remember { mutableStateOf(false) }

    var isBatchMode by remember { mutableStateOf(false) }
    val selectedBarcodes = remember { mutableStateListOf<String>() }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    var viewingImageFile by remember { mutableStateOf<File?>(null) }
    var viewingImageTitle by remember { mutableStateOf("") }
    var viewingImageSubtitle by remember { mutableStateOf("") }

    val csvPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                viewModel.importCsv(inputStream)
            }
        }
    }

    LaunchedEffect(importMessage) {
        importMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.dismissImportStatus()
        }
    }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {

            val topBarHeight = 44.dp
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompactSearchField(
                    value = searchQuery,
                    onValueChange = { viewModel.onSearchQueryChanged(it) },
                    placeholder = "搜条码或品名",
                    height = topBarHeight,
                    onScanClick = { showBarcodeScanner = true },
                    modifier = Modifier.weight(1f)
                )

                CompactSquareIconButton(
                    onClick = { showThresholdRulesDialog = true },
                    icon = Icons.Default.Tune,
                    contentDescription = "阈值规则配置",
                    size = topBarHeight,
                    iconSize = 20.dp,
                    cornerRadius = 10.dp
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Quick Filters (No Image / Unnamed / Shelf Zone)
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(CatalogQuickFilter.values()) { filter ->
                    FilterChip(
                        selected = quickFilter == filter,
                        onClick = { viewModel.setQuickFilter(filter) },
                        label = { Text(filter.label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ShelfGuardGreen.copy(alpha = 0.2f),
                            selectedLabelColor = ShelfGuardGreen
                        )
                    )
                }
                items(availableZones) { zone ->
                    FilterChip(
                        selected = selectedZone == zone,
                        onClick = { viewModel.setSelectedZone(if (selectedZone == zone) null else zone) },
                        label = { Text(zone, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }

            if (isBatchMode) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "已选 ${selectedBarcodes.size} / ${products.size} 项",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                if (selectedBarcodes.size == products.size && products.isNotEmpty()) {
                                    selectedBarcodes.clear()
                                } else {
                                    selectedBarcodes.clear()
                                    selectedBarcodes.addAll(products.map { it.barcode })
                                }
                            }
                        ) {
                            Text(if (selectedBarcodes.size == products.size && products.isNotEmpty()) "取消全选" else "全选")
                        }

                        Button(
                            onClick = { showBatchDeleteConfirm = true },
                            enabled = selectedBarcodes.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("删除 (${selectedBarcodes.size})")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "共 ${products.size} 件商品",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.Gray
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactActionButton(
                        onClick = {
                            if (!canBulkDelete) {
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("批量删除仅限店长账号操作")
                                }
                            } else {
                                isBatchMode = !isBatchMode
                                if (!isBatchMode) selectedBarcodes.clear()
                            }
                        },
                        text = if (isBatchMode) "退出" else "批量",
                        height = 36.dp,
                        containerColor = Color.Transparent,
                        contentColor = if (canBulkDelete) MaterialTheme.colorScheme.primary else Color.Gray,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        horizontalPadding = 10.dp,
                        cornerRadius = 8.dp,
                        fontSize = 12.sp
                    )

                    CompactActionButton(
                        onClick = { csvPickerLauncher.launch("*/*") },
                        text = "导入",
                        icon = Icons.Default.UploadFile,
                        height = 36.dp,
                        containerColor = ShelfGuardGreen,
                        contentColor = Color.White,
                        horizontalPadding = 10.dp,
                        cornerRadius = 8.dp,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(products, key = { it.barcode }) { product ->
                    val isSelected = selectedBarcodes.contains(product.barcode)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isBatchMode) {
                                    if (isSelected) selectedBarcodes.remove(product.barcode)
                                    else selectedBarcodes.add(product.barcode)
                                } else {
                                    showEditDialog = product
                                }
                            },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                            else MaterialTheme.colorScheme.surface
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isBatchMode) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { checked ->
                                        if (checked) selectedBarcodes.add(product.barcode)
                                        else selectedBarcodes.remove(product.barcode)
                                    }
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }

                            val imageFile = remember(product.imagePath) {
                                product.imagePath?.let { File(context.filesDir, it) }?.takeIf { it.exists() }
                            }
                            Surface(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        if (imageFile != null) {
                                            viewingImageFile = imageFile
                                            viewingImageTitle = product.name
                                            viewingImageSubtitle = "条码: ${product.barcode}  货架: ${product.categoryZone}"
                                        }
                                    },
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                if (imageFile != null) {
                                    AsyncImage(
                                        model = imageFile,
                                        contentDescription = product.name,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Inventory2,
                                            contentDescription = null,
                                            tint = Color.Gray,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = product.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                BarcodeTailText(
                                    barcode = product.barcode,
                                    prefix = "条码 ",
                                    suffix = " · ${product.categoryZone}"
                                )
                            }
                            OutlinedButton(
                                onClick = { showEditDialog = product },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                val unitStr = when (product.shelfLifeUnit) {
                                    ShelfLifeUnit.DAY -> "天"
                                    ShelfLifeUnit.MONTH -> "个月"
                                    ShelfLifeUnit.YEAR -> "年"
                                    ShelfLifeUnit.EXP_ONLY -> "仅到期日"
                                }
                                Text(
                                    text = if (product.shelfLifeUnit == ShelfLifeUnit.EXP_ONLY)
                                        "仅到期日"
                                    else
                                        "${product.shelfLifeValue}$unitStr ✎",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateDialog = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
            containerColor = ShelfGuardGreen,
            contentColor = Color.White
        ) {
            Icon(Icons.Default.Add, contentDescription = "新增商品")
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        if (showBarcodeScanner) {
            QuickBarcodeScannerDialog(
                title = "扫码查找店内商品",
                onBarcodeScanned = { code ->
                    showBarcodeScanner = false
                    viewModel.onSearchQueryChanged(code)
                },
                onDismiss = { showBarcodeScanner = false }
            )
        }

        if (showCreateDialog || showEditDialog != null) {
            val target = showEditDialog
            ProductEditDialog(
                initialProduct = target,
                canDelete = canBulkDelete,
                onDismiss = {
                    showCreateDialog = false
                    showEditDialog = null
                },
                onSave = { barcode, name, spec, zone, shelfLifeValue, unit, warnDays, discDays ->
                    viewModel.saveProduct(
                        barcode = barcode,
                        name = name,
                        spec = spec,
                        categoryZone = zone,
                        shelfLifeValue = shelfLifeValue,
                        shelfLifeUnit = unit,
                        warningDaysBefore = warnDays,
                        discountDaysBefore = discDays,
                        imagePath = target?.imagePath
                    )
                    showCreateDialog = false
                    showEditDialog = null
                },
                onDelete = if (target != null && canBulkDelete) {
                    {
                        viewModel.deleteProduct(target.barcode)
                        showEditDialog = null
                    }
                } else null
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

        if (viewingImageFile != null) {
            FullscreenImageViewerDialog(
                imageFile = viewingImageFile,
                title = viewingImageTitle,
                subtitle = viewingImageSubtitle,
                onDismiss = { viewingImageFile = null }
            )
        }

        if (showBatchDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showBatchDeleteConfirm = false },
                title = { Text("批量删除确认") },
                text = { Text("确定要删除选中的 ${selectedBarcodes.size} 件商品及其所有在架批次吗？此操作无法撤销。") },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.deleteProducts(selectedBarcodes.toSet())
                            selectedBarcodes.clear()
                            isBatchMode = false
                            showBatchDeleteConfirm = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("确认删除")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showBatchDeleteConfirm = false }) {
                        Text("取消")
                    }
                }
            )
        }
    }
}

@Composable
private fun ProductEditDialog(
    initialProduct: ProductEntity?,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Int, ShelfLifeUnit, Int?, Int?) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    var barcode by remember { mutableStateOf(initialProduct?.barcode.orEmpty()) }
    var name by remember { mutableStateOf(initialProduct?.name.orEmpty()) }
    var spec by remember { mutableStateOf(initialProduct?.spec.orEmpty()) }
    var zone by remember { mutableStateOf(initialProduct?.categoryZone ?: "默认货架") }
    var shelfLifeValue by remember { mutableStateOf((initialProduct?.shelfLifeValue ?: 180).toString()) }
    var shelfLifeUnit by remember { mutableStateOf(initialProduct?.shelfLifeUnit ?: ShelfLifeUnit.DAY) }
    var warningDaysBefore by remember { mutableStateOf(initialProduct?.warningDaysBefore?.toString() ?: "") }
    var discountDaysBefore by remember { mutableStateOf(initialProduct?.discountDaysBefore?.toString() ?: "") }

    var showConfirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialProduct != null) "编辑商品保质期与预警" else "新增商品") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = barcode,
                    onValueChange = { if (initialProduct == null) barcode = it },
                    label = { Text("条形码") },
                    enabled = initialProduct == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("商品名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = zone,
                    onValueChange = { zone = it },
                    label = { Text("货架分区") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = shelfLifeValue,
                        onValueChange = { shelfLifeValue = it.filter { ch -> ch.isDigit() } },
                        label = { Text("保质期") },
                        placeholder = { Text("如 180") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedButton(
                        onClick = {
                            shelfLifeUnit = when (shelfLifeUnit) {
                                ShelfLifeUnit.DAY -> ShelfLifeUnit.MONTH
                                ShelfLifeUnit.MONTH -> ShelfLifeUnit.YEAR
                                ShelfLifeUnit.YEAR -> ShelfLifeUnit.EXP_ONLY
                                ShelfLifeUnit.EXP_ONLY -> ShelfLifeUnit.DAY
                            }
                        },
                        modifier = Modifier.weight(1f).align(Alignment.CenterVertically)
                    ) {
                        val text = when (shelfLifeUnit) {
                            ShelfLifeUnit.DAY -> "单位: 天"
                            ShelfLifeUnit.MONTH -> "单位: 月"
                            ShelfLifeUnit.YEAR -> "单位: 年"
                            ShelfLifeUnit.EXP_ONLY -> "仅到期"
                        }
                        Text(text)
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("自定义提醒天数", fontSize = 12.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.width(2.dp))
                    InfoIconButton(
                        title = "自定义提醒说明",
                        message = "留空时将按商品保质期自动使用默认预警天数；填写后仅对当前商品生效。"
                    )
                }

                OutlinedTextField(
                    value = warningDaysBefore,
                    onValueChange = { warningDaysBefore = it.filter { ch -> ch.isDigit() } },
                    label = { Text("提前预警天数") },
                    placeholder = { Text("留空用默认，如 60") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = discountDaysBefore,
                    onValueChange = { discountDaysBefore = it.filter { ch -> ch.isDigit() } },
                    label = { Text("提前打折天数") },
                    placeholder = { Text("留空用默认，如 90") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (barcode.isNotBlank() && name.isNotBlank()) {
                        val value = shelfLifeValue.toIntOrNull() ?: 180
                        val warn = warningDaysBefore.toIntOrNull()
                        val disc = discountDaysBefore.toIntOrNull()
                        onSave(barcode, name, spec, zone, value, shelfLifeUnit, warn, disc)
                    }
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (initialProduct != null && canDelete && onDelete != null) {
                    TextButton(
                        onClick = { showConfirmDelete = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("删除商品")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
            }
        }
    )

    if (showConfirmDelete) {
        AlertDialog(
            onDismissRequest = { showConfirmDelete = false },
            title = { Text("确认删除商品") },
            text = { Text("确定要删除商品 \"${name}\" (条码: $barcode) 及其在架批次记录吗？此操作无法撤销。") },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDelete = false
                        onDelete?.invoke()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("确认删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDelete = false }) {
                    Text("取消")
                }
            }
        )
    }
}
