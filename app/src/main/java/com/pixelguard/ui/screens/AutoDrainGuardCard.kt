package com.pixelguard.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixelguard.core.data.PixelGuardPreferences
import com.pixelguard.core.domain.AutoDrainGuardEngine
import com.pixelguard.core.domain.AutoDrainGuardState
import com.pixelguard.core.domain.AutoLockedRecord
import com.pixelguard.core.domain.TrackedDrainerState
import com.pixelguard.core.model.AppLanguage
import com.pixelguard.ui.components.PixelOptionChip
import com.pixelguard.ui.i18n.LocalAppStrings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class AutoDrainCardStrings(
    val title: String,
    val statusOff: String,
    val statusPausedCharging: String,
    val statusWatching: (Int, Int) -> String,
    val statusActiveClean: (Int) -> String,
    val pillActive: String,
    val pillPaused: String,
    val pillOff: String,
    val watchingHeader: (Int) -> String,
    val watchingRowSub: (Int, Int, Int, Boolean) -> String,
    val watchingNote: String,
    val thresholdTitle: String,
    val thresholdStrict: String,
    val thresholdBalanced: String,
    val thresholdConservative: String,
    val strikesTitle: String,
    val strikeImmediate: String,
    val strikeRecommended: String,
    val strikeCareful: String,
    val pauseChargingTitle: String,
    val pauseChargingSub: String,
    val notifyTitle: String,
    val notifySub: String,
    val scanNowBtn: String,
    val safetyNote: String,
    val historyHeader: (Int) -> String,
    val clearHistoryBtn: String,
    val unlockBtn: String,
    val whitelistBtn: String
)

