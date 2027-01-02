package com.pixelguard.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixelguard.core.domain.VoltageGuardEngine
import com.pixelguard.core.model.AppLanguage
import com.pixelguard.core.model.HyperOsPowerMode
import com.pixelguard.core.model.VoltageZone
import com.pixelguard.ui.PixelGuardUiState
import java.util.Locale

private data class VoltageCardStrings(
    val titleHyperOs: (String) -> String,
    val titleGeneric: String,
    val subtitleNonRoot: String,
    val cellVoltageLabel: String,
    val dualCellSuffix: (Int) -> String,
    val negotiatedInputLabel: (String) -> String,
    val cycleCountLabel: (Int) -> String,
    val chargeEtaLabel: (Long) -> String,
    val nativeProtectOn: String,
    val nativeSmartOn: String,
    val powerModeSection: String,
    val modePowerSave: String,
    val modeBalanced: String,
    val modePerformance: String,
    val securitySettingsHint: String,
    val openDevSettingsBtn: String,
    val openBatteryProtectHyperOs: String,
    val openBatteryProtectGeneric: String,
    val guardSettingsToggle: String,
    val guardEnableTitle: String,
    val guardEnableSub: String,
    val voltageThresholdTitle: (String) -> String,
    val thermalCapTitle: (String) -> String,
    val notifyUnplugTitle: String,
    val autoMitigateTitle: String,
    val nonRootBoundaryNote: String,
    val alertBannerVoltage: (String) -> String,
    val alertBannerThermal: (String) -> String,
    val zoneLabel: (VoltageZone) -> String
)

