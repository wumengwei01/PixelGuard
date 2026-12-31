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
import androidx.compose.material3.FilterChip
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
    onForceStopSingle: (ManagedAppInfo) -> Unit,
    onForceStopAndLockSingle: (ManagedAppInfo) -> Unit,
    onNavigateToApps: () -> Unit
) {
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

        // 3. RAM Monitor & One-Tap Memory Cleaner Card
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

        // 4. Power Trend Chart
        item {
            PowerTrendCard(history = state.powerHistory)
        }

        // 5. Top Drainers Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "高耗電活躍背景",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = onNavigateToApps) {
                    Text("管理全部")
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
                                "目前沒有高耗電活躍背景進程，${state.device.model} 待機狀態良好！"
                            } else {
                                "授權 Shizuku 後即可偵測正在背景活躍與持有 WakeLock 的應用程式。"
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
                    actionLabel = if (lockByDefault) "強停並鎖定" else "強停",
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
                            text = "電池與 ${state.device.chipLabel} 遙測",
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
                        text = "${state.device.model} · ${state.device.oemFamily.labelZh}",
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
                            text = if (bat.isCharging) "充電中" else if (bat.isPowerSaveMode) "系統省電中" else "放電中",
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
                        text = "%.2f W".format(bat.powerWatts),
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
                    label = "活躍背景",
                    accentColor = if (runningCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                )
                MetricTile(
                    modifier = Modifier.weight(1f),
                    value = frozenCount.toString(),
                    label = "系統凍結",
                    accentColor = MaterialTheme.colorScheme.primary
                )
                MetricTile(
                    modifier = Modifier.weight(1f),
                    value = "%.1f°C".format(bat.temperatureC),
                    label = bat.thermalSeverity.labelZh,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "一鍵強制停止引擎",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = mode == KillMode.SMART,
                        onClick = { onSetMode(KillMode.SMART) },
                        label = { Text("智慧") }
                    )
                    FilterChip(
                        selected = mode == KillMode.DEEP,
                        onClick = { onSetMode(KillMode.DEEP) },
                        label = { Text("深度並鎖定") }
                    )
                }
            }

            Text(
                text = if (mode == KillMode.SMART) {
                    "優先終止 $candidateCount 個正在背景活躍的非白名單 App，保留 $frozenCount 個系統凍結快取，避免 $chipLabel 冷啟動反而更耗電。"
                } else {
                    "深度強停並鎖定：將對 $candidateCount 個非白名單進程先封鎖背景執行與 WakeLock、降級為 Restricted，再強制停止，徹底防止自動重啟。"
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
                    Text("執行中...")
                } else {
                    Icon(
                        imageVector = if (mode == KillMode.DEEP) Icons.Rounded.Lock else Icons.Rounded.Bolt,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (mode == KillMode.SMART) {
                            "智慧終止活躍背景 ($candidateCount)"
                        } else {
                            "深度強制停止並鎖定 ($candidateCount)"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (lockedCount > 0) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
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
                                text = "目前已鎖定 $lockedCount 個 App（禁止背景重啟）",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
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
                            Text("全部解鎖")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PowerTrendCard(history: List<PowerSamplePoint>) {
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
                    text = "即時放電電流趨勢 (mA)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                val latest = history.lastOrNull()?.dischargeMa
                Text(
                    text = if (latest != null) "最新 $latest mA" else "採樣累積中",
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
                        text = "保持開啟或執行清理後，將自動繪製耗電變化曲線",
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
    actionLabel: String = "強停",
    onForceStop: () -> Unit
) {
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
                                text = "喚醒 ${app.alarmWakeupCount} 次",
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
    val progress = (memory.usedPercent / 100f).coerceIn(0f, 1f)
    val isHighPressure = memory.usedPercent >= 85 || memory.isLowMemory
    val usedGb = memory.usedRamMb / 1024f
    val totalGb = memory.totalRamMb / 1024f
    val availGb = memory.availableRamMb / 1024f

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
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
                        text = "記憶體監控與清理",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = mode == MemoryCleanMode.STANDARD,
                        onClick = { onSetMode(MemoryCleanMode.STANDARD) },
                        label = { Text("標準") }
                    )
                    FilterChip(
                        selected = mode == MemoryCleanMode.DEEP,
                        onClick = { onSetMode(MemoryCleanMode.DEEP) },
                        label = { Text("深度") }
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
                            "已用 %.1f / %.1f GB（%d%%）".format(usedGb, totalGb, memory.usedPercent)
                        } else {
                            "讀取記憶體狀態中..."
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = "可用 %.2f GB".format(availGb),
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
                    if (memory.cachedRamMb > 0L) add("系統快取 ${memory.cachedRamMb} MB")
                    if (memory.swapTotalMb > 0L) add("zRAM ${memory.swapUsedMb}/${memory.swapTotalMb} MB")
                    if (isHighPressure) add("記憶體壓力偏高")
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
                text = if (mode == MemoryCleanMode.STANDARD) {
                    "標準釋放：向背景發送 TrimMemory 釋放圖檔快取並執行 am kill-all 回收背景快取，保留通知與白名單。"
                } else {
                    "深度釋放：先強制停止全部非白名單背景與快取進程，再執行 am kill-all 徹底釋放被佔用的 RAM。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )

            if (lastReport != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
                ) {
                    Text(
                        text = if (lastReport.reclaimedMb > 0L) {
                            "上次清理釋放 +${lastReport.reclaimedMb} MB（可用 %.2f → %.2f GB）".format(
                                lastReport.availableBeforeMb / 1024f,
                                lastReport.availableAfterMb / 1024f
                            )
                        } else {
                            "上次執行「${lastReport.mode.labelZh}」已完成背景快取回收（壓縮 ${lastReport.trimmedCount} 項）"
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
                    text = if (mode == MemoryCleanMode.STANDARD) "一鍵釋放記憶體" else "深度清理記憶體",
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
