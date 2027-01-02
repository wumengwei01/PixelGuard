package com.pixelguard.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixelguard.core.model.KillMode
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.MemoryCleanMode
import com.pixelguard.core.model.MemoryCleanReport
import com.pixelguard.core.model.MemoryTelemetry
import com.pixelguard.core.model.PowerSamplePoint
import com.pixelguard.core.model.ProcessState
import com.pixelguard.ui.PixelGuardUiState
import kotlin.math.abs

@Composable
fun DashboardScreen(
    state: PixelGuardUiState,
    onSetKillMode: (KillMode) -> Unit,
    onOneTapKill: () -> Unit,
    onUnlockAllLocked: () -> Unit,
    onSetMemoryCleanMode: (MemoryCleanMode) -> Unit,
    onCleanMemory: () -> Unit,
    onSetHyperOsPowerMode: (com.pixelguard.core.model.HyperOsPowerMode) -> Unit,
    onSetVoltageGuardEnabled: (Boolean) -> Unit,
    onSetVoltageThresholdMv: (Int) -> Unit,
    onSetThermalCapC: (Float) -> Unit,
    onSetNotifyUnplug: (Boolean) -> Unit,
    onSetAutoMitigate: (Boolean) -> Unit,
    onOpenBatteryProtection: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onForceStopSingle: (ManagedAppInfo) -> Unit,
    onForceStopAndLockSingle: (ManagedAppInfo) -> Unit,
    onNavigateToApps: () -> Unit
) {
    val s = com.pixelguard.ui.i18n.LocalAppStrings.current
    val runningNonProtected = state.apps.count {
        !it.isProtected && it.processState == ProcessState.RUNNING_BACKGROUND
    }
    val frozenNonProtected = state.apps.count {
        !it.isProtected && it.processState == ProcessState.CACHED_FROZEN
    }
    val lockedCount = state.apps.count { it.isDeepLocked }
    val killCandidateCount = when (state.preferences.killMode) {
        KillMode.SMART -> runningNonProtected
        KillMode.DEEP -> runningNonProtected + frozenNonProtected
    }
    val topDrainers = state.apps
        .filter { !it.isProtected && it.processState == ProcessState.RUNNING_BACKGROUND }
        .sortedByDescending { it.drainScore }
        .take(5)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Telemetry Hero Card
        item {
            TelemetryHeroCard(
                state = state,
                runningCount = runningNonProtected,
                frozenCount = frozenNonProtected
            )
        }

        // 2. One-Tap Force-Stop & Lock Engine Card
        item {
            OneTapKillCard(
                mode = state.preferences.killMode,
                candidateCount = killCandidateCount,
                frozenCount = frozenNonProtected,
                lockedCount = lockedCount,
                chipLabel = state.device.chipLabel,
                shizukuReady = state.shizuku.isReady,
                isBusy = state.isBusyAction,
                onSetMode = onSetKillMode,
                onExecute = onOneTapKill,
                onUnlockAll = onUnlockAllLocked
            )
        }

        // 3. HyperOS 3-4 Battery Voltage & Charging Protection Guard Card
        item {
            VoltageGuardCard(
                state = state,
                onSetHyperOsPowerMode = onSetHyperOsPowerMode,
                onSetVoltageGuardEnabled = onSetVoltageGuardEnabled,
                onSetVoltageThresholdMv = onSetVoltageThresholdMv,
                onSetThermalCapC = onSetThermalCapC,
                onSetNotifyUnplug = onSetNotifyUnplug,
                onSetAutoMitigate = onSetAutoMitigate,
                onOpenBatteryProtection = onOpenBatteryProtection,
                onOpenDeveloperOptions = onOpenDeveloperOptions
            )
        }

        // 4. RAM Monitor & One-Tap Memory Cleaner Card
        item {
            MemoryCleanerCard(
                memory = state.memory,
                mode = state.memoryCleanMode,
                lastReport = state.lastMemoryClean,
                shizukuReady = state.shizuku.isReady,
                isBusy = state.isBusyAction,
                onSetMode = onSetMemoryCleanMode,
                onClean = onCleanMemory
            )
        }

        // 5. Power Trend Chart
        item {
            PowerTrendCard(history = state.powerHistory.takeLast(20))
        }

        // 5. Top Drainers Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = s.topDrainersTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = onNavigateToApps) {
                    Text(s.manageAllBtn)
                }
            }
        }

        if (topDrainers.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = if (state.shizuku.isReady) {
                                s.noDrainersReady(state.device.model)
                            } else {
                                s.noDrainersNeedShizuku
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        } else {
            items(topDrainers, key = { it.packageName }) { app ->
                val lockByDefault = state.preferences.killMode == KillMode.DEEP
                DrainerRowCard(
                    app = app,
                    enabled = state.shizuku.isReady && !state.isBusyAction,
                    actionLabel = if (lockByDefault) s.actionForceStopAndLock else s.actionForceStop,
                    onForceStop = {
                        if (lockByDefault) onForceStopAndLockSingle(app) else onForceStopSingle(app)
                    }
                )
            }
        }
    }
}