private fun voltageStringsFor(language: AppLanguage): VoltageCardStrings = when (language.resolveEffective()) {
    AppLanguage.ZH_CN -> VoltageCardStrings(
        titleHyperOs = { os -> "小米 $os 电压与充电守护" },
        titleGeneric = "电池电压与充电保护守护",
        subtitleNonRoot = "免 Root · Shizuku 实时监控与系统保护联动",
        cellVoltageLabel = "电芯等效电压",
        dualCellSuffix = { mv -> "双电芯总压 ${String.format(Locale.US, "%.2fV", mv / 1000f)}" },
        negotiatedInputLabel = { v -> "协商输入 $v" },
        cycleCountLabel = { c -> "循环 $c 次" },
        chargeEtaLabel = { m -> "约 $m 分钟充满" },
        nativeProtectOn = "HyperOS 80% 保护已开",
        nativeSmartOn = "智慧充电已开",
        powerModeSection = "HyperOS 电源档位（免 Root 实测回读）",
        modePowerSave = "省电",
        modeBalanced = "均衡",
        modePerformance = "性能",
        securitySettingsHint = "HyperOS 3/4 需先在开发者选项开启「USB 调试（安全设置）」才允许免 Root 写入电源档位。",
        openDevSettingsBtn = "开启开发者选项",
        openBatteryProtectHyperOs = "打开 HyperOS 80% 电池保护",
        openBatteryProtectGeneric = "打开系统电池保护",
        guardSettingsToggle = "高压与温控守护设置",
        guardEnableTitle = "启用充电高压 / 高温主动守护",
        guardEnableSub = "超过警戒电压或温度时提醒拔线并自动减载降温",
        voltageThresholdTitle = { v -> "高压拔线警戒：$v" },
        thermalCapTitle = { t -> "充电高温减载门槛：$t" },
        notifyUnplugTitle = "达到警戒电压时推送拔线提醒",
        autoMitigateTitle = "充电高压/高温时自动强停高耗电后台",
        nonRootBoundaryNote = "免 Root 说明：硬件 80% 断充由 HyperOS 原生电池保护执行，本模块负责电芯/协商电压监控、高压拔线提醒与充电发热减载。",
        alertBannerVoltage = { v -> "当前电芯已达高压警戒（$v），建议拔除充电线或开启 80% 保护" },
        alertBannerThermal = { t -> "充电温度偏高（$t），已启动后台减载保护" },
        zoneLabel = { z ->
            when (z) {
                VoltageZone.LOW -> "低压区"
                VoltageZone.OPTIMAL -> "最佳寿命区"
                VoltageZone.HIGH_CHARGE -> "中高压充电区"
                VoltageZone.STRESS_HIGH -> "高压老化警戒"
            }
        }
    )

    AppLanguage.EN -> VoltageCardStrings(
        titleHyperOs = { os -> "Xiaomi $os Voltage & Charge Guard" },
        titleGeneric = "Battery Voltage & Charge Guard",
        subtitleNonRoot = "Non-Root · Shizuku Live Telemetry & OS Protection",
        cellVoltageLabel = "Per-Cell Voltage",
        dualCellSuffix = { mv -> "2S Pack ${String.format(Locale.US, "%.2fV", mv / 1000f)}" },
        negotiatedInputLabel = { v -> "Input $v" },
        cycleCountLabel = { c -> "$c cycles" },
        chargeEtaLabel = { m -> "~${m}m left" },
        nativeProtectOn = "HyperOS 80% Cap ON",
        nativeSmartOn = "Smart Charging ON",
        powerModeSection = "HyperOS Power Mode (Non-Root Verified)",
        modePowerSave = "Battery Saver",
        modeBalanced = "Balanced",
        modePerformance = "Performance",
        securitySettingsHint = "HyperOS 3/4 requires enabling \"USB debugging (Security settings)\" in Developer options for non-root mode switching.",
        openDevSettingsBtn = "Developer Options",
        openBatteryProtectHyperOs = "Open HyperOS 80% Battery Protection",
        openBatteryProtectGeneric = "Open Battery Protection",
        guardSettingsToggle = "Voltage & Thermal Guard Settings",
        guardEnableTitle = "Active Charging Voltage & Thermal Guard",
        guardEnableSub = "Alert to unplug and trim hot background apps above threshold",
        voltageThresholdTitle = { v -> "High-Voltage Unplug Alert: $v" },
        thermalCapTitle = { t -> "Charging Thermal Mitigation: $t" },
        notifyUnplugTitle = "Send unplug reminder at target voltage",
        autoMitigateTitle = "Auto-stop high-drain background apps when hot/high-V",
        nonRootBoundaryNote = "Non-root scope: Hardware 80% cutoff is handled by native HyperOS Battery Protection; PixelGuard handles live voltage telemetry, unplug alerts, thermal mitigation, and power modes.",
        alertBannerVoltage = { v -> "Cell reached high-voltage alert ($v). Consider unplugging or enabling 80% cap." },
        alertBannerThermal = { t -> "Elevated charging temp ($t). Background load mitigation active." },
        zoneLabel = { z ->
            when (z) {
                VoltageZone.LOW -> "Low Voltage"
                VoltageZone.OPTIMAL -> "Optimal Longevity"
                VoltageZone.HIGH_CHARGE -> "CV High Charge"
                VoltageZone.STRESS_HIGH -> "High-V Stress"
            }
        }
    )

    AppLanguage.JA -> VoltageCardStrings(
        titleHyperOs = { os -> "Xiaomi $os 電圧・充電ガード" },
        titleGeneric = "バッテリー電圧・充電保護ガード",
        subtitleNonRoot = "非Root・Shizuku リアルタイム監視＆保護連携",
        cellVoltageLabel = "セル換算電圧",
        dualCellSuffix = { mv -> "2直列合計 ${String.format(Locale.US, "%.2fV", mv / 1000f)}" },
        negotiatedInputLabel = { v -> "入力規格 $v" },
        cycleCountLabel = { c -> "充電回数 $c 回" },
        chargeEtaLabel = { m -> "満充電まで約${m}分" },
        nativeProtectOn = "HyperOS 80% 保護 ON",
        nativeSmartOn = "スマート充電 ON",
        powerModeSection = "HyperOS 電源モード（非Root検証付き）",
        modePowerSave = "省電力",
        modeBalanced = "バランス",
        modePerformance = "パフォーマンス",
        securitySettingsHint = "HyperOS 3/4 では開発者向けオプションの「USB デバッグ（セキュリティ設定）」を有効にすると電源切替が可能になります。",
        openDevSettingsBtn = "開発者向けオプション",
        openBatteryProtectHyperOs = "HyperOS 80% バッテリー保護を開く",
        openBatteryProtectGeneric = "システム電池保護を開く",
        guardSettingsToggle = "高電圧・充電温度ガード設定",
        guardEnableTitle = "充電高電圧・温度ガードを有効化",
        guardEnableSub = "しきい値超過時に抜線通知と高負荷バックグラウンド停止を実施",
        voltageThresholdTitle = { v -> "高電圧の抜線アラート：$v" },
        thermalCapTitle = { t -> "充電時の高温抑制しきい値：$t" },
        notifyUnplugTitle = "高電圧到達時に抜線リマインダーを通知",
        autoMitigateTitle = "高電圧・高温時に高消費バックグラウンドを自動停止",
        nonRootBoundaryNote = "非Root仕様：80% ハードウェア停止は HyperOS 標準のバッテリー保護が担当し、本機能は電圧監視・抜線通知・発熱抑制・電源モード切替を担います。",
        alertBannerVoltage = { v -> "セル電圧が警戒値（$v）に達しました。抜線または 80% 保護を推奨します。" },
        alertBannerThermal = { t -> "充電中の温度が上昇しています（$t）。バックグラウンド負荷を抑制中です。" },
        zoneLabel = { z ->
            when (z) {
                VoltageZone.LOW -> "低電圧"
                VoltageZone.OPTIMAL -> "長寿命ゾーン"
                VoltageZone.HIGH_CHARGE -> "中高電圧充電"
                VoltageZone.STRESS_HIGH -> "高電圧警戒"
            }
        }
    )

    else -> VoltageCardStrings(
        titleHyperOs = { os -> "小米 $os 電壓與充電守護" },
        titleGeneric = "電池電壓與充電保護守護",
        subtitleNonRoot = "免 Root · Shizuku 即時電壓監控與系統保護聯動",
        cellVoltageLabel = "電芯等效電壓",
        dualCellSuffix = { mv -> "雙電芯總壓 ${String.format(Locale.US, "%.2fV", mv / 1000f)}" },
        negotiatedInputLabel = { v -> "協商輸入 $v" },
        cycleCountLabel = { c -> "循環 $c 次" },
        chargeEtaLabel = { m -> "約 $m 分鐘充滿" },
        nativeProtectOn = "HyperOS 80% 保護已開啟",
        nativeSmartOn = "智慧充電已開啟",
        powerModeSection = "HyperOS 3–4 電源檔位（免 Root 實測回讀）",
        modePowerSave = "省電",
        modeBalanced = "均衡",
        modePerformance = "效能",
        securitySettingsHint = "HyperOS 3/4 需先於開發者選項開啟「USB 偵錯（安全設定）」才允許免 Root 寫入系統電源檔位。",
        openDevSettingsBtn = "開啟開發者選項",
        openBatteryProtectHyperOs = "開啟 HyperOS 80% 電池保護",
        openBatteryProtectGeneric = "開啟系統電池保護",
        guardSettingsToggle = "高壓與溫控守護設定",
        guardEnableTitle = "啟用充電高壓／高溫主動守護",
        guardEnableSub = "超過警戒電壓或溫度時通知拔線，並自動清理高耗電背景降溫",
        voltageThresholdTitle = { v -> "高壓拔線警戒：$v" },
        thermalCapTitle = { t -> "充電高溫減載門檻：$t" },
        notifyUnplugTitle = "達警戒電壓時發送拔線提醒通知",
        autoMitigateTitle = "充電高壓／高溫時自動強停高耗電背景",
        nonRootBoundaryNote = "免 Root 邊界：硬體 80% 斷充由 HyperOS 原生電池保護執行，PixelGuard 負責電芯/輸入電壓監控、高壓拔線提醒、充電發熱減載與系統電源檔位控制。",
        alertBannerVoltage = { v -> "目前電芯已達高壓警戒（$v），建議拔除充電線或開啟 80% 電池保護" },
        alertBannerThermal = { t -> "充電溫度偏高（$t），已啟動高耗電背景減載降溫" },
        zoneLabel = { z ->
            when (z) {
                VoltageZone.LOW -> "低壓區"
                VoltageZone.OPTIMAL -> "最佳壽命區"
                VoltageZone.HIGH_CHARGE -> "中高壓充電區"
                VoltageZone.STRESS_HIGH -> "高壓老化警戒"
            }
        }
    )
}

