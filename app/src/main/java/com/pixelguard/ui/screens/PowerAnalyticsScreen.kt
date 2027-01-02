package com.pixelguard.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.SwipeRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixelguard.core.model.AppLanguage
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.PowerAnalyticsSummary
import com.pixelguard.core.model.PowerSamplePoint
import com.pixelguard.core.model.ProcessState
import com.pixelguard.ui.PixelGuardUiState
import com.pixelguard.ui.components.PixelOptionChip
import com.pixelguard.ui.i18n.LocalAppStrings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class AnalyticsChartMetric {
    CURRENT_MA,
    TEMPERATURE_C,
    BATTERY_PCT
}

private data class PowerAnalyticsStrings(
    val runtimeCardTitle: String,
    val runtimeDischargingSub: String,
    val runtimeChargingSub: String,
    val formatDuration: (Long) -> String,
    val consumedLine: (Int, Int, Int) -> String,
    val lastDischargeLine: (String) -> String,
    val drainRateLabel: (Float) -> String,
    val estRemainingLabel: (Float) -> String,
    val collectingEstimate: String,
    val minMaxCardTitle: (Int) -> String,
    val currentTitle: String,
    val tempTitle: String,
    val voltageTitle: String,
    val levelTitle: String,
    val maxPrefix: String,
    val minPrefix: String,
    val avgPrefix: String,
    val bgPeakPrefix: String,
    val scrubCardTitle: String,
    val scrubHint: String,
    val metricCurrent: String,
    val metricTemp: String,
    val metricBattery: String,
    val noHistoryYet: String,
    val scrubTopDrainerLabel: String,
    val scrubNoDrainer: String,
    val scrubActiveBgCount: (Int) -> String,
    val drainerSectionTitle: String,
    val drainerSwipeHint: String,
    val lockAllBtn: String,
    val drainScoreTag: (Int) -> String,
    val historySpikeTag: (Int) -> String,
    val lockAndStopBtn: String,
    val unlockBtn: String,
    val restrictBgBtn: String,
    val allowBgBtn: String,
    val lockedPill: String,
    val noDrainersCard: String
)