@Composable
private fun TelemetryHeroCard(
    state: PixelGuardUiState,
    runningCount: Int,
    frozenCount: Int
) {
    val s = com.pixelguard.ui.i18n.LocalAppStrings.current
    val bat = state.battery
    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = s.telemetryTitle(state.device.chipLabel),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = state.preferences.activeProfileName,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Text(
                        text = "${state.device.model} · ${state.device.osDisplayLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${bat.levelPercent}%",
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (bat.isCharging) s.stateCharging else if (bat.isPowerSaveMode) s.statePowerSave else s.stateDischarging,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    val currentLabel = if (bat.isCharging) {
                        "+${abs(bat.currentNowMa)} mA"
                    } else {
                        "-${abs(bat.currentNowMa)} mA"
                    }
                    Text(
                        text = currentLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = java.lang.String.format(
                            java.util.Locale.US,
                            "%.2f W · %.2f V",
                            bat.powerWatts,
                            bat.perCellVoltageV
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    modifier = Modifier.weight(1f),
                    value = runningCount.toString(),
                    label = s.metricActiveBg,
                    accentColor = if (runningCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                )
                MetricTile(
                    modifier = Modifier.weight(1f),
                    value = frozenCount.toString(),
                    label = s.metricFrozen,
                    accentColor = MaterialTheme.colorScheme.primary
                )
                MetricTile(
                    modifier = Modifier.weight(1f),
                    value = java.lang.String.format(java.util.Locale.US, "%.1f°C", bat.temperatureC),
                    label = s.thermalSeverityLabel(bat.thermalSeverity),
                    accentColor = if (bat.thermalSeverity.isElevated || bat.temperatureC >= 39f) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.secondary
                    }
                )
            }
        }
    }
}

