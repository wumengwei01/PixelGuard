package com.pixelguard.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixelguard.core.model.AppLanguage
import com.pixelguard.core.system.StabilityGrade
import com.pixelguard.core.system.StabilitySnapshot
import com.pixelguard.ui.i18n.LocalAppStrings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class StabilityCardStrings(
    val title: String,
    val uptimePrefix: String,
    val ipcSuccessLabel: String,
    val ipcLatencySub: (Long, Long) -> String,
    val disconnectTimeoutLabel: String,
    val disconnectSub: (Int, Int) -> String,
    val crashCountLabel: String,
    val scanSummary: (Int, Int, Int) -> String,
    val noErrorsHealthy: String,
    val lastCrashTitle: String,
    val lastErrorTitle: String,
    val copyReportBtn: String,
    val resetStatsBtn: String,
    val gradeLabel: (StabilityGrade) -> String
)

private fun stabilityStringsFor(language: AppLanguage): StabilityCardStrings = when (language.resolveEffective()) {
    AppLanguage.ZH_CN -> StabilityCardStrings(
        title = "系统稳定性追踪",
        uptimePrefix = "本次稳定运行：",
        ipcSuccessLabel = "IPC 成功率",
        ipcLatencySub = { avg, max -> "均 ${avg}ms / 峰 ${max}ms" },
        disconnectTimeoutLabel = "断线 / 超时",
        disconnectSub = { disc, tout -> "断 $disc · 超时 $tout" },
        crashCountLabel = "历史崩溃",
        scanSummary = { ok, skip, err -> "背景扫描：$ok 次成功 · $skip 次防积压略过 · $err 次异常" },
        noErrorsHealthy = "运行状态良好，尚未检测到任何崩溃或 Shizuku IPC 异常。",
        lastCrashTitle = "最近未捕获崩溃纪录",
        lastErrorTitle = "最近异常事件",
        copyReportBtn = "复制诊断报告",
        resetStatsBtn = "重设统计",
        gradeLabel = { g ->
            when (g) {
                StabilityGrade.EXCELLENT -> "运行极稳定"
                StabilityGrade.GOOD -> "稳定良好"
                StabilityGrade.DEGRADED -> "检测到异常"
            }
        }
    )

    AppLanguage.EN -> StabilityCardStrings(
        title = "Runtime Stability Tracker",
        uptimePrefix = "Session uptime: ",
        ipcSuccessLabel = "IPC Success",
        ipcLatencySub = { avg, max -> "avg ${avg}ms / max ${max}ms" },
        disconnectTimeoutLabel = "Drops / Timeouts",
        disconnectSub = { disc, tout -> "$disc drop · $tout timeout" },
        crashCountLabel = "Crashes",
        scanSummary = { ok, skip, err -> "Background scans: $ok ok · $skip busy-skipped · $err err" },
        noErrorsHealthy = "Healthy runtime — no uncaught crashes or Shizuku IPC failures recorded.",
        lastCrashTitle = "Last Uncaught Crash",
        lastErrorTitle = "Last Handled Error",
        copyReportBtn = "Copy Report",
        resetStatsBtn = "Reset Stats",
        gradeLabel = { g ->
            when (g) {
                StabilityGrade.EXCELLENT -> "Rock Solid"
                StabilityGrade.GOOD -> "Stable"
                StabilityGrade.DEGRADED -> "Attention Needed"
            }
        }
    )

    AppLanguage.JA -> StabilityCardStrings(
        title = "安定性トラッカー",
        uptimePrefix = "連続稼働時間：",
        ipcSuccessLabel = "IPC 成功率",
        ipcLatencySub = { avg, max -> "平均 ${avg}ms / 最大 ${max}ms" },
        disconnectTimeoutLabel = "切断 / タイムアウト",
        disconnectSub = { disc, tout -> "切断 $disc · 超過 $tout" },
        crashCountLabel = "クラッシュ回数",
        scanSummary = { ok, skip, err -> "スキャン：$ok 回成功・$skip 回スキップ・$err 回エラー" },
        noErrorsHealthy = "安定稼働中です。クラッシュや Shizuku IPC 異常はありません。",
        lastCrashTitle = "直近のクラッシュ記録",
        lastErrorTitle = "直近のエラー記録",
        copyReportBtn = "診断レポートをコピー",
        resetStatsBtn = "統計リセット",
        gradeLabel = { g ->
            when (g) {
                StabilityGrade.EXCELLENT -> "非常に安定"
                StabilityGrade.GOOD -> "安定"
                StabilityGrade.DEGRADED -> "異常を検知"
            }
        }
    )

    else -> StabilityCardStrings(
        title = "系統穩定性追蹤",
        uptimePrefix = "本次穩定運行：",
        ipcSuccessLabel = "IPC 成功率",
        ipcLatencySub = { avg, max -> "均 ${avg}ms / 峰 ${max}ms" },
        disconnectTimeoutLabel = "斷線 / 逾時",
        disconnectSub = { disc, tout -> "斷 $disc · 逾時 $tout" },
        crashCountLabel = "歷史崩潰",
        scanSummary = { ok, skip, err -> "背景掃描：$ok 次成功 · $skip 次防積壓略過 · $err 次異常" },
        noErrorsHealthy = "目前運行非常穩定，尚無任何崩潰或 Shizuku IPC 異常紀錄。",
        lastCrashTitle = "最近未捕獲崩潰紀錄",
        lastErrorTitle = "最近異常事件",
        copyReportBtn = "複製診斷報告",
        resetStatsBtn = "重設統計",
        gradeLabel = { g ->
            when (g) {
                StabilityGrade.EXCELLENT -> "運行極穩定"
                StabilityGrade.GOOD -> "穩定良好"
                StabilityGrade.DEGRADED -> "偵測異常波動"
            }
        }
    )
}