private fun analyticsStringsFor(language: AppLanguage): PowerAnalyticsStrings = when (language.resolveEffective()) {
    AppLanguage.ZH_CN -> PowerAnalyticsStrings(
        runtimeCardTitle = "电池运行时间",
        runtimeDischargingSub = "自拔除充电线已连续运行",
        runtimeChargingSub = "本轮已连续充电",
        formatDuration = { ms ->
            val mins = (ms / 60_000L).coerceAtLeast(0L)
            val h = mins / 60L
            val m = mins % 60L
            if (h > 0L) "$h 小时 $m 分" else "$m 分钟"
        },
        consumedLine = { start, cur, used -> "起始 $start% → 当前 $cur%（已消耗 $used%）" },
        lastDischargeLine = { dur -> "上次完整放电续航：$dur" },
        drainRateLabel = { r -> "平均耗电 ${String.format(Locale.US, "%.1f%%/时", r)}" },
        estRemainingLabel = { h -> "预估剩余约 ${String.format(Locale.US, "%.1f 小时", h)}" },
        collectingEstimate = "持续采样满 5 分钟后自动推估剩余续航",
        minMaxCardTitle = { n -> "历史最高 / 最低极值（近 48h · $n 笔）" },
        currentTitle = "放电电流",
        tempTitle = "电池温度",
        voltageTitle = "电芯电压",
        levelTitle = "电量与后台",
        maxPrefix = "最高",
        minPrefix = "最低",
        avgPrefix = "均",
        bgPeakPrefix = "峰值后台",
        scrubCardTitle = "滑动查看历史耗电程式",
        scrubHint = "左右滑动曲线定位每个时间点耗电元凶",
        metricCurrent = "电流 mA",
        metricTemp = "温度 °C",
        metricBattery = "电量 %",
        noHistoryYet = "正在累计历史采样点（刷新或运行数分钟后即可左右滑动查看）",
        scrubTopDrainerLabel = "当时头号耗电程式",
        scrubNoDrainer = "当时无高耗电后台进程",
        scrubActiveBgCount = { c -> "$c 个活跃后台" },
        drainerSectionTitle = "耗电程式排行（左右滑动）",
        drainerSwipeHint = "滑动检视耗电元凶，一键锁定后台优化",
        lockAllBtn = "一键锁定高耗电",
        drainScoreTag = { sc -> "耗电指数 $sc" },
        historySpikeTag = { c -> "历史尖峰 $c 次" },
        lockAndStopBtn = "强停并锁定",
        unlockBtn = "解除锁定",
        restrictBgBtn = "禁止后台唤醒",
        allowBgBtn = "恢复后台允许",
        lockedPill = "已深度锁定",
        noDrainersCard = "目前没有高耗电非白名单后台程式，待机状态极佳。"
    )

    AppLanguage.EN -> PowerAnalyticsStrings(
        runtimeCardTitle = "Battery Runtime",
        runtimeDischargingSub = "Running on battery since unplug",
        runtimeChargingSub = "Charging session elapsed",
        formatDuration = { ms ->
            val mins = (ms / 60_000L).coerceAtLeast(0L)
            val h = mins / 60L
            val m = mins % 60L
            if (h > 0L) "${h}h ${m}m" else "${m}m"
        },
        consumedLine = { start, cur, used -> "$start% → $cur% ($used% used)" },
        lastDischargeLine = { dur -> "Previous battery run: $dur" },
        drainRateLabel = { r -> "Avg drain ${String.format(Locale.US, "%.1f%%/hr", r)}" },
        estRemainingLabel = { h -> "Est. ~${String.format(Locale.US, "%.1f hrs left", h)}" },
        collectingEstimate = "Estimate unlocks after 5m of discharging",
        minMaxCardTitle = { n -> "48h Historical High / Low ($n pts)" },
        currentTitle = "Discharge Current",
        tempTitle = "Battery Temp",
        voltageTitle = "Cell Voltage",
        levelTitle = "Level & BG Peak",
        maxPrefix = "Max",
        minPrefix = "Min",
        avgPrefix = "Avg",
        bgPeakPrefix = "Peak BG",
        scrubCardTitle = "Scrub Timeline for Drainers",
        scrubHint = "Slide across the graph to inspect what drained power",
        metricCurrent = "Current mA",
        metricTemp = "Temp °C",
        metricBattery = "Battery %",
        noHistoryYet = "Collecting power history samples (refresh or wait a few minutes to scrub).",
        scrubTopDrainerLabel = "Top drainer at this point",
        scrubNoDrainer = "No elevated background drainer recorded",
        scrubActiveBgCount = { c -> "$c active bg" },
        drainerSectionTitle = "Top Power Drainers (Swipe)",
        drainerSwipeHint = "Swipe apps and lock background execution in one tap",
        lockAllBtn = "Lock All High-Drain",
        drainScoreTag = { sc -> "Drain $sc" },
        historySpikeTag = { c -> "$c history spikes" },
        lockAndStopBtn = "Stop & Lock",
        unlockBtn = "Unlock",
        restrictBgBtn = "Block BG",
        allowBgBtn = "Allow BG",
        lockedPill = "Deep Locked",
        noDrainersCard = "No high-drain unprotected apps detected right now."
    )

    AppLanguage.JA -> PowerAnalyticsStrings(
        runtimeCardTitle = "バッテリー稼働時間",
        runtimeDischargingSub = "抜線後の連続稼働時間",
        runtimeChargingSub = "充電経過時間",
        formatDuration = { ms ->
            val mins = (ms / 60_000L).coerceAtLeast(0L)
            val h = mins / 60L
            val m = mins % 60L
            if (h > 0L) "${h}時間 ${m}分" else "${m}分"
        },
        consumedLine = { start, cur, used -> "$start% → $cur%（消費 $used%）" },
        lastDischargeLine = { dur -> "前回のバッテリー稼働：$dur" },
        drainRateLabel = { r -> "平均消費 ${String.format(Locale.US, "%.1f%%/時", r)}" },
        estRemainingLabel = { h -> "残り推定 約${String.format(Locale.US, "%.1f 時間", h)}" },
        collectingEstimate = "5分以上の放電後に残り時間を推定します",
        minMaxCardTitle = { n -> "履歴の最高 / 最低値（48h・$n 件）" },
        currentTitle = "放電電流",
        tempTitle = "電池温度",
        voltageTitle = "セル電圧",
        levelTitle = "残量とバックグラウンド",
        maxPrefix = "最高",
        minPrefix = "最低",
        avgPrefix = "平均",
        bgPeakPrefix = "最大BG",
        scrubCardTitle = "スライドで消費アプリを特定",
        scrubHint = "グラフを左右にドラッグして当時の高消費アプリを確認",
        metricCurrent = "電流 mA",
        metricTemp = "温度 °C",
        metricBattery = "残量 %",
        noHistoryYet = "履歴データを収集中です（数分後にスライド確認できます）",
        scrubTopDrainerLabel = "当時の最大消費アプリ",
        scrubNoDrainer = "高消費バックグラウンドなし",
        scrubActiveBgCount = { c -> "稼働BG $c 件" },
        drainerSectionTitle = "高消費アプリ一覧（横スライド）",
        drainerSwipeHint = "横スライドで確認し、ワンタップでバックグラウンドロック",
        lockAllBtn = "一括ロック最適化",
        drainScoreTag = { sc -> "消費指数 $sc" },
        historySpikeTag = { c -> "履歴ピーク $c 回" },
        lockAndStopBtn = "強制停止＆ロック",
        unlockBtn = "ロック解除",
        restrictBgBtn = "BG実行を禁止",
        allowBgBtn = "BG実行を許可",
        lockedPill = "ディープロック中",
        noDrainersCard = "現在、高消費のバックグラウンドアプリはありません。"
    )

    else -> PowerAnalyticsStrings(
        runtimeCardTitle = "電量運行時間",
        runtimeDischargingSub = "自拔除充電線已連續運行",
        runtimeChargingSub = "本輪已連續充電",
        formatDuration = { ms ->
            val mins = (ms / 60_000L).coerceAtLeast(0L)
            val h = mins / 60L
            val m = mins % 60L
            if (h > 0L) "$h 小時 $m 分" else "$m 分鐘"
        },
        consumedLine = { start, cur, used -> "起始 $start% → 目前 $cur%（已消耗 $used%）" },
        lastDischargeLine = { dur -> "上次完整放電續航：$dur" },
        drainRateLabel = { r -> "平均耗電 ${String.format(Locale.US, "%.1f%%/時", r)}" },
        estRemainingLabel = { h -> "預估剩餘約 ${String.format(Locale.US, "%.1f 小時", h)}" },
        collectingEstimate = "持續採樣滿 5 分鐘後自動推估剩餘可用時長",
        minMaxCardTitle = { n -> "歷史最高／最低極值（近 48h · $n 筆）" },
        currentTitle = "放電電流",
        tempTitle = "電池溫度",
        voltageTitle = "電芯電壓",
        levelTitle = "電量與背景",
        maxPrefix = "最高",
        minPrefix = "最低",
        avgPrefix = "均",
        bgPeakPrefix = "峰值背景",
        scrubCardTitle = "滑動查看歷史耗電程式",
        scrubHint = "左右滑動時間軸，定位每個時刻是什麼程式在耗電",
        metricCurrent = "電流 mA",
        metricTemp = "溫度 °C",
        metricBattery = "電量 %",
        noHistoryYet = "正在累積歷史採樣點（重新整理或運行數分鐘後即可左右滑動查看）",
        scrubTopDrainerLabel = "當下頭號耗電程式",
        scrubNoDrainer = "當時無高耗電背景進程",
        scrubActiveBgCount = { c -> "$c 個活躍背景" },
        drainerSectionTitle = "耗電程式排行（左右滑動）",
        drainerSwipeHint = "滑動檢視高耗電元兇，直接鎖定背景優化",
        lockAllBtn = "一鍵鎖定高耗電",
        drainScoreTag = { sc -> "耗電指數 $sc" },
        historySpikeTag = { c -> "歷史尖峰 $c 次" },
        lockAndStopBtn = "強停並鎖定",
        unlockBtn = "解除鎖定",
        restrictBgBtn = "禁止背景喚醒",
        allowBgBtn = "恢復背景允許",
        lockedPill = "已深度鎖定",
        noDrainersCard = "目前沒有高耗電非白名單背景程式，待機狀態極佳。"
    )
}