@Composable
private fun MetricTile(
    modifier: Modifier,
    value: String,
    label: String,
    accentColor: Color
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accentColor
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OneTapKillCard(
    mode: KillMode,
    candidateCount: Int,
    frozenCount: Int,
    lockedCount: Int,
    chipLabel: String,
    shizukuReady: Boolean,
    isBusy: Boolean,
    onSetMode: (KillMode) -> Unit,
    onExecute: () -> Unit,
    onUnlockAll: () -> Unit
) {
    val s = com.pixelguard.ui.i18n.LocalAppStrings.current
    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = s.killEngineTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    com.pixelguard.ui.components.PixelOptionChip(
                        selected = mode == KillMode.SMART,
                        onClick = { onSetMode(KillMode.SMART) },
                        label = s.killModeSmartChip,
                        onPrimaryContainer = true,
                        modifier = Modifier.weight(1f)
                    )
                    com.pixelguard.ui.components.PixelOptionChip(
                        selected = mode == KillMode.DEEP,
                        onClick = { onSetMode(KillMode.DEEP) },
                        label = s.killModeDeepChip,
                        onPrimaryContainer = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Text(
                text = if (mode == KillMode.SMART) {
                    s.killSmartDesc(candidateCount, frozenCount, chipLabel)
                } else {
                    s.killDeepDesc(candidateCount)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )

            Button(
                onClick = onExecute,
                enabled = shizukuReady && !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = CircleShape
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(s.executingText)
                } else {
                    Icon(
                        imageVector = if (mode == KillMode.DEEP) Icons.Rounded.Lock else Icons.Rounded.Bolt,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (mode == KillMode.SMART) {
                            s.killSmartButton(candidateCount)
                        } else {
                            s.killDeepButton(candidateCount)
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (lockedCount > 0) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = s.lockedCountLabel(lockedCount),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = onUnlockAll,
                            enabled = shizukuReady && !isBusy,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LockOpen,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(s.unlockAllBtn, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PowerTrendCard(history: List<PowerSamplePoint>) {
    val s = com.pixelguard.ui.i18n.LocalAppStrings.current
    val lineColor = MaterialTheme.colorScheme.primary
    val spikeColor = MaterialTheme.colorScheme.error
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = s.trendCardTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                val latest = history.lastOrNull()?.dischargeMa
                Text(
                    text = if (latest != null) s.trendLatestMa(latest) else s.trendCollecting,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (history.size < 2) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = s.trendEmptyHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(12.dp)
                ) {
                    if (size.width <= 1f || size.height <= 1f) return@Canvas
                    val values = history.map { it.dischargeMa.coerceAtLeast(0).toFloat() }
                    val maxVal = (values.maxOrNull() ?: 500f).coerceAtLeast(300f)
                    val stepX = size.width / (values.size - 1).coerceAtLeast(1)

                    // Horizontal guide lines
                    for (i in 0..2) {
                        val y = size.height * (i / 2f)
                        drawLine(
                            color = gridColor.copy(alpha = 0.5f),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    val pts = values.mapIndexed { idx, v ->
                        val x = idx * stepX
                        val y = size.height - (v / maxVal) * size.height
                        Offset(x, y.coerceIn(0f, size.height))
                    }

                    val linePath = Path().apply {
                        pts.forEachIndexed { idx, p ->
                            if (idx == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                        }
                    }
                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(pts.last().x, size.height)
                        lineTo(pts.first().x, size.height)
                        close()
                    }

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)
                        )
                    )
                    drawPath(
                        path = linePath,
                        color = lineColor,
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )

                    pts.forEachIndexed { idx, p ->
                        val isHigh = values[idx] >= 450f
                        drawCircle(
                            color = if (isHigh) spikeColor else lineColor,
                            radius = if (idx == pts.lastIndex) 4.5.dp.toPx() else 3.dp.toPx(),
                            center = p
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DrainerRowCard(
    app: ManagedAppInfo,
    enabled: Boolean,
    actionLabel: String,
    onForceStop: () -> Unit
) {
    val s = com.pixelguard.ui.i18n.LocalAppStrings.current
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = app.appName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (app.alarmWakeupCount > 0) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = s.wakeupBadge(app.alarmWakeupCount),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
                Text(
                    text = app.statusNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(
                onClick = onForceStop,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun MemoryCleanerCard(
    memory: MemoryTelemetry,
    mode: MemoryCleanMode,
    lastReport: MemoryCleanReport?,
    shizukuReady: Boolean,
    isBusy: Boolean,
    onSetMode: (MemoryCleanMode) -> Unit,
    onClean: () -> Unit
) {
    val s = com.pixelguard.ui.i18n.LocalAppStrings.current
    val progress = (memory.usedPercent / 100f).coerceIn(0f, 1f)
    val isHighPressure = memory.usedPercent >= 85 || memory.isLowMemory
    val usedGbStr = java.lang.String.format(java.util.Locale.US, "%.1f", memory.usedRamMb / 1024f)
    val totalGbStr = java.lang.String.format(java.util.Locale.US, "%.1f", memory.totalRamMb / 1024f)
    val availGbStr = java.lang.String.format(java.util.Locale.US, "%.2f", memory.availableRamMb / 1024f)

    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = s.memoryCardTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    com.pixelguard.ui.components.PixelOptionChip(
                        selected = mode == MemoryCleanMode.STANDARD,
                        onClick = { onSetMode(MemoryCleanMode.STANDARD) },
                        label = s.memModeStandardChip,
                        onPrimaryContainer = true,
                        modifier = Modifier.weight(1f)
                    )
                    com.pixelguard.ui.components.PixelOptionChip(
                        selected = mode == MemoryCleanMode.DEEP,
                        onClick = { onSetMode(MemoryCleanMode.DEEP) },
                        label = s.memModeDeepChip,
                        onPrimaryContainer = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = if (memory.totalRamMb > 0L) {
                            s.memUsedFormat(usedGbStr, totalGbStr, memory.usedPercent)
                        } else {
                            s.memReadingText
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = s.memAvailFormat(availGbStr),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (isHighPressure) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                }

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(9.dp)
                        .clip(CircleShape),
                    color = if (isHighPressure) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                )

                val detailLine = buildList {
                    if (memory.cachedRamMb > 0L) add(s.memCachedLabel(memory.cachedRamMb))
                    if (memory.swapTotalMb > 0L) add("zRAM ${memory.swapUsedMb}/${memory.swapTotalMb} MB")
                    if (isHighPressure) add(s.memHighPressure)
                }.joinToString(" · ")
                if (detailLine.isNotEmpty()) {
                    Text(
                        text = detailLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                    )
                }
            }

            Text(
                text = if (mode == MemoryCleanMode.STANDARD) s.memStandardDesc else s.memDeepDesc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )

            if (lastReport != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
                ) {
                    val beforeGb = java.lang.String.format(java.util.Locale.US, "%.2f", lastReport.availableBeforeMb / 1024f)
                    val afterGb = java.lang.String.format(java.util.Locale.US, "%.2f", lastReport.availableAfterMb / 1024f)
                    Text(
                        text = if (lastReport.reclaimedMb > 0L) {
                            s.memLastReclaimed(lastReport.reclaimedMb, beforeGb, afterGb)
                        } else {
                            s.memLastTrimmed(s.memoryCleanModeLabel(lastReport.mode), lastReport.trimmedCount)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            FilledTonalButton(
                onClick = onClean,
                enabled = shizukuReady && !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = CircleShape
            ) {
                Icon(Icons.Rounded.CleaningServices, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (mode == MemoryCleanMode.STANDARD) s.memCleanStandardBtn else s.memCleanDeepBtn,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