@Composable
fun StabilityTrackerCard(
    snapshot: StabilitySnapshot,
    onCopyReport: () -> Unit,
    onResetStats: () -> Unit
) {
    val s = LocalAppStrings.current
    val st = stabilityStringsFor(s.language)
    val timeFmt = remember { SimpleDateFormat("MM/dd HH:mm:ss", Locale.US) }

    val gradeColor = when (snapshot.grade) {
        StabilityGrade.EXCELLENT -> MaterialTheme.colorScheme.secondary
        StabilityGrade.GOOD -> MaterialTheme.colorScheme.primary
        StabilityGrade.DEGRADED -> MaterialTheme.colorScheme.error
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HealthAndSafety,
                        contentDescription = null,
                        tint = gradeColor
                    )
                    Column {
                        Text(
                            text = st.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${st.uptimePrefix}${snapshot.formatUptime()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = gradeColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = st.gradeLabel(snapshot.grade),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = gradeColor
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StabilityMiniTile(
                    modifier = Modifier.weight(1f),
                    value = "${snapshot.ipcSuccessRatePercent}%",
                    title = st.ipcSuccessLabel,
                    subtitle = st.ipcLatencySub(snapshot.avgIpcLatencyMs, snapshot.maxIpcLatencyMs),
                    accent = if (snapshot.ipcSuccessRatePercent < 90) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                )
                val issueSum = snapshot.shizukuDisconnectCount + snapshot.ipcTimeoutCount
                StabilityMiniTile(
                    modifier = Modifier.weight(1f),
                    value = issueSum.toString(),
                    title = st.disconnectTimeoutLabel,
                    subtitle = st.disconnectSub(snapshot.shizukuDisconnectCount, snapshot.ipcTimeoutCount),
                    accent = if (issueSum > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                )
                StabilityMiniTile(
                    modifier = Modifier.weight(1f),
                    value = snapshot.persistedCrashCount.toString(),
                    title = st.crashCountLabel,
                    subtitle = if (snapshot.persistedCrashCount == 0) "0 crash" else "persisted",
                    accent = if (snapshot.persistedCrashCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                )
            }

            Text(
                text = st.scanSummary(
                    snapshot.scanSuccessCount,
                    snapshot.scanSkippedBusyCount,
                    snapshot.scanErrorCount
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (snapshot.lastCrashSummary.isBlank() && snapshot.lastErrorMessage.isBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = st.noErrorsHealthy,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            } else {
                if (snapshot.lastCrashSummary.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                val ts = if (snapshot.lastCrashTimestampMs > 0L) {
                                    " (${timeFmt.format(Date(snapshot.lastCrashTimestampMs))})"
                                } else {
                                    ""
                                }
                                Text(
                                    text = "${st.lastCrashTitle}$ts",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            Text(
                                text = snapshot.lastCrashSummary,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
                if (snapshot.lastErrorMessage.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            val ts = if (snapshot.lastErrorTimestampMs > 0L) {
                                timeFmt.format(Date(snapshot.lastErrorTimestampMs))
                            } else {
                                "-"
                            }
                            Text(
                                text = "${st.lastErrorTitle} [$ts] · ${snapshot.lastErrorSource}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = snapshot.lastErrorMessage,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onCopyReport,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(st.copyReportBtn)
                }
                OutlinedButton(
                    onClick = onResetStats,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(st.resetStatsBtn)
                }
            }
        }
    }
}

@Composable
private fun StabilityMiniTile(
    modifier: Modifier,
    value: String,
    title: String,
    subtitle: String,
    accent: Color
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