private fun autoDrainStringsFor(lang: AppLanguage): AutoDrainCardStrings = when (lang) {
    AppLanguage.EN -> AutoDrainCardStrings(
        title = "Auto-Track & Lock High Drain",
        statusOff = "Disabled · Manual lock & analytics only",
        statusPausedCharging = "Paused while charging · Resumes on unplug",
        statusWatching = { w, total -> "Tracking $w suspect(s) · $total auto-locked" },
        statusActiveClean = { total -> "Guarding background · $total auto-locked" },
        pillActive = "Active",
        pillPaused = "Charging",
        pillOff = "Off",
        watchingHeader = { n -> "Live Suspect Radar ($n)" },
        watchingRowSub = { score, strikes, req, wl ->
            val wlTag = if (wl) " · WakeLock" else ""
            "Score $score · Strike $strikes/$req$wlTag"
        },
        watchingNote = "Auto force-stops & locks background/WakeLock once consecutive strikes reach target.",
        thresholdTitle = "Drain Score Threshold",
        thresholdStrict = "Strict 45+",
        thresholdBalanced = "Balanced 55+",
        thresholdConservative = "Safe 70+",
        strikesTitle = "Consecutive Confirmations",
        strikeImmediate = "1x Instant",
        strikeRecommended = "2x Rec.",
        strikeCareful = "3x Strict",
        pauseChargingTitle = "Pause while charging",
        pauseChargingSub = "Avoid interrupting backups & updates while plugged in",
        notifyTitle = "Notify on auto-lock",
        notifySub = "Tap alert to quickly unlock or whitelist",
        scanNowBtn = "Scan & Evaluate Now",
        safetyNote = "Excludes foreground, system-critical, & whitelisted apps. Manual unlock grants a 60m grace period.",
        historyHeader = { n -> "Recent Auto-Locks ($n)" },
        clearHistoryBtn = "Clear",
        unlockBtn = "Unlock",
        whitelistBtn = "Unlock + Allow"
    )
    AppLanguage.ZH_CN -> AutoDrainCardStrings(
        title = "自动追踪并锁定高耗电",
        statusOff = "已关闭 · 仅保留手动锁定与统计",
        statusPausedCharging = "充电中已暂停 · 拔线后自动恢复追踪",
        statusWatching = { w, total -> "追踪中 · 正观察 $w 个异常后台（累计自动锁 $total 次）" },
        statusActiveClean = { total -> "自动守护中 · 当前后台耗电正常（累计自动锁 $total 次）" },
        pillActive = "自动守护",
        pillPaused = "充电暂停",
        pillOff = "已关闭",
        watchingHeader = { n -> "实时异常追踪中（$n 个应用）" },
        watchingRowSub = { score, strikes, req, wl ->
            val wlTag = if (wl) " · 持有 WakeLock" else ""
            "耗电 ${score}分 · 观察 $strikes/$req 次$wlTag"
        },
        watchingNote = "连续确认达标后将自动强制停止并锁定后台唤醒与 WakeLock。",
        thresholdTitle = "高耗电触发门槛",
        thresholdStrict = "严格 45+",
        thresholdBalanced = "均衡 55+",
        thresholdConservative = "保守 70+",
        strikesTitle = "连续确认次数（防误杀）",
        strikeImmediate = "立即 1次",
        strikeRecommended = "推荐 2次",
        strikeCareful = "严谨 3次",
        pauseChargingTitle = "充电时暂停自动锁定",
        pauseChargingSub = "避免中断插电备份、同步与应用更新",
        notifyTitle = "自动锁定时推送通知",
        notifySub = "点击通知可一键直达此页解锁或加白名单",
        scanNowBtn = "立即扫描并判定一次",
        safetyNote = "自动排除前台使用中应用、系统核心与白名单；手动解锁后享 60 分钟免重锁保护。",
        historyHeader = { n -> "最近自动锁定记录（$n）" },
        clearHistoryBtn = "清除",
        unlockBtn = "解除锁定",
        whitelistBtn = "解锁并加白名单"
    )
    AppLanguage.JA -> AutoDrainCardStrings(
        title = "高消費バックグラウンド自動追跡＆ロック",
        statusOff = "オフ · 手動ロックと計測のみ",
        statusPausedCharging = "充電中は一時停止 · 抜線後に自動再開",
        statusWatching = { w, total -> "監視中 · $w 件を継続確認中（累計 $total 回自動ロック）" },
        statusActiveClean = { total -> "自動保護中 · 異常なし（累計 $total 回自動ロック）" },
        pillActive = "稼働中",
        pillPaused = "充電停止",
        pillOff = "オフ",
        watchingHeader = { n -> "異常バックグラウンド監視中（$n 件）" },
        watchingRowSub = { score, strikes, req, wl ->
            val wlTag = if (wl) " · WakeLock" else ""
            "スコア $score · 確認 $strikes/$req 回$wlTag"
        },
        watchingNote = "連続検知に達すると自動で強制停止し、バックグラウンドとWakeLockをロックします。",
        thresholdTitle = "検知スコアしきい値",
        thresholdStrict = "厳格 45+",
        thresholdBalanced = "標準 55+",
        thresholdConservative = "控えめ 70+",
        strikesTitle = "連続検知回数（誤爆防止）",
        strikeImmediate = "即時 1回",
        strikeRecommended = "推奨 2回",
        strikeCareful = "慎重 3回",
        pauseChargingTitle = "充電中は自動ロックを一時停止",
        pauseChargingSub = "充電中のバックアップや同期を妨げません",
        notifyTitle = "自動ロック時に通知する",
        notifySub = "通知からすぐ解除・ホワイトリスト追加可能",
        scanNowBtn = "今すぐスキャン＆判定",
        safetyNote = "フォアグラウンド・システム重要・ホワイトリストは自動除外。手動解除後60分間は再ロックしません。",
        historyHeader = { n -> "最近の自動ロック履歴（$n）" },
        clearHistoryBtn = "クリア",
        unlockBtn = "ロック解除",
        whitelistBtn = "解除＋許可"
    )
    else -> AutoDrainCardStrings(
        title = "自動追蹤並鎖定高耗電",
        statusOff = "已關閉 · 僅保留手動鎖定與統計",
        statusPausedCharging = "充電中暫停 · 拔線後自動恢復追蹤",
        statusWatching = { w, total -> "追蹤中 · 正觀察 $w 個異常背景（累計自動鎖 $total 次）" },
        statusActiveClean = { total -> "自動守護中 · 目前背景耗電正常（累計自動鎖 $total 次）" },
        pillActive = "自動守護",
        pillPaused = "充電暫停",
        pillOff = "已關閉",
        watchingHeader = { n -> "即時異常追蹤中（$n 個程式）" },
        watchingRowSub = { score, strikes, req, wl ->
            val wlTag = if (wl) " · 持有 WakeLock" else ""
            "耗電 ${score}分 · 觀察 $strikes/$req 次$wlTag"
        },
        watchingNote = "連續確認達標後將自動強制停止，並鎖定背景喚醒與 WakeLock（背景每 15 分鐘掃描，偵測異常 2 分鐘覆核）。",
        thresholdTitle = "高耗電觸發門檻",
        thresholdStrict = "嚴格 45+",
        thresholdBalanced = "均衡 55+",
        thresholdConservative = "保守 70+",
        strikesTitle = "連續確認次數（防誤殺）",
        strikeImmediate = "立即 1次",
        strikeRecommended = "推薦 2次",
        strikeCareful = "嚴謹 3次",
        pauseChargingTitle = "充電時暫停自動鎖定",
        pauseChargingSub = "避免中斷插電備份、雲端同步與更新",
        notifyTitle = "自動鎖定時推送通知",
        notifySub = "點擊通知可一鍵直達此頁解除或加白名單",
        scanNowBtn = "立即掃描並執行追蹤判定",
        safetyNote = "自動排除前景使用中 App、系統關鍵程序與白名單；手動解除鎖定後享 60 分鐘免重鎖保護。",
        historyHeader = { n -> "最近自動鎖定紀錄（$n）" },
        clearHistoryBtn = "清除",
        unlockBtn = "解除鎖定",
        whitelistBtn = "解鎖並加白名單"
    )
}

