package com.shelfguard.app.ui.update

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shelfguard.app.core.update.AppUpdateInfo
import com.shelfguard.app.core.update.UpdateDownloadChannel
import com.shelfguard.app.core.update.UpdateUiState
import com.shelfguard.app.ui.theme.ExpiredRed
import com.shelfguard.app.ui.theme.ShelfGuardGreen
import java.io.File
import java.util.Locale

@Composable
fun UpdateDialog(
    updateUiState: UpdateUiState,
    onStartDownload: (AppUpdateInfo, UpdateDownloadChannel) -> Unit,
    onInstallApk: (File) -> Unit,
    onDismiss: () -> Unit
) {
    when (updateUiState) {
        is UpdateUiState.UpdateAvailable -> {
            val info = updateUiState.updateInfo
            var selectedChannel by remember(info.versionName) {
                mutableStateOf(
                    if (info.supabaseDownloadUrl.isNotBlank()) UpdateDownloadChannel.SUPABASE
                    else UpdateDownloadChannel.GITHUB
                )
            }
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = null,
                        tint = ShelfGuardGreen,
                        modifier = Modifier.size(36.dp)
                    )
                },
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "发现新版本 ${info.versionName}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (info.publishedDate.isNotEmpty()) {
                            Text(
                                text = "发布于 ${info.publishedDate} • ${formatBytes(info.apkSize)}",
                                fontSize = 12.sp,
                                color = Color.Gray
                            )
                        }
                    }
                },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = info.releaseTitle,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )

                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 80.dp, max = 140.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .padding(12.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = info.releaseNotes,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (info.hasMultipleSources) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "选择下载来源",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                UpdateDownloadChannel.values().forEach { channel ->
                                    val isSelected = selectedChannel == channel
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSelected) {
                                            ShelfGuardGreen.copy(alpha = 0.1f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                        },
                                        border = BorderStroke(
                                            width = 1.dp,
                                            color = if (isSelected) ShelfGuardGreen else Color.Transparent
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { selectedChannel = channel }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = { selectedChannel = channel },
                                                colors = RadioButtonDefaults.colors(selectedColor = ShelfGuardGreen),
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column {
                                                Text(
                                                    text = channel.label,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isSelected) ShelfGuardGreen else MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = channel.subtitle,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { onStartDownload(info, selectedChannel) },
                        colors = ButtonDefaults.buttonColors(containerColor = ShelfGuardGreen)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("立即更新")
                    }
                },
                dismissButton = if (!info.isForceUpdate) {
                    {
                        TextButton(onClick = onDismiss) {
                            Text("稍后提醒", color = Color.Gray)
                        }
                    }
                } else null
            )
        }

        is UpdateUiState.Downloading -> {
            val percent = updateUiState.progressPercent
            AlertDialog(
                onDismissRequest = {},
                icon = {
                    CircularProgressIndicator(
                        modifier = Modifier.size(36.dp),
                        color = ShelfGuardGreen,
                        strokeWidth = 3.dp
                    )
                },
                title = {
                    Text(
                        text = "正在下载更新包...",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (percent >= 0) {
                            LinearProgressIndicator(
                                progress = (percent / 100f).coerceIn(0f, 1f),
                                modifier = Modifier.fillMaxWidth().height(8.dp),
                                color = ShelfGuardGreen,
                                trackColor = ShelfGuardGreen.copy(alpha = 0.2f)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(text = "$percent%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ShelfGuardGreen)
                                Text(
                                    text = "${formatBytes(updateUiState.downloadedBytes)} / ${formatBytes(updateUiState.totalBytes)}",
                                    fontSize = 12.sp,
                                    color = Color.Gray
                                )
                            }
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(8.dp),
                                color = ShelfGuardGreen
                            )
                            Text(
                                text = "已下载 ${formatBytes(updateUiState.downloadedBytes)}",
                                fontSize = 12.sp,
                                color = Color.Gray
                            )
                        }
                    }
                },
                confirmButton = {}
            )
        }

        is UpdateUiState.DownloadComplete -> {
            val apkFile = updateUiState.apkFile
            val info = updateUiState.updateInfo
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = null,
                        tint = ShelfGuardGreen,
                        modifier = Modifier.size(36.dp)
                    )
                },
                title = {
                    Text(
                        text = "新版本已下载就绪",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = "新版本 ${info.versionName} 已下载完成，点击安装升级，现有数据不会丢失。",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    Button(
                        onClick = { onInstallApk(apkFile) },
                        colors = ButtonDefaults.buttonColors(containerColor = ShelfGuardGreen)
                    ) {
                        Text("立即安装")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("稍后安装", color = Color.Gray)
                    }
                }
            )
        }

        is UpdateUiState.Error -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Text("更新检查提示", fontWeight = FontWeight.Bold)
                },
                text = {
                    Text(updateUiState.message, fontSize = 14.sp, color = ExpiredRed)
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) {
                        Text("知道了")
                    }
                }
            )
        }

        else -> {}
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "大小未知"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1.0) {
        String.format(Locale.getDefault(), "%.1f MB", mb)
    } else {
        String.format(Locale.getDefault(), "%.0f KB", kb)
    }
}
