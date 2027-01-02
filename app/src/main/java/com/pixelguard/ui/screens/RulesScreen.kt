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
    val s = com.pixelguard.ui.i18n.LocalAppStrings.current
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
                        text = s.rulesHeaderTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = s.rulesHeaderSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Text(s.addBtn)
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
    val s = com.pixelguard.ui.i18n.LocalAppStrings.current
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
                                    text = s.ruleActiveBadge,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                    Text(
                        text = "${s.ruleTriggerPrefix}${rule.describeTrigger()}",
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
                            contentDescription = s.deleteRuleDesc,
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
                TextButton(onClick = onTestRun, enabled = canExecute) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Text(s.testRunBtn)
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
    val s = com.pixelguard.ui.i18n.LocalAppStrings.current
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
        title = { Text(s.addRuleDialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(s.ruleNameLabel) },
                    placeholder = { Text(s.ruleNamePlaceholder) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(s.triggerConditionLabel, style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(TriggerType.BATTERY_LOW, TriggerType.TENSOR_THERMAL).forEach { t ->
                        com.pixelguard.ui.components.PixelOptionChip(
                            selected = trigger == t,
                            onClick = { trigger = t },
                            label = s.triggerTypeLabel(t),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(TriggerType.NIGHT_SCHEDULE, TriggerType.CHARGING_STATE).forEach { t ->
                        com.pixelguard.ui.components.PixelOptionChip(
                            selected = trigger == t,
                            onClick = { trigger = t },
                            label = s.triggerTypeLabel(t),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (trigger == TriggerType.BATTERY_LOW) {
                    Text(s.batteryThresholdLabel(batteryPct), style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = batteryPct.toFloat(),
                        onValueChange = { batteryPct = it.toInt() },
                        valueRange = 5f..50f
                    )
                } else if (trigger == TriggerType.TENSOR_THERMAL) {
                    val tempStr = java.lang.String.format(java.util.Locale.US, "%.1f", thermalC)
                    Text(s.thermalThresholdLabel(tempStr), style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = thermalC,
                        onValueChange = { thermalC = it },
                        valueRange = 36f..43f
                    )
                }

                if (trigger != TriggerType.CHARGING_STATE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        com.pixelguard.ui.components.PixelOptionChip(
                            selected = killMode == KillMode.SMART,
                            onClick = { killMode = KillMode.SMART },
                            label = s.ruleKillSmartChip,
                            modifier = Modifier.weight(1f)
                        )
                        com.pixelguard.ui.components.PixelOptionChip(
                            selected = killMode == KillMode.DEEP,
                            onClick = { killMode = KillMode.DEEP },
                            label = s.ruleKillDeepChip,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = restrictBucket, onCheckedChange = { restrictBucket = it })
                        Text(s.ruleCheckRestrictBucket, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = restrictBgOps, onCheckedChange = { restrictBgOps = it })
                        Text(s.ruleCheckRestrictBgOps, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = enablePowerSaver, onCheckedChange = { enablePowerSaver = it })
                        Text(s.ruleCheckPowerSaver, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(name, trigger, batteryPct, thermalC, killMode, restrictBucket, restrictBgOps, enablePowerSaver)
            }) { Text(s.saveBtn) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancelBtn) }
        }
    )
}