@Composable
fun AutoDrainGuardCard(
    guardState: AutoDrainGuardState,
    prefs: PixelGuardPreferences,
    shizukuReady: Boolean,
    isBusy: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onSetThreshold: (Int) -> Unit,
    onSetStrikes: (Int) -> Unit,
    onTogglePauseCharging: (Boolean) -> Unit,
    onToggleNotify: (Boolean) -> Unit,
    onScanNow: () -> Unit,
    onUnlockPackage: (packageName: String, appName: String) -> Unit,
    onUnlockAndWhitelist: (packageName: String, appName: String) -> Unit,
    onClearHistory: () -> Unit
) {
    val appStrings = LocalAppStrings.current
    val cs = remember(appStrings.language) { autoDrainStringsFor(appStrings.language) }
    val timeFmt = remember { SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()) }

    val enabled = prefs.autoDrainGuardEnabled
    val paused = enabled && guardState.isPausedByCharging

    val statusText = when {
        !enabled -> cs.statusOff
        paused -> cs.statusPausedCharging
        guardState.watchingApps.isNotEmpty() ->
            cs.statusWatching(guardState.watchingApps.size, guardState.totalAutoLockedCount)
        else -> cs.statusActiveClean(guardState.totalAutoLockedCount)
    }

    val pillText = when {
        !enabled -> cs.pillOff
        paused -> cs.pillPaused
        else -> cs.pillActive
    }

    val pillContainer = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant
        paused -> MaterialTheme.colorScheme.tertiaryContainer
        guardState.watchingApps.isNotEmpty() -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val pillContent = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        paused -> MaterialTheme.colorScheme.onTertiaryContainer
        guardState.watchingApps.isNotEmpty() -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = if (enabled && !paused) {
            BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
        } else {
            null
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header row with master switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = pillContainer,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = pillContent,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = cs.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Surface(
                                shape = CircleShape,
                                color = pillContainer
                            ) {
                                Text(
                                    text = pillText,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = pillContent,
                                    maxLines = 1
                                )
                            }
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggleEnabled
                )
            }

            if (enabled) {
                // Live Suspect Watching Radar (if any apps are currently building strikes)
                if (guardState.watchingApps.isNotEmpty()) {
                    LiveWatchingBox(
                        watchingApps = guardState.watchingApps,
                        cs = cs
                    )
                }

                // Threshold selector (high-contrast PixelOptionChip)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = cs.thresholdTitle,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val labels = listOf(cs.thresholdStrict, cs.thresholdBalanced, cs.thresholdConservative)
                        AutoDrainGuardEngine.THRESHOLD_PRESETS.forEachIndexed { idx, preset ->
                            PixelOptionChip(
                                selected = prefs.autoDrainScoreThreshold == preset,
                                onClick = { onSetThreshold(preset) },
                                label = labels[idx],
                                showCheckIcon = false,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Consecutive Strikes selector (high-contrast PixelOptionChip)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = cs.strikesTitle,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val labels = listOf(cs.strikeImmediate, cs.strikeRecommended, cs.strikeCareful)
                        AutoDrainGuardEngine.STRIKE_PRESETS.forEachIndexed { idx, preset ->
                            PixelOptionChip(
                                selected = prefs.autoDrainRequiredStrikes == preset,
                                onClick = { onSetStrikes(preset) },
                                label = labels[idx],
                                showCheckIcon = false,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Toggle rows
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cs.pauseChargingTitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = cs.pauseChargingSub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = prefs.autoDrainPauseWhileCharging,
                                onCheckedChange = onTogglePauseCharging
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cs.notifyTitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = cs.notifySub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = prefs.autoDrainNotifyOnLock,
                                onCheckedChange = onToggleNotify
                            )
                        }
                    }
                }

                // Manual immediate evaluation trigger
                FilledTonalButton(
                    onClick = onScanNow,
                    enabled = shizukuReady && !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Radar,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(cs.scanNowBtn, maxLines = 1)
                }

                Text(
                    text = cs.safetyNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Recent Auto-Locked History (always visible if non-empty so users can unlock/whitelist anytime)
            if (guardState.recentAutoLocks.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = cs.historyHeader(guardState.recentAutoLocks.size),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(
                        onClick = onClearHistory,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(cs.clearHistoryBtn)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    guardState.recentAutoLocks.take(5).forEach { rec ->
                        AutoLockedRecordRow(
                            record = rec,
                            timeLabel = if (rec.timestampMs > 0L) timeFmt.format(Date(rec.timestampMs)) else "-",
                            shizukuReady = shizukuReady,
                            isBusy = isBusy,
                            cs = cs,
                            onUnlock = { onUnlockPackage(rec.packageName, rec.appName) },
                            onWhitelist = { onUnlockAndWhitelist(rec.packageName, rec.appName) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveWatchingBox(
    watchingApps: List<TrackedDrainerState>,
    cs: AutoDrainCardStrings
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = cs.watchingHeader(watchingApps.size),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            watchingApps.take(4).forEach { suspect ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = suspect.appName,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = cs.watchingRowSub(
                            suspect.drainScore,
                            suspect.consecutiveStrikes,
                            suspect.requiredStrikes,
                            suspect.hasWakeLock
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
            Text(
                text = cs.watchingNote,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun AutoLockedRecordRow(
    record: AutoLockedRecord,
    timeLabel: String,
    shizukuReady: Boolean,
    isBusy: Boolean,
    cs: AutoDrainCardStrings,
    onUnlock: () -> Unit,
    onWhitelist: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                    text = record.appName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = record.reason,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onUnlock,
                    enabled = shizukuReady && !isBusy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(cs.unlockBtn, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }
                FilledTonalButton(
                    onClick = onWhitelist,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(cs.whitelistBtn, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
