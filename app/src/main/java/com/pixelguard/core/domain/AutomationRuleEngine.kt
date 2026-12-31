package com.pixelguard.core.domain

import com.pixelguard.core.model.AutomationRule
import com.pixelguard.core.model.BatteryTelemetry
import com.pixelguard.core.model.KillMode
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.core.model.TriggerType
import com.pixelguard.core.model.WhitelistLevel
import com.pixelguard.core.shizuku.PrivilegedExecutor

data class RuleEvaluationOutcome(
    val triggeredRules: List<AutomationRule>,
    val deactivatedRules: List<AutomationRule>,
    val activeProfileName: String,
    val summaryMessages: List<String>
)

/**
 * Pure event-driven automation rule evaluator and executor with cooldown protection
 * and automatic exit-condition restoration.
 */
class AutomationRuleEngine(
    private val smartKillEngine: SmartKillEngine,
    private val policyEngine: BackgroundPolicyEngine,
    private val executor: PrivilegedExecutor
) {

    companion object {
        fun defaultRules(): List<AutomationRule> = listOf(
            AutomationRule(
                id = "rule_low_battery",
                name = "低電量強力省電",
                enabled = true,
                triggerType = TriggerType.BATTERY_LOW,
                batteryThresholdPercent = 20,
                killMode = KillMode.SMART,
                applyRestrictedBucket = true,
                restrictBackgroundOps = true,
                enableSystemPowerSaver = true,
                lock60HzRefreshRate = false,
                cooldownMinutes = 15
            ),
            AutomationRule(
                id = "rule_night_standby",
                name = "夜間極致待機",
                enabled = true,
                triggerType = TriggerType.NIGHT_SCHEDULE,
                scheduleStartHour = 23,
                scheduleStartMinute = 30,
                scheduleEndHour = 7,
                scheduleEndMinute = 0,
                killMode = KillMode.SMART,
                applyRestrictedBucket = true,
                restrictBackgroundOps = true,
                enableSystemPowerSaver = false,
                lock60HzRefreshRate = false,
                cooldownMinutes = 30
            ),
            AutomationRule(
                id = "rule_charging_relax",
                name = "充電時自動放行",
                enabled = true,
                triggerType = TriggerType.CHARGING_STATE,
                killMode = KillMode.SMART,
                applyRestrictedBucket = false,
                restrictBackgroundOps = false,
                enableSystemPowerSaver = false,
                lock60HzRefreshRate = false,
                cooldownMinutes = 5
            ),
            AutomationRule(
                id = "rule_tensor_thermal",
                name = "機身溫控降負載",
                enabled = true,
                triggerType = TriggerType.TENSOR_THERMAL,
                thermalThresholdC = 39.0f,
                killMode = KillMode.SMART,
                applyRestrictedBucket = false,
                restrictBackgroundOps = false,
                enableSystemPowerSaver = false,
                lock60HzRefreshRate = false,
                cooldownMinutes = 10
            )
        )

        /**
         * Checks whether [currentMinuteOfDay] (0..1439) lies inside [startHour:startMinute, endHour:endMinute),
         * supporting overnight intervals such as 23:30..07:00.
         */
        fun isWithinTimeWindow(
            currentMinuteOfDay: Int,
            startHour: Int,
            startMinute: Int,
            endHour: Int,
            endMinute: Int
        ): Boolean {
            val start = startHour * 60 + startMinute
            val end = endHour * 60 + endMinute
            return if (start <= end) {
                currentMinuteOfDay in start until end
            } else {
                currentMinuteOfDay >= start || currentMinuteOfDay < end
            }
        }
    }

    fun isConditionMet(
        rule: AutomationRule,
        telemetry: BatteryTelemetry,
        currentMinuteOfDay: Int
    ): Boolean {
        if (!rule.enabled) return false
        return when (rule.triggerType) {
            TriggerType.BATTERY_LOW ->
                !telemetry.isCharging && telemetry.levelPercent <= rule.batteryThresholdPercent

            TriggerType.NIGHT_SCHEDULE ->
                !telemetry.isCharging && isWithinTimeWindow(
                    currentMinuteOfDay = currentMinuteOfDay,
                    startHour = rule.scheduleStartHour,
                    startMinute = rule.scheduleStartMinute,
                    endHour = rule.scheduleEndHour,
                    endMinute = rule.scheduleEndMinute
                )

            TriggerType.CHARGING_STATE ->
                telemetry.isCharging

            TriggerType.TENSOR_THERMAL ->
                telemetry.temperatureC >= rule.thermalThresholdC || telemetry.thermalSeverity.isElevated
        }
    }

    fun isInCooldown(rule: AutomationRule, nowMs: Long): Boolean {
        if (rule.lastTriggeredAtMs <= 0L) return false
        val cooldownMs = rule.cooldownMinutes * 60_000L
        return (nowMs - rule.lastTriggeredAtMs) < cooldownMs
    }

    suspend fun evaluateAndApply(
        rules: List<AutomationRule>,
        telemetry: BatteryTelemetry,
        apps: List<ManagedAppInfo>,
        currentMinuteOfDay: Int,
        nowMs: Long,
        allowSystemPowerSaverLinkage: Boolean,
        allow60HzLinkage: Boolean,
        savedRefreshRateHz: Float?,
        onSaveOriginalRefreshRate: suspend (Float) -> Unit = {}
    ): RuleEvaluationOutcome {
        val triggered = mutableListOf<AutomationRule>()
        val deactivated = mutableListOf<AutomationRule>()
        val summaries = mutableListOf<String>()

        // Charging relaxation takes precedence to let backups run peacefully
        val chargingRule = rules.firstOrNull { it.triggerType == TriggerType.CHARGING_STATE && it.enabled }
        val chargingActive = chargingRule != null && isConditionMet(chargingRule, telemetry, currentMinuteOfDay)

        for (rule in rules) {
            val conditionMet = if (chargingActive && rule.triggerType != TriggerType.CHARGING_STATE && rule.triggerType != TriggerType.TENSOR_THERMAL) {
                false
            } else {
                isConditionMet(rule, telemetry, currentMinuteOfDay)
            }

            if (conditionMet) {
                val shouldFire = if (rule.triggerType == TriggerType.CHARGING_STATE) {
                    !rule.isActiveNow
                } else {
                    !rule.isActiveNow && !isInCooldown(rule, nowMs)
                }
                if (shouldFire) {
                    val summary = executeRule(
                        rule = rule,
                        apps = apps,
                        allowSystemPowerSaverLinkage = allowSystemPowerSaverLinkage,
                        allow60HzLinkage = allow60HzLinkage,
                        onSaveOriginalRefreshRate = onSaveOriginalRefreshRate
                    )
                    summaries.add(summary)
                    triggered.add(rule.copy(isActiveNow = true, lastTriggeredAtMs = nowMs))
                }
            } else if (rule.isActiveNow) {
                // Exit condition reached -> restore temporary system linkages
                if (rule.enableSystemPowerSaver && allowSystemPowerSaverLinkage) {
                    executor.setSystemLowPowerMode(false)
                }
                if (rule.lock60HzRefreshRate && allow60HzLinkage) {
                    executor.setPeakRefreshRate(savedRefreshRateHz?.takeIf { it > 0f })
                }
                deactivated.add(rule.copy(isActiveNow = false))
                summaries.add("已離開「${rule.name}」情境並恢復系統設定")
            }
        }

        val deactivatedIds = deactivated.map { it.id }.toSet()
        val triggeredIds = triggered.map { it.id }.toSet()
        fun isEffectivelyActive(type: TriggerType): Boolean = rules.any { r ->
            r.triggerType == type &&
                r.enabled &&
                ((r.isActiveNow && r.id !in deactivatedIds) || r.id in triggeredIds)
        }

        val activeProfile = when {
            chargingActive -> "充電放行模式"
            isEffectivelyActive(TriggerType.TENSOR_THERMAL) -> "Tensor 溫控降負載"
            isEffectivelyActive(TriggerType.BATTERY_LOW) -> "低電量強力省電"
            isEffectivelyActive(TriggerType.NIGHT_SCHEDULE) -> "夜間極致待機"
            else -> "均衡省電"
        }

        return RuleEvaluationOutcome(
            triggeredRules = triggered,
            deactivatedRules = deactivated,
            activeProfileName = activeProfile,
            summaryMessages = summaries
        )
    }

    suspend fun executeRule(
        rule: AutomationRule,
        apps: List<ManagedAppInfo>,
        allowSystemPowerSaverLinkage: Boolean,
        allow60HzLinkage: Boolean,
        onSaveOriginalRefreshRate: suspend (Float) -> Unit = {}
    ): String {
        if (rule.triggerType == TriggerType.CHARGING_STATE) {
            if (allowSystemPowerSaverLinkage) {
                executor.setSystemLowPowerMode(false)
            }
            return "充電放行模式已啟動：暫緩背景清理以利相簿與雲端備份"
        }

        val categoryFilter = when (rule.triggerType) {
            TriggerType.NIGHT_SCHEDULE -> BackgroundPolicyEngine.HIGH_DRAIN_CATEGORIES
            else -> null
        }

        val targetApps = when (rule.triggerType) {
            TriggerType.TENSOR_THERMAL -> apps.filter { it.drainScore >= 40 }
            else -> apps
        }

        val killReport = smartKillEngine.executeKill(
            apps = targetApps,
            mode = rule.killMode,
            categoryFilter = categoryFilter
        )

        var policyUpdated = 0
        if (rule.applyRestrictedBucket || rule.restrictBackgroundOps) {
            val nonProtected = targetApps.filter {
                it.whitelistLevel == WhitelistLevel.NONE &&
                    (categoryFilter == null || it.category in categoryFilter)
            }
            for (app in nonProtected) {
                var touched = false
                if (rule.restrictBackgroundOps && !app.backgroundRestricted) {
                    if (policyEngine.setBackgroundRestriction(app.packageName, true).first) touched = true
                }
                if (rule.applyRestrictedBucket && app.standbyBucket != StandbyBucket.RESTRICTED) {
                    if (policyEngine.setStandbyBucket(app.packageName, StandbyBucket.RESTRICTED).first) touched = true
                }
                if (touched) policyUpdated++
            }
        }

        val extraNotes = mutableListOf<String>()
        if (rule.enableSystemPowerSaver && allowSystemPowerSaverLinkage) {
            if (executor.setSystemLowPowerMode(true).success) {
                extraNotes.add("已啟用系統省電")
            }
        }
        if (rule.lock60HzRefreshRate && allow60HzLinkage) {
            val originalHz = executor.getPeakRefreshRate()
            if (originalHz != null && originalHz > 60f) {
                onSaveOriginalRefreshRate(originalHz)
            }
            if (executor.setPeakRefreshRate(60f).success) {
                extraNotes.add("已鎖定 60Hz")
            }
        }

        val parts = buildList {
            add("停止 ${killReport.stoppedPackages.size} 個背景")
            if (policyUpdated > 0) add("降級/鎖定 $policyUpdated 個 App")
            addAll(extraNotes)
        }
        return "規則「${rule.name}」生效：${parts.joinToString("，")}"
    }
}
