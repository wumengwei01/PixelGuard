package com.pixelguard.core.model

enum class ProcessState(val labelZh: String) {
    RUNNING_BACKGROUND("活躍背景"),
    CACHED_FROZEN("系統凍結"),
    STOPPED("已強制停止"),
    UNKNOWN("待掃描")
}

enum class StandbyBucket(
    val numericCode: Int,
    val cliName: String,
    val labelEn: String,
    val labelZh: String
) {
    ACTIVE(10, "active", "Active", "活躍"),
    WORKING_SET(20, "working_set", "Working", "常用"),
    FREQUENT(30, "frequent", "Frequent", "一般"),
    RARE(40, "rare", "Rare", "罕用"),
    RESTRICTED(45, "restricted", "Restricted", "受限");

    companion object {
        fun fromCliOrCode(raw: String?): StandbyBucket {
            val cleaned = raw?.trim()?.lowercase() ?: return WORKING_SET
            return when {
                cleaned == "10" || cleaned.contains("active") -> ACTIVE
                cleaned == "20" || cleaned.contains("working") -> WORKING_SET
                cleaned == "30" || cleaned.contains("frequent") -> FREQUENT
                cleaned == "40" || cleaned.contains("rare") -> RARE
                cleaned == "45" || cleaned.contains("restricted") -> RESTRICTED
                else -> WORKING_SET
            }
        }
    }
}

enum class WhitelistLevel(val labelZh: String) {
    NONE("未保護"),
    L2_USER("L2 自訂白名單"),
    L1_RECOMMENDED("L1 智慧預護"),
    L0_SYSTEM_LOCKED("L0 系統鎖死")
}

enum class KillMode(val labelZh: String) {
    SMART("智慧清理"),
    DEEP("深度強停並鎖定")
}

enum class ExecTrack {
    BINDER,
    SHELL_FALLBACK,
    FAILED,
    SKIPPED
}

data class PrivilegedCommandResult(
    val success: Boolean,
    val track: ExecTrack,
    val rawOutput: String = "",
    val errorMessage: String? = null
)

data class ManagedAppInfo(
    val packageName: String,
    val appName: String,
    val category: String,
    val isSystemApp: Boolean,
    val processState: ProcessState,
    val isFrozenByOs: Boolean,
    val hasActiveWakeLock: Boolean,
    val alarmWakeupCount: Int,
    val backgroundRestricted: Boolean,
    val wakeLockRestricted: Boolean,
    val standbyBucket: StandbyBucket,
    val whitelistLevel: WhitelistLevel,
    val isForeground: Boolean = false,
    val statusNote: String = "",
    val isDeepLocked: Boolean = false
) {
    val isProtected: Boolean
        get() = whitelistLevel != WhitelistLevel.NONE || isForeground

    val drainScore: Int
        get() {
            var score = 0
            if (processState == ProcessState.RUNNING_BACKGROUND) score += 40
            if (hasActiveWakeLock) score += 35
            score += (alarmWakeupCount.coerceAtMost(80) / 2)
            if (!backgroundRestricted && processState == ProcessState.RUNNING_BACKGROUND) score += 15
            return score.coerceAtMost(100)
        }
}

data class KillReport(
    val mode: KillMode,
    val stoppedPackages: List<String>,
    val lockedPackages: List<String> = emptyList(),
    val skippedFrozenCount: Int,
    val skippedProtectedCount: Int,
    val failedPackages: Map<String, String>,
    val usedFallbackCount: Int
)