@Composable
fun PowerAnalyticsScreen(
    state: PixelGuardUiState,
    onForceStopAndLockSingle: (ManagedAppInfo) -> Unit,
    onUnlockSingle: (ManagedAppInfo) -> Unit,
    onToggleBgRestrict: (ManagedAppInfo, Boolean) -> Unit,
    onLockAllTopDrainers: () -> Unit,
    onToggleAutoDrainEnabled: (Boolean) -> Unit,
    onSetAutoDrainThreshold: (Int) -> Unit,
    onSetAutoDrainStrikes: (Int) -> Unit,
    onToggleAutoDrainPauseCharging: (Boolean) -> Unit,
    onToggleAutoDrainNotify: (Boolean) -> Unit,
    onRunAutoDrainScanNow: () -> Unit,
    onUnlockPackageByName: (packageName: String, appName: String) -> Unit,
    onUnlockAndWhitelistPackage: (packageName: String, appName: String) -> Unit,
    onClearAutoDrainHistory: () -> Unit
) {
    val s = LocalAppStrings.current
    val ps = analyticsStringsFor(s.language)
    val analytics = state.powerAnalytics
    val history = state.powerHistory
    val appByPkg = remember(state.apps) { state.apps.associateBy { it.packageName } }
    val watchingByPkg = remember(state.autoDrainGuard.watchingApps) {
        state.autoDrainGuard.watchingApps.associateBy { it.packageName }
    }

    // Combine current top drainers and historical spike offenders
    val drainerCards = remember(state.apps, analytics.historicalDrainerCounts) {
        state.apps
            .filter { !it.isProtected }
            .sortedWith(
                compareByDescending<ManagedAppInfo> {
                    it.drainScore + (analytics.historicalDrainerCounts[it.packageName] ?: 0) * 15
                }.thenByDescending { it.processState == ProcessState.RUNNING_BACKGROUND }
                    .thenBy { it.appName.lowercase() }
            )
            .filter {
                it.drainScore > 0 ||
                    it.processState == ProcessState.RUNNING_BACKGROUND ||
                    it.isDeepLocked ||
                    (analytics.historicalDrainerCounts[it.packageName] ?: 0) > 0
            }
            .take(15)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Battery Runtime Hours Card
        item {
            BatteryRuntimeCard(analytics = analytics, ps = ps)
        }

        // 2. Historical High / Low Min-Max Summary Card
        item {
            HistoricalMinMaxCard(analytics = analytics, ps = ps)
        }

        // 3. Autonomous High-Drain Background Tracker & Auto-Locker Card
        item {
            AutoDrainGuardCard(
                guardState = state.autoDrainGuard,
                prefs = state.preferences,
                shizukuReady = state.shizuku.isReady,
                isBusy = state.isBusyAction,
                onToggleEnabled = onToggleAutoDrainEnabled,
                onSetThreshold = onSetAutoDrainThreshold,
                onSetStrikes = onSetAutoDrainStrikes,
                onTogglePauseCharging = onToggleAutoDrainPauseCharging,
                onToggleNotify = onToggleAutoDrainNotify,
                onScanNow = onRunAutoDrainScanNow,
                onUnlockPackage = onUnlockPackageByName,
                onUnlockAndWhitelist = onUnlockAndWhitelistPackage,
                onClearHistory = onClearAutoDrainHistory
            )
        }

        // 4. Interactive Scrubbable Timeline (slide to see which app drained power & lock it)
        item {
            ScrubbablePowerHistoryCard(
                history = history,
                appByPkg = appByPkg,
                shizukuReady = state.shizuku.isReady,
                isBusy = state.isBusyAction,
                ps = ps,
                onLockApp = onForceStopAndLockSingle,
                onUnlockApp = onUnlockSingle
            )
        }

        // 5. Swipeable Power Drainers Header + One-Tap Lock All Button
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwipeRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = ps.drainerSectionTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = ps.drainerSwipeHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = onLockAllTopDrainers,
                        enabled = state.shizuku.isReady && !state.isBusyAction,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(ps.lockAllBtn, maxLines = 1)
                    }
                }
            }
        }

        // 6. Horizontal Swipeable Drainer Cards with Direct Background Lock Controls
        item {
            if (drainerCards.isEmpty()) {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = ps.noDrainersCard,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    itemsIndexed(drainerCards, key = { _, app -> app.packageName }) { idx, app ->
                        SwipeableDrainerCard(
                            rank = idx + 1,
                            app = app,
                            historySpikes = analytics.historicalDrainerCounts[app.packageName] ?: 0,
                            watchingState = watchingByPkg[app.packageName],
                            shizukuReady = state.shizuku.isReady,
                            isBusy = state.isBusyAction,
                            ps = ps,
                            onLockApp = { onForceStopAndLockSingle(app) },
                            onUnlockApp = { onUnlockSingle(app) },
                            onToggleBgRestrict = { onToggleBgRestrict(app, !app.backgroundRestricted) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryRuntimeCard(
    analytics: PowerAnalyticsSummary,
    ps: PowerAnalyticsStrings
) {
    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        imageVector = Icons.Rounded.AccessTime,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Column {
                        Text(
                            text = ps.runtimeCardTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = if (analytics.isCharging) ps.runtimeChargingSub else ps.runtimeDischargingSub,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                ) {
                    Text(
                        text = "${analytics.currentLevel}%",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Text(
                text = ps.formatDuration(analytics.sessionElapsedMs),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )

            if (!analytics.isCharging) {
                Text(
                    text = ps.consumedLine(
                        analytics.sessionStartLevel.coerceAtLeast(0),
                        analytics.currentLevel,
                        analytics.consumedPercent
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                val estText = if (analytics.drainRatePercentPerHour != null && analytics.estimatedRemainingHours != null) {
                    "${ps.drainRateLabel(analytics.drainRatePercentPerHour)} · ${ps.estRemainingLabel(analytics.estimatedRemainingHours)}"
                } else {
                    ps.collectingEstimate
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)
                ) {
                    Text(
                        text = estText,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else if (analytics.lastDischargeDurationMs > 0L) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)
                ) {
                    Text(
                        text = ps.lastDischargeLine(ps.formatDuration(analytics.lastDischargeDurationMs)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoricalMinMaxCard(
    analytics: PowerAnalyticsSummary,
    ps: PowerAnalyticsStrings
) {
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = ps.minMaxCardTitle(analytics.sampleCount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MinMaxTile(
                    modifier = Modifier.weight(1f),
                    title = ps.currentTitle,
                    highLabel = "${ps.maxPrefix} ${analytics.maxDischargeMa} mA",
                    lowLabel = "${ps.minPrefix} ${analytics.minDischargeMa} mA",
                    extraLabel = "${ps.avgPrefix} ${analytics.avgDischargeMa} mA",
                    highAccent = MaterialTheme.colorScheme.error
                )
                MinMaxTile(
                    modifier = Modifier.weight(1f),
                    title = ps.tempTitle,
                    highLabel = "${ps.maxPrefix} ${String.format(Locale.US, "%.1f°C", analytics.maxTempC)}",
                    lowLabel = "${ps.minPrefix} ${String.format(Locale.US, "%.1f°C", analytics.minTempC)}",
                    extraLabel = null,
                    highAccent = if (analytics.maxTempC >= 39f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MinMaxTile(
                    modifier = Modifier.weight(1f),
                    title = ps.voltageTitle,
                    highLabel = "${ps.maxPrefix} ${String.format(Locale.US, "%.2f V", analytics.maxVoltageMv / 1000f)}",
                    lowLabel = "${ps.minPrefix} ${String.format(Locale.US, "%.2f V", analytics.minVoltageMv / 1000f)}",
                    extraLabel = null,
                    highAccent = MaterialTheme.colorScheme.primary
                )
                MinMaxTile(
                    modifier = Modifier.weight(1f),
                    title = ps.levelTitle,
                    highLabel = "${ps.maxPrefix} ${analytics.maxBatteryLevel}%",
                    lowLabel = "${ps.minPrefix} ${analytics.minBatteryLevel}%",
                    extraLabel = "${ps.bgPeakPrefix} ${analytics.maxActiveBgCount}",
                    highAccent = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

@Composable
private fun MinMaxTile(
    modifier: Modifier,
    title: String,
    highLabel: String,
    lowLabel: String,
    extraLabel: String?,
    highAccent: androidx.compose.ui.graphics.Color
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = highLabel,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = highAccent
            )
            Text(
                text = lowLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.SemiBold
            )
            if (extraLabel != null) {
                Text(
                    text = extraLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ScrubbablePowerHistoryCard(
    history: List<PowerSamplePoint>,
    appByPkg: Map<String, ManagedAppInfo>,
    shizukuReady: Boolean,
    isBusy: Boolean,
    ps: PowerAnalyticsStrings,
    onLockApp: (ManagedAppInfo) -> Unit,
    onUnlockApp: (ManagedAppInfo) -> Unit
) {
    var metric by rememberSaveable { mutableStateOf(AnalyticsChartMetric.CURRENT_MA) }
    var selectedIdx by remember(history.size) { mutableIntStateOf((history.size - 1).coerceAtLeast(0)) }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    val lineColor = when (metric) {
        AnalyticsChartMetric.CURRENT_MA -> MaterialTheme.colorScheme.primary
        AnalyticsChartMetric.TEMPERATURE_C -> MaterialTheme.colorScheme.error
        AnalyticsChartMetric.BATTERY_PCT -> MaterialTheme.colorScheme.secondary
    }
    val cursorColor = MaterialTheme.colorScheme.tertiary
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
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = ps.scrubCardTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = ps.scrubHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PixelOptionChip(
                    selected = metric == AnalyticsChartMetric.CURRENT_MA,
                    onClick = { metric = AnalyticsChartMetric.CURRENT_MA },
                    label = ps.metricCurrent,
                    showCheckIcon = false,
                    modifier = Modifier.weight(1f)
                )
                PixelOptionChip(
                    selected = metric == AnalyticsChartMetric.TEMPERATURE_C,
                    onClick = { metric = AnalyticsChartMetric.TEMPERATURE_C },
                    label = ps.metricTemp,
                    showCheckIcon = false,
                    modifier = Modifier.weight(1f)
                )
                PixelOptionChip(
                    selected = metric == AnalyticsChartMetric.BATTERY_PCT,
                    onClick = { metric = AnalyticsChartMetric.BATTERY_PCT },
                    label = ps.metricBattery,
                    showCheckIcon = false,
                    modifier = Modifier.weight(1f)
                )
            }

            if (history.size < 2) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = ps.noHistoryYet,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                val safeIdx = selectedIdx.coerceIn(0, history.lastIndex)
                val values = history.map { pt ->
                    when (metric) {
                        AnalyticsChartMetric.CURRENT_MA -> pt.dischargeMa.toFloat()
                        AnalyticsChartMetric.TEMPERATURE_C -> pt.temperatureC
                        AnalyticsChartMetric.BATTERY_PCT -> pt.batteryLevel.toFloat()
                    }
                }
                val rawMin = values.minOrNull() ?: 0f
                val rawMax = values.maxOrNull() ?: 1f
                val minVal = if (metric == AnalyticsChartMetric.BATTERY_PCT) (rawMin - 5f).coerceAtLeast(0f) else (rawMin * 0.9f).coerceAtLeast(0f)
                val maxVal = (if (rawMax <= minVal) minVal + 10f else rawMax * 1.08f)

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(145.dp)
                            .padding(horizontal = 12.dp, vertical = 14.dp)
                            .pointerInput(history.size) {
                                detectTapGestures { offset ->
                                    if (size.width > 0 && history.size > 1) {
                                        val ratio = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        selectedIdx = (ratio * (history.size - 1)).roundToInt()
                                    }
                                }
                            }
                            .pointerInput(history.size) {
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    if (size.width > 0 && history.size > 1) {
                                        val ratio = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        selectedIdx = (ratio * (history.size - 1)).roundToInt()
                                    }
                                }
                            }
                    ) {
                        if (size.width <= 1f || size.height <= 1f) return@Canvas
                        val w = size.width
                        val h = size.height
                        val stepX = w / (history.size - 1).coerceAtLeast(1)

                        for (g in 0..2) {
                            val y = h * g / 2f
                            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
                        }

                        val path = Path()
                        val fillPath = Path()
                        val points = values.mapIndexed { idx, v ->
                            val x = idx * stepX
                            val norm = ((v - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)
                            val y = h - norm * h
                            Offset(x, y)
                        }

                        points.forEachIndexed { idx, pt ->
                            if (idx == 0) {
                                path.moveTo(pt.x, pt.y)
                                fillPath.moveTo(pt.x, h)
                                fillPath.lineTo(pt.x, pt.y)
                            } else {
                                path.lineTo(pt.x, pt.y)
                                fillPath.lineTo(pt.x, pt.y)
                            }
                        }
                        fillPath.lineTo(points.last().x, h)
                        fillPath.close()

                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(lineColor.copy(alpha = 0.30f), lineColor.copy(alpha = 0.02f))
                            )
                        )
                        drawPath(
                            path = path,
                            color = lineColor,
                            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )

                        // Draw scrubber cursor & highlighted point
                        val selPt = points[safeIdx]
                        drawLine(
                            color = cursorColor,
                            start = Offset(selPt.x, 0f),
                            end = Offset(selPt.x, h),
                            strokeWidth = 2.dp.toPx()
                        )
                        drawCircle(
                            color = cursorColor.copy(alpha = 0.28f),
                            radius = 10.dp.toPx(),
                            center = selPt
                        )
                        drawCircle(
                            color = cursorColor,
                            radius = 5.dp.toPx(),
                            center = selPt
                        )
                    }
                }

                // Selected Scrub Sample Detail Callout
                val selectedSample = history[safeIdx]
                val matchedApp = selectedSample.topDrainerPkg.takeIf { it.isNotBlank() }?.let { appByPkg[it] }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.2.dp, cursorColor.copy(alpha = 0.65f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = timeFmt.format(Date(selectedSample.timestampMs)),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = cursorColor
                            )
                            Text(
                                text = "${selectedSample.dischargeMa} mA · ${String.format(Locale.US, "%.1f°C", selectedSample.temperatureC)} · ${selectedSample.batteryLevel}% · ${String.format(Locale.US, "%.2fV", selectedSample.perCellVoltageMv / 1000f)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${ps.scrubTopDrainerLabel} · ${ps.scrubActiveBgCount(selectedSample.activeBgCount)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (selectedSample.topDrainerName.isNotBlank()) {
                                        "${selectedSample.topDrainerName} (${ps.drainScoreTag(selectedSample.topDrainerScore)})"
                                    } else {
                                        ps.scrubNoDrainer
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (matchedApp != null && !matchedApp.isProtected) {
                                Spacer(Modifier.width(8.dp))
                                if (matchedApp.isDeepLocked) {
                                    OutlinedButton(
                                        onClick = { onUnlockApp(matchedApp) },
                                        enabled = shizukuReady && !isBusy,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(ps.unlockBtn, maxLines = 1)
                                    }
                                } else {
                                    Button(
                                        onClick = { onLockApp(matchedApp) },
                                        enabled = shizukuReady && !isBusy,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(ps.lockAndStopBtn, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwipeableDrainerCard(
    rank: Int,
    app: ManagedAppInfo,
    historySpikes: Int,
    watchingState: com.pixelguard.core.domain.TrackedDrainerState?,
    shizukuReady: Boolean,
    isBusy: Boolean,
    ps: PowerAnalyticsStrings,
    onLockApp: () -> Unit,
    onUnlockApp: () -> Unit,
    onToggleBgRestrict: () -> Unit
) {
    val isLocked = app.isDeepLocked
    Card(
        modifier = Modifier.width(264.dp),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(
            width = 1.2.dp,
            color = when {
                isLocked -> MaterialTheme.colorScheme.primary
                watchingState != null -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (rank <= 3) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = "#$rank · ${ps.drainScoreTag(app.drainScore)}",
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (rank <= 3) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                if (isLocked) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = ps.lockedPill,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                } else if (watchingState != null) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.error
                    ) {
                        Text(
                            text = "${watchingState.consecutiveStrikes}/${watchingState.requiredStrikes}",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onError
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = app.appName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${app.category} · ${app.packageName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = buildList {
                    add(app.statusNote)
                    if (historySpikes > 0) add(ps.historySpikeTag(historySpikes))
                }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isLocked) {
                    OutlinedButton(
                        onClick = onUnlockApp,
                        enabled = shizukuReady && !isBusy,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(ps.unlockBtn, maxLines = 1)
                    }
                } else {
                    Button(
                        onClick = onLockApp,
                        enabled = shizukuReady && !isBusy,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(ps.lockAndStopBtn, maxLines = 1)
                    }
                }
                FilledTonalButton(
                    onClick = onToggleBgRestrict,
                    enabled = shizukuReady && !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (app.backgroundRestricted) ps.allowBgBtn else ps.restrictBgBtn,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
