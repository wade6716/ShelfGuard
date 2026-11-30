package com.shelfguard.app.ui.sync

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shelfguard.app.core.feedback.FeedbackMode
import com.shelfguard.app.core.feedback.TtsEngineStatus
import com.shelfguard.app.core.update.AppUpdateManager
import com.shelfguard.app.core.update.UpdateUiState
import com.shelfguard.app.ui.common.InfoIconButton
import com.shelfguard.app.ui.common.ThresholdRulesDialog
import com.shelfguard.app.ui.theme.ExpiredRed
import com.shelfguard.app.ui.theme.ShelfGuardGreen
import com.shelfguard.app.ui.theme.WarningOrange
import com.shelfguard.app.ui.theme.WarningOrangeText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SyncScreen(
    viewModel: SyncViewModel,
    onOpenGuide: () -> Unit,
    onOpenAuth: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val updateUiState by viewModel.updateUiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    var showThresholdRulesDialog by remember { mutableStateOf(false) }
    var showCleanupConfirmDialog by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) viewModel.exportBackup(uri)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.restoreBackup(uri)
    }

    LaunchedEffect(Unit) {
        viewModel.refreshStatus()
    }

    LaunchedEffect(uiState.snackbarMessage) {
        uiState.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissMessage()
        }
    }

    val timeFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "设置",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            // 1. 门店与账号
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (uiState.session.isLoggedIn) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    }
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (uiState.session.isLoggedIn) Icons.Default.Store else Icons.Default.Storefront,
                                contentDescription = null,
                                tint = ShelfGuardGreen,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (uiState.session.isLoggedIn) uiState.session.storeName else "本地模式（未登录）",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (uiState.session.isLoggedIn) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (uiState.session.role == "ADMIN") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = if (uiState.session.role == "ADMIN") "店长" else "成员",
                                        color = if (uiState.session.role == "ADMIN") MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            InfoIconButton(
                                title = "账号与数据说明",
                                message = "• 不登录即本地模式，所有核心功能均可完整离线使用。\n• 登录同一门店后，商品名称与保质期资料会在成员间自动共享。\n• 每台设备的在架批次与商品照片始终独立保管，互不混杂。"
                            )
                        }
                    }

                    if (uiState.session.isLoggedIn) {
                        Text(
                            text = "门店码: ${uiState.session.storeCode}  |  当前账号: ${uiState.session.displayName} (${uiState.session.username})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        OutlinedButton(
                            onClick = onOpenAuth,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (uiState.session.isLoggedIn) "切换账号 / 门店" else "登录 / 加入门店")
                        }
                    }
                }
            }

            // 2. 理货偏好与预警规则
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Tune, contentDescription = null, tint = ShelfGuardGreen, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("偏好与预警规则", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        InfoIconButton(
                            title = "偏好与提醒说明",
                            message = "• 声音模式可切换语音播报、提示音或静音震动。\n• 预警规则支持按不同保质期分别设置临期和打折提醒天数。\n• 开启晨检提醒后，每天 07:30 会自动检查并推送临期商品通知。"
                        )
                    }

                    // Sound Feedback Mode Picker
                    Text("声音与播报模式", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FeedbackMode.values().forEach { mode ->
                            val isSel = uiState.feedbackMode == mode
                            val icon = when (mode) {
                                FeedbackMode.VOICE -> Icons.Default.VolumeUp
                                FeedbackMode.BEEP_ONLY -> Icons.Default.Notifications
                                FeedbackMode.SILENT_VIBRATE -> Icons.Default.Vibration
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isSel) ShelfGuardGreen else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { viewModel.setFeedbackMode(mode) }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = if (isSel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = mode.label,
                                        color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.feedbackMode == FeedbackMode.VOICE) {
                        if (uiState.ttsStatus == TtsEngineStatus.UNAVAILABLE) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = WarningOrange.copy(alpha = 0.12f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "未检测到可用中文语音引擎，请前往系统「文字转语音」启用或安装语音包",
                                        color = WarningOrangeText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                val candidates = listOf(
                                                    Intent("com.android.settings.TTS_SETTINGS"),
                                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                                                    Intent(Settings.ACTION_SETTINGS)
                                                )
                                                for (intent in candidates) {
                                                    try {
                                                        context.startActivity(intent)
                                                        break
                                                    } catch (_: Throwable) {
                                                    }
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                            modifier = Modifier.height(32.dp)
                                        ) {
                                            Text("打开系统语音设置", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                        TextButton(
                                            onClick = { viewModel.retryTtsAndTest() },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                            modifier = Modifier.height(32.dp)
                                        ) {
                                            Text("重试", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        } else if (uiState.ttsStatus == TtsEngineStatus.READY && viewModel.isMediaVolumeMuted()) {
                            Text(
                                text = "💡 当前媒体音量为 0，请按音量+键调大媒体音量以听清语音提示",
                                color = WarningOrangeText,
                                fontSize = 12.sp
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showThresholdRulesDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("配置 6 档保质期预警与打折天数", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = { viewModel.resetMorningCheckSchedule() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("重置每日 07:30 晨检定时提醒")
                    }
                }
            }

            // 3. 云端同步与数据备份
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("云端同步与数据备份", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.width(4.dp))
                            InfoIconButton(
                                title = "同步与备份说明",
                                message = "• 本地数据随时可用，登录并联网后会自动同步商品资料。\n• 导出备份会将商品、批次及照片打包保存，换机时可一键恢复。\n• 清理记录仅移除 90 天前已下架或已售罄的历史条目，不影响在架商品。"
                            )
                        }
                        val (badgeColor, badgeText) = when {
                            !uiState.session.isLoggedIn -> Color.Gray to "本地模式"
                            !uiState.isNetworkOnline -> WarningOrangeText to "离线等待联网"
                            uiState.lastSyncError.isNotBlank() -> ExpiredRed to "同步有异常"
                            else -> ShelfGuardGreen to "网络已连接"
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = badgeColor.copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!uiState.isNetworkOnline) {
                                    Icon(Icons.Default.CloudOff, contentDescription = null, tint = badgeColor, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(3.dp))
                                }
                                Text(text = badgeText, color = badgeColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // Local Storage & Sync Stats
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("店内商品", fontSize = 11.sp, color = Color.Gray)
                            Text("${uiState.productCount} 件", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        Column {
                            Text("批次记录", fontSize = 11.sp, color = Color.Gray)
                            Text("${uiState.batchCount} 条", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        Column {
                            Text("待上传", fontSize = 11.sp, color = Color.Gray)
                            Text(
                                "${uiState.pendingCount} 条",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (uiState.pendingCount > 0) WarningOrange else ShelfGuardGreen
                            )
                        }
                        Column {
                            Text("实物图", fontSize = 11.sp, color = Color.Gray)
                            Text(uiState.storageStats.formattedSize, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = ShelfGuardGreen)
                        }
                    }

                    if (uiState.lastSyncSuccessTime > 0L) {
                        Text(
                            text = "上次同步成功: ${timeFormat.format(Date(uiState.lastSyncSuccessTime))}",
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                    }

                    if (uiState.failedCount > 0 || uiState.lastSyncError.isNotBlank()) {
                        Surface(
                            color = ExpiredRed.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (uiState.failedCount > 0) "有 ${uiState.failedCount} 条数据未能同步" else "同步提示: ${uiState.lastSyncError}",
                                    color = ExpiredRed,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                if (uiState.failedCount > 0) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { viewModel.retryFailedMutations() }) {
                                            Text("立即重试", fontSize = 12.sp)
                                        }
                                        TextButton(onClick = { viewModel.clearFailedMutations() }) {
                                            Text("忽略", fontSize = 12.sp, color = Color.Gray)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        onClick = { viewModel.triggerImmediateSync() },
                        enabled = !uiState.isSyncingNow,
                        colors = ButtonDefaults.buttonColors(containerColor = ShelfGuardGreen),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        if (uiState.isSyncingNow) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("正在同步门店商品库...")
                        } else {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("立即同步门店商品库", fontWeight = FontWeight.Bold)
                        }
                    }

                    if (uiState.isOperatingBackup) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = uiState.backupStatusText, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                                exportLauncher.launch("shelfguard_backup_$timestamp.zip")
                            },
                            enabled = !uiState.isOperatingBackup,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("导出备份", fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                importLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                            },
                            enabled = !uiState.isOperatingBackup,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("从备份包恢复", fontSize = 12.sp)
                        }
                    }

                    OutlinedButton(
                        onClick = { showCleanupConfirmDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("清理 90 天前已下架/已售罄记录", fontSize = 12.sp)
                    }
                }
            }

            // 4. 使用手册与版本更新
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("帮助与关于", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "v${uiState.currentVersionName}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = ShelfGuardGreen
                        )
                    }

                    Button(
                        onClick = onOpenGuide,
                        colors = ButtonDefaults.buttonColors(containerColor = ShelfGuardGreen),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("查看使用手册", fontWeight = FontWeight.Bold)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "启动时自动检查新版本", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Switch(
                            checked = uiState.autoCheckUpdate,
                            onCheckedChange = { viewModel.setAutoCheckUpdate(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = ShelfGuardGreen
                            )
                        )
                    }

                    OutlinedButton(
                        onClick = { viewModel.checkForUpdatesManually() },
                        enabled = !uiState.isCheckingUpdate && updateUiState !is UpdateUiState.Downloading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (uiState.isCheckingUpdate || updateUiState is UpdateUiState.Checking) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("正在检查新版本...")
                        } else {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("检查新版本")
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdateManager.GITHUB_REPO_URL))
                                try {
                                    context.startActivity(intent)
                                } catch (_: ActivityNotFoundException) {
                                    viewModel.showMessage("未找到可用浏览器，请手动访问 ${AppUpdateManager.GITHUB_REPO_URL}")
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Code,
                                contentDescription = null,
                                tint = ShelfGuardGreen,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "GitHub 开源仓库",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = AppUpdateManager.GITHUB_REPO_URL,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.OpenInBrowser,
                                contentDescription = "在浏览器中打开",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        if (showThresholdRulesDialog) {
            ThresholdRulesDialog(
                thresholdConfigManager = viewModel.thresholdConfigManager,
                onDismiss = { showThresholdRulesDialog = false },
                onSaveAndRecalculate = { rules ->
                    viewModel.applyThresholdRules(rules)
                }
            )
        }

        if (showCleanupConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showCleanupConfirmDialog = false },
                title = { Text("清理历史归档记录") },
                text = { Text("将删除 90 天前已下架或已售罄的历史记录，不影响当前在架商品。") },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.cleanupOldArchivedBatches(90)
                            showCleanupConfirmDialog = false
                        }
                    ) {
                        Text("确认清理")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCleanupConfirmDialog = false }) { Text("取消") }
                }
            )
        }
    }
}
