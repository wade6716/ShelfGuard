package com.shelfguard.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shelfguard.app.core.config.ShelfLifeBracket
import com.shelfguard.app.core.config.ThresholdConfigManager
import com.shelfguard.app.core.util.ExpiryCalculator
import com.shelfguard.app.ui.theme.PromoYellow
import com.shelfguard.app.ui.theme.ShelfGuardGreen
import com.shelfguard.app.ui.theme.WarningOrange

@Composable
fun ThresholdRulesDialog(
    thresholdConfigManager: ThresholdConfigManager,
    onDismiss: () -> Unit,
    onSaveAndRecalculate: (Map<ShelfLifeBracket, ExpiryCalculator.WarningThresholds>) -> Unit
) {
    val currentRules = remember {
        mutableStateMapOf<ShelfLifeBracket, Pair<Int, Int>>().apply {
            ShelfLifeBracket.values().forEach { b ->
                val t = thresholdConfigManager.getThresholds(b)
                put(b, Pair(t.warningDaysBefore, t.discountDaysBefore))
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("效期预警规则", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    InfoIconButton(
                        title = "预警规则说明",
                        message = "按商品保质期长短分别设定提前预警和打折提醒天数。\n保存后会自动更新现有在架商品的提醒时间。"
                    )
                }
                TextButton(
                    onClick = {
                        ShelfLifeBracket.values().forEach { b ->
                            currentRules[b] = Pair(b.defaultWarningDays, b.defaultDiscountDays)
                        }
                    }
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("恢复默认", fontSize = 12.sp)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShelfLifeBracket.values().forEach { bracket ->
                    val pair = currentRules[bracket] ?: Pair(bracket.defaultWarningDays, bracket.defaultDiscountDays)
                    val warningDays = pair.first
                    val discountDays = pair.second

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(bracket.label, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(bracket.description, fontSize = 11.sp, color = Color.Gray)
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // Warning Days Stepper
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = CircleShape,
                                        color = WarningOrange,
                                        modifier = Modifier.size(8.dp)
                                    ) {}
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("临期预警提前:", fontSize = 13.sp)
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            val step = if (warningDays > 30) 10 else (if (warningDays > 5) 5 else 1)
                                            val newWarn = (warningDays - step).coerceAtLeast(0)
                                            currentRules[bracket] = Pair(newWarn, discountDays)
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.Remove, contentDescription = "减少", modifier = Modifier.size(16.dp))
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier
                                            .border(1.dp, Color.LightGray.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 10.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "$warningDays 天",
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 13.sp,
                                            color = WarningOrange
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            val step = if (warningDays >= 30) 10 else (if (warningDays >= 5) 5 else 1)
                                            val newWarn = warningDays + step
                                            currentRules[bracket] = Pair(newWarn, discountDays)
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = "增加", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            // Discount Days Stepper
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = CircleShape,
                                        color = PromoYellow,
                                        modifier = Modifier.size(8.dp)
                                    ) {}
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("促销打折提前:", fontSize = 13.sp)
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            val step = if (discountDays > 30) 10 else (if (discountDays > 5) 5 else 1)
                                            val newDisc = (discountDays - step).coerceAtLeast(0)
                                            currentRules[bracket] = Pair(warningDays, newDisc)
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.Remove, contentDescription = "减少", modifier = Modifier.size(16.dp))
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier
                                            .border(1.dp, Color.LightGray.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 10.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "$discountDays 天",
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 13.sp,
                                            color = PromoYellow
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            val step = if (discountDays >= 30) 10 else (if (discountDays >= 5) 5 else 1)
                                            val newDisc = discountDays + step
                                            currentRules[bracket] = Pair(warningDays, newDisc)
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = "增加", modifier = Modifier.size(16.dp))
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
                onClick = {
                    val map = currentRules.mapValues {
                        ExpiryCalculator.WarningThresholds(it.value.first, it.value.second)
                    }
                    onSaveAndRecalculate(map)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = ShelfGuardGreen)
            ) {
                Text("保存并生效", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