@Composable
fun VoltageGuardCard(
    state: PixelGuardUiState,
    onSetHyperOsPowerMode: (HyperOsPowerMode) -> Unit,
    onSetVoltageGuardEnabled: (Boolean) -> Unit,
    onSetVoltageThresholdMv: (Int) -> Unit,
    onSetThermalCapC: (Float) -> Unit,
    onSetNotifyUnplug: (Boolean) -> Unit,
    onSetAutoMitigate: (Boolean) -> Unit,
    onOpenBatteryProtection: () -> Unit,
    onOpenDeveloperOptions: () -> Unit
) {
    val appStrings = com.pixelguard.ui.i18n.LocalAppStrings.current
    val vs = voltageStringsFor(appStrings.language)
    val bat = state.battery
    val prefs = state.preferences
    val hyper = state.hyperOsPower
    val isHyperOs = state.device.isHyperOsFamily
    var expanded by rememberSaveable { mutableStateOf(isHyperOs) }

    val osTag = when {
        hyper.hyperOsMajorVersion > 0 -> "HyperOS ${hyper.hyperOsMajorVersion}"
        state.device.hyperOsMajorVersion > 0 -> "HyperOS ${state.device.hyperOsMajorVersion}"
        else -> "HyperOS 3–4"
    }

    val zoneColor = when (bat.voltageZone) {
        VoltageZone.OPTIMAL -> MaterialTheme.colorScheme.secondary
        VoltageZone.HIGH_CHARGE -> MaterialTheme.colorScheme.primary
        VoltageZone.STRESS_HIGH -> MaterialTheme.colorScheme.error
        VoltageZone.LOW -> MaterialTheme.colorScheme.tertiary
    }

    val thresholdMv = prefs.voltageAlertThresholdMv
    val isAboveThreshold = bat.isCharging && prefs.voltageGuardEnabled && bat.perCellVoltageMv >= thresholdMv
    val isAboveThermal = bat.isCharging && prefs.voltageGuardEnabled && bat.temperatureC >= prefs.chargingThermalCapC

    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = zoneColor
                    )
                    Column {
                        Text(
                            text = if (isHyperOs) vs.titleHyperOs(osTag) else vs.titleGeneric,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = vs.subtitleNonRoot,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = zoneColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = vs.zoneLabel(bat.voltageZone),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = zoneColor
                    )
                }
            }

            // Live Voltage Metrics + Negotiated Input + Cycle Count
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = vs.cellVoltageLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.2f V", bat.perCellVoltageV),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = zoneColor
                        )
                        Text(
                            text = "${bat.perCellVoltageMv} mV",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                    if (bat.isDualCellPack) {
                        Text(
                            text = vs.dualCellSuffix(bat.voltageMv),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    hyper.negotiatedInputLabel?.let { inputSpec ->
                        Text(
                            text = vs.negotiatedInputLabel(inputSpec),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    val metaLine = buildList {
                        add(bat.pluggedSource.labelZh)
                        bat.cycleCount?.let { add(vs.cycleCountLabel(it)) }
                        bat.chargeTimeRemainingMin?.let { add(vs.chargeEtaLabel(it)) }
                    }.joinToString(" · ")
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Visual Voltage Gauge Bar (3.40 V -> 4.50 V) with threshold marker
            VoltageGaugeBar(
                perCellVoltageMv = bat.perCellVoltageMv,
                thresholdMv = thresholdMv,
                activeColor = zoneColor
            )

            // Active High-Voltage / High-Temp Alert Banner
            if (isAboveThreshold || isAboveThermal) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isAboveThreshold) {
                                vs.alertBannerVoltage(String.format(Locale.US, "%.2f V", bat.perCellVoltageV))
                            } else {
                                vs.alertBannerThermal(String.format(Locale.US, "%.1f°C", bat.temperatureC))
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            // Native HyperOS protection badge row if detected
            if (hyper.native80ProtectionEnabled == true || hyper.smartChargingEnabled == true) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hyper.native80ProtectionEnabled == true) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = vs.nativeProtectOn,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    if (hyper.smartChargingEnabled == true) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = vs.nativeSmartOn,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            // HyperOS 3-4 Power Mode Quick Switch (non-root verified)
            if (isHyperOs || state.shizuku.isReady) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = vs.powerModeSection,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val effectiveMode = when {
                            hyper.powerMode != HyperOsPowerMode.UNKNOWN -> hyper.powerMode
                            bat.isPowerSaveMode -> HyperOsPowerMode.POWER_SAVE
                            else -> HyperOsPowerMode.BALANCED
                        }
                        com.pixelguard.ui.components.PixelOptionChip(
                            selected = effectiveMode == HyperOsPowerMode.POWER_SAVE,
                            enabled = state.shizuku.isReady && !state.isBusyAction,
                            onClick = { onSetHyperOsPowerMode(HyperOsPowerMode.POWER_SAVE) },
                            label = vs.modePowerSave,
                            modifier = Modifier.weight(1f)
                        )
                        com.pixelguard.ui.components.PixelOptionChip(
                            selected = effectiveMode == HyperOsPowerMode.BALANCED,
                            enabled = state.shizuku.isReady && !state.isBusyAction,
                            onClick = { onSetHyperOsPowerMode(HyperOsPowerMode.BALANCED) },
                            label = vs.modeBalanced,
                            modifier = Modifier.weight(1f)
                        )
                        if (isHyperOs) {
                            com.pixelguard.ui.components.PixelOptionChip(
                                selected = effectiveMode == HyperOsPowerMode.PERFORMANCE,
                                enabled = state.shizuku.isReady && !state.isBusyAction,
                                onClick = { onSetHyperOsPowerMode(HyperOsPowerMode.PERFORMANCE) },
                                label = vs.modePerformance,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (hyper.settingsWriteBlocked) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = vs.securitySettingsHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                TextButton(onClick = onOpenDeveloperOptions) {
                                    Text(vs.openDevSettingsBtn)
                                }
                            }
                        }
                    }
                }
            }

            // Action row: One-tap native HyperOS 80% protection + Expand Guard Settings
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onOpenBatteryProtection,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isHyperOs) vs.openBatteryProtectHyperOs else vs.openBatteryProtectGeneric,
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = { expanded = !expanded },
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = vs.guardSettingsToggle,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = vs.guardEnableTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = vs.guardEnableSub,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.voltageGuardEnabled,
                            onCheckedChange = onSetVoltageGuardEnabled
                        )
                    }

                    // Voltage Threshold Chips
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = vs.voltageThresholdTitle(
                                String.format(Locale.US, "%.2f V", thresholdMv / 1000f)
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            VoltageGuardEngine.VOLTAGE_PRESETS_MV.forEach { presetMv ->
                                com.pixelguard.ui.components.PixelOptionChip(
                                    selected = thresholdMv == presetMv,
                                    enabled = prefs.voltageGuardEnabled,
                                    onClick = { onSetVoltageThresholdMv(presetMv) },
                                    label = String.format(Locale.US, "%.2fV", presetMv / 1000f),
                                    showCheckIcon = false
                                )
                            }
                        }
                    }

                    // Thermal Mitigation Threshold Chips
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = vs.thermalCapTitle(
                                String.format(Locale.US, "%.0f°C", prefs.chargingThermalCapC)
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            VoltageGuardEngine.THERMAL_PRESETS_C.forEach { presetC ->
                                com.pixelguard.ui.components.PixelOptionChip(
                                    selected = kotlin.math.abs(prefs.chargingThermalCapC - presetC) < 0.1f,
                                    enabled = prefs.voltageGuardEnabled,
                                    onClick = { onSetThermalCapC(presetC) },
                                    label = String.format(Locale.US, "%.0f°C", presetC),
                                    showCheckIcon = false
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = vs.notifyUnplugTitle,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = prefs.voltageNotifyUnplug,
                            enabled = prefs.voltageGuardEnabled,
                            onCheckedChange = onSetNotifyUnplug
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = vs.autoMitigateTitle,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = prefs.voltageAutoMitigateLoad,
                            enabled = prefs.voltageGuardEnabled,
                            onCheckedChange = onSetAutoMitigate
                        )
                    }

                    Text(
                        text = vs.nonRootBoundaryNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun VoltageGaugeBar(
    perCellVoltageMv: Int,
    thresholdMv: Int,
    activeColor: Color
) {
    val trackColor = MaterialTheme.colorScheme.surface
    val markerColor = MaterialTheme.colorScheme.error
    val minMv = 3400f
    val maxMv = 4500f
    val valueRatio = ((perCellVoltageMv - minMv) / (maxMv - minMv)).coerceIn(0.02f, 1f)
    val markerRatio = ((thresholdMv - minMv) / (maxMv - minMv)).coerceIn(0.05f, 0.98f)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
        ) {
            if (size.width <= 1f || size.height <= 1f) return@Canvas
            val barHeight = size.height * 0.6f
            val topY = (size.height - barHeight) / 2f
            val radius = CornerRadius(barHeight / 2f, barHeight / 2f)

            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, topY),
                size = Size(size.width, barHeight),
                cornerRadius = radius
            )
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(0f, topY),
                size = Size(size.width * valueRatio, barHeight),
                cornerRadius = radius
            )
            val markerX = size.width * markerRatio
            drawLine(
                color = markerColor,
                start = Offset(markerX, 0f),
                end = Offset(markerX, size.height),
                strokeWidth = 3.dp.toPx()
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "3.40V",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "4.15V",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "4.50V",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
