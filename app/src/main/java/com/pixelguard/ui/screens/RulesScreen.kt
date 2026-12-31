package com.pixelguard.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixelguard.core.model.AutomationRule
import com.pixelguard.core.model.KillMode
import com.pixelguard.core.model.TriggerType
import com.pixelguard.ui.PixelGuardUiState

@Composable
fun RulesScreen(
    state: PixelGuardUiState,
    onToggleRule: (AutomationRule) -> Unit,
    onTestRunRule: (AutomationRule) -> Unit,
    onAddCustomRule: (
        name: String,
        triggerType: TriggerType,
        batteryThreshold: Int,
        thermalThreshold: Float,
        killMode: KillMode,
        restrictBucket: Boolean,
        restrictBgOps: Boolean,
        enablePowerSaver: Boolean
    ) -> Unit,
    onDeleteRule: (String) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }

    if (showAddDialog) {
        AddRuleDialog(
            onDismiss = { showAddDialog = false },
            onSave = { name, trigger, bat, temp, mode, bucket, ops, ps ->
                showAddDialog = false
                onAddCustomRule(name, trigger, bat, temp, mode, bucket, ops, ps)
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "自動化情境省電規則",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "事件驅動與低頻排程，離開情境自動還原系統設定",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Text("新增")
                }
            }
        }

        items(state.rules, key = { it.id }) { rule ->
            RuleCard(
                rule = rule,
                canExecute = state.shizuku.isReady && !state.isBusyAction,
                isCustom = rule.id.startsWith("custom_"),
                onToggle = { onToggleRule(rule) },
                onTestRun = { onTestRunRule(rule) },
                onDelete = { onDeleteRule(rule.id) }
            )
        }
    }
}

@Composable
private fun RuleCard(
    rule: AutomationRule,
    canExecute: Boolean,
    isCustom: Boolean,
    onToggle: () -> Unit,
    onTestRun: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = if (rule.isActiveNow) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = rule.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (rule.isActiveNow) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "生效中",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                    Text(
                        text = "觸發：${rule.describeTrigger()}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Switch(checked = rule.enabled, onCheckedChange = { onToggle() })
            }

            Text(
                text = rule.describeActions(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isCustom) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "刪除規則",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
                TextButton(onClick = onTestRun, enabled = canExecute) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Text("立即試跑")
                }
            }
        }
    }
}

@Composable
private fun AddRuleDialog(
    onDismiss: () -> Unit,
    onSave: (String, TriggerType, Int, Float, KillMode, Boolean, Boolean, Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var trigger by remember { mutableStateOf(TriggerType.BATTERY_LOW) }
    var batteryPct by remember { mutableIntStateOf(25) }
    var thermalC by remember { mutableFloatStateOf(39.0f) }
    var killMode by remember { mutableStateOf(KillMode.SMART) }
    var restrictBucket by remember { mutableStateOf(true) }
    var restrictBgOps by remember { mutableStateOf(true) }
    var enablePowerSaver by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新增自動化省電規則") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("規則名稱") },
                    placeholder = { Text("例如：外出續航優先") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("觸發條件", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(TriggerType.BATTERY_LOW, TriggerType.TENSOR_THERMAL).forEach { t ->
                        FilterChip(
                            selected = trigger == t,
                            onClick = { trigger = t },
                            label = { Text(t.labelZh) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(TriggerType.NIGHT_SCHEDULE, TriggerType.CHARGING_STATE).forEach { t ->
                        FilterChip(
                            selected = trigger == t,
                            onClick = { trigger = t },
                            label = { Text(t.labelZh) }
                        )
                    }
                }

                if (trigger == TriggerType.BATTERY_LOW) {
                    Text("電量門檻：≤ $batteryPct%", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = batteryPct.toFloat(),
                        onValueChange = { batteryPct = it.toInt() },
                        valueRange = 5f..50f
                    )
                } else if (trigger == TriggerType.TENSOR_THERMAL) {
                    Text("溫度門檻：≥ %.1f°C".format(thermalC), style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = thermalC,
                        onValueChange = { thermalC = it },
                        valueRange = 36f..43f
                    )
                }

                if (trigger != TriggerType.CHARGING_STATE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = killMode == KillMode.SMART,
                            onClick = { killMode = KillMode.SMART },
                            label = { Text("智慧清理") }
                        )
                        FilterChip(
                            selected = killMode == KillMode.DEEP,
                            onClick = { killMode = KillMode.DEEP },
                            label = { Text("深度停止") }
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = restrictBucket, onCheckedChange = { restrictBucket = it })
                        Text("待機分組降級至 Restricted", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = restrictBgOps, onCheckedChange = { restrictBgOps = it })
                        Text("封鎖背景喚醒 (AppOps)", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = enablePowerSaver, onCheckedChange = { enablePowerSaver = it })
                        Text("聯動系統省電模式", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(name, trigger, batteryPct, thermalC, killMode, restrictBucket, restrictBgOps, enablePowerSaver)
            }) { Text("儲存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
