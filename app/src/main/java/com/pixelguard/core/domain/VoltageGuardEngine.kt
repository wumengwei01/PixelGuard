package com.pixelguard.core.domain

import com.pixelguard.core.model.BatteryHealthState
import com.pixelguard.core.model.BatteryTelemetry
import com.pixelguard.core.model.KillMode
import com.pixelguard.core.model.ManagedAppInfo
import java.util.Locale

data class VoltageGuardConfig(
    val enabled: Boolean = true,
    val voltageAlertMv: Int = 4250,
    val thermalCapC: Float = 39.0f,
    val notifyUnplug: Boolean = true,
    val autoMitigateLoad: Boolean = true
)

data class VoltageGuardOutcome(
    val voltageAlertActive: Boolean = false,
    val thermalAlertActive: Boolean = false,
    val shouldNotify: Boolean = false,
    val shouldDismissNotification: Boolean = false,
    val notificationTitle: String? = null,
    val notificationBody: String? = null,
    val mitigatedCount: Int = 0,
    val summaryMessage: String? = null
)

/**
 * Non-root active battery voltage & charging thermal guard.
 *
 * Since Android/HyperOS 3-4 locks kernel `/sys/class/power_supply/` charging cutoffs to UID 0,
 * this engine provides reliable non-root protection by:
 *  1. Tracking normalized per-cell voltage (1S and 2S dual-cell packs) & charging temperature.
 *  2. Emitting cooldown-guarded unplug/protection alerts once the configured voltage or thermal
 *     threshold is reached (auto-resetting as soon as the cable is unplugged).
 *  3. Automatically force-stopping high-drain non-whitelisted background apps (drainScore >= 40)
 *     via Shizuku UID 2000 during high-voltage/high-heat charging to curb thermal & voltage stress.
 */
class VoltageGuardEngine(
    private val smartKillEngine: SmartKillEngine
) {
    companion object {
        const val MIN_ALERT_MV = 4050
        const val MAX_ALERT_MV = 4450
        const val NOTIFY_COOLDOWN_MS = 15 * 60_000L
        const val MITIGATE_COOLDOWN_MS = 10 * 60_000L
        val VOLTAGE_PRESETS_MV = listOf(4150, 4200, 4250, 4300, 4350)
        val THERMAL_PRESETS_C = listOf(37.0f, 38.0f, 39.0f, 40.0f, 41.0f)
    }

    private var lastNotifyMs: Long = 0L
    private var lastMitigateMs: Long = 0L
    private var hadAlertInCurrentSession: Boolean = false

    fun resetSession() {
        lastNotifyMs = 0L
        lastMitigateMs = 0L
        hadAlertInCurrentSession = false
    }

    suspend fun evaluate(
        telemetry: BatteryTelemetry,
        config: VoltageGuardConfig,
        apps: List<ManagedAppInfo>,
        shizukuReady: Boolean,
        isHyperOs: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): VoltageGuardOutcome {
        if (!telemetry.isCharging) {
            val shouldDismiss = hadAlertInCurrentSession
            resetSession()
            return VoltageGuardOutcome(shouldDismissNotification = shouldDismiss)
        }
        if (!config.enabled) {
            val shouldDismiss = hadAlertInCurrentSession
            resetSession()
            return VoltageGuardOutcome(shouldDismissNotification = shouldDismiss)
        }

        val thresholdMv = config.voltageAlertMv.coerceIn(MIN_ALERT_MV, MAX_ALERT_MV)
        val perCellMv = telemetry.perCellVoltageMv
        val voltageHit = perCellMv >= thresholdMv || telemetry.healthState == BatteryHealthState.OVER_VOLTAGE
        val thermalHit = telemetry.temperatureC >= config.thermalCapC || telemetry.thermalSeverity.isElevated

        if (!voltageHit && !thermalHit) {
            return VoltageGuardOutcome()
        }

        var mitigated = 0
        if (config.autoMitigateLoad && shizukuReady && (nowMs - lastMitigateMs) >= MITIGATE_COOLDOWN_MS) {
            val highDrainApps = apps.filter { it.drainScore >= 40 }
            if (highDrainApps.isNotEmpty()) {
                val report = smartKillEngine.executeKill(highDrainApps, KillMode.SMART)
                mitigated = report.stoppedPackages.size
                if (mitigated > 0) {
                    lastMitigateMs = nowMs
                }
            }
        }

        val canNotify = config.notifyUnplug &&
            (!hadAlertInCurrentSession || (nowMs - lastNotifyMs) >= NOTIFY_COOLDOWN_MS)

        val voltStr = String.format(Locale.US, "%.2f V", telemetry.perCellVoltageV)
        val threshStr = String.format(Locale.US, "%.2f V", thresholdMv / 1000f)
        val tempStr = String.format(Locale.US, "%.1f°C", telemetry.temperatureC)
        val osHint = if (isHyperOs) "，建議拔除充電線或於 HyperOS 開啟 80% 電池保護" else "，建議拔除充電線減少電池高壓老化"

        val title = when {
            voltageHit && thermalHit -> "充電高壓＋高溫警戒（$voltStr / $tempStr）"
            voltageHit -> "電池電壓達警戒值 $voltStr（${telemetry.levelPercent}%）"
            else -> "充電機身升溫警戒（$tempStr）"
        }

        val body = buildString {
            when {
                voltageHit && thermalHit ->
                    append("電芯電壓已達 $voltStr（門檻 $threshStr）且溫度 $tempStr$osHint。")
                voltageHit ->
                    append("電芯電壓已達 $voltStr（門檻 $threshStr，電量 ${telemetry.levelPercent}%）$osHint。")
                else ->
                    append("充電中電池溫度達 $tempStr（門檻 ${String.format(Locale.US, "%.0f°C", config.thermalCapC)}），建議減少高負載操作或改用較低功率充電。")
            }
            if (mitigated > 0) {
                append("已自動強停 $mitigated 個高耗電背景 App 減載降溫。")
            }
        }

        if (canNotify) {
            lastNotifyMs = nowMs
            hadAlertInCurrentSession = true
        }

        val summary = when {
            mitigated > 0 -> "充電電壓/溫控守護：電芯 $voltStr / $tempStr，已清理 $mitigated 個高耗電背景減載"
            canNotify -> "充電電壓/溫控守護提醒：$title"
            else -> null
        }

        return VoltageGuardOutcome(
            voltageAlertActive = voltageHit,
            thermalAlertActive = thermalHit,
            shouldNotify = canNotify,
            notificationTitle = if (canNotify) title else null,
            notificationBody = if (canNotify) body else null,
            mitigatedCount = mitigated,
            summaryMessage = summary
        )
    }
}
