package com.shelfguard.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.ui.graphics.vector.ImageVector

enum class AppScreen(
    val title: String,
    val icon: ImageVector
) {
    SCANNER("理货", Icons.Default.QrCodeScanner),
    DASHBOARD("巡检", Icons.Default.EventBusy),
    BATCHES("台账", Icons.Default.DateRange),
    CATALOG("商品", Icons.Default.Inventory2),
    SYNC("我的", Icons.Default.Person)
}
