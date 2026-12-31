package com.pixelguard.core.model

enum class TriggerType(val labelZh: String) {
    BATTERY_LOW("低電量門檻"),
    NIGHT_SCHEDULE("夜間排程時段"),
    CHARGING_STATE("充電狀態切換"),
    TENSOR_THERMAL("機身溫控保護")
}

data class AutomationRule(
    val id: String,
    val name: String,
    val enabled: Boolean,
    val triggerType: TriggerType,
    val batteryThresholdPercent: Int = 20,
    val thermalThresholdC: Float = 39.0f,
    val scheduleStartHour: Int = 23,
    val scheduleStartMinute: Int = 30,
    val scheduleEndHour: Int = 7,
    val scheduleEndMinute: Int = 0,
    val killMode: KillMode = KillMode.SMART,
    val applyRestrictedBucket: Boolean = true,
    val restrictBackgroundOps: Boolean = true,
    val enableSystemPowerSaver: Boolean = false,
    val lock60HzRefreshRate: Boolean = false,
    val cooldownMinutes: Int = 15,
    val lastTriggeredAtMs: Long = 0L,
    val isActiveNow: Boolean = false
) {
    fun describeTrigger(): String = when (triggerType) {
        TriggerType.BATTERY_LOW -> "電量 ≤ $batteryThresholdPercent% 且未充電"
        TriggerType.NIGHT_SCHEDULE -> java.lang.String.format(
            java.util.Locale.US,
            "每日 %02d:%02d – %02d:%02d",
            scheduleStartHour,
            scheduleStartMinute,
            scheduleEndHour,
            scheduleEndMinute
        )
        TriggerType.CHARGING_STATE -> "接上電源暫緩限制 · 拔除時自動恢復"
        TriggerType.TENSOR_THERMAL -> java.lang.String.format(
            java.util.Locale.US,
            "電池溫度 ≥ %.1f°C 或中度以上熱節流",
            thermalThresholdC
        )
    }

    fun describeActions(): String = buildList {
        if (triggerType == TriggerType.CHARGING_STATE) {
            add("充電時放寬雲端備份與背景同步")
            add("拔除充電器後立即切回省電配置")
        } else {
            add("${killMode.labelZh}非白名單背景")
            if (applyRestrictedBucket) add("降級 Standby Bucket 至受限")
            if (restrictBackgroundOps) add("封鎖 RUN_ANY_IN_BACKGROUND")
            if (enableSystemPowerSaver) add("聯動系統省電模式")
            if (lock60HzRefreshRate) add("鎖定 60Hz 更新率")
        }
    }.joinToString(" + ")
}

enum class AuditSource(val tag: String) {
    MANUAL("手動"),
    RULE("自動規則"),
    QS_TILE("快速磁貼"),
    POLICY("權限管控"),
    WHITELIST("白名單"),
    RESTORE("一鍵還原"),
    SYSTEM("系統")
}

data class AuditLogEntry(
    val id: Long = 0,
    val timestampMs: Long,
    val source: AuditSource,
    val summary: String,
    val commandPreview: String = "",
    val success: Boolean = true
)

data class ShizukuConnectionState(
    val isInstalled: Boolean = false,
    val isBinderAlive: Boolean = false,
    val isPermissionGranted: Boolean = false,
    val isUserServiceBound: Boolean = false,
    val serverUid: Int = -1,
    val statusMessage: String = "檢查 Shizuku 狀態中..."
) {
    val isReady: Boolean
        get() = isBinderAlive && isPermissionGranted && isUserServiceBound
}

data class CapabilityCheck(
    val code: String,
    val description: String,
    val available: Boolean
)
