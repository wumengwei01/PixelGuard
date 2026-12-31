package com.pixelguard.core.domain

import com.pixelguard.core.model.ExecTrack
import com.pixelguard.core.model.KillMode
import com.pixelguard.core.model.KillReport
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.ProcessState
import com.pixelguard.core.shizuku.PrivilegedExecutor

/**
 * State-aware force-stop engine built for Google Pixel's Cached Apps Freezer architecture.
 *
 * - [KillMode.SMART]: Stops only non-whitelisted apps actively running in the background,
 *   sparing OS-frozen cached processes to prevent Tensor cold-start spikes.
 * - [KillMode.DEEP]: Deep Force-Stop & Lock — locks background execution (AppOps + WAKE_LOCK +
 *   RESTRICTED standby bucket) and force-stops all non-whitelisted running and cached processes
 *   so they cannot auto-restart in the background.
 */
class SmartKillEngine(
    private val executor: PrivilegedExecutor,
    private val safetyGuard: SafetyWhitelistGuard,
    private val policyEngine: BackgroundPolicyEngine? = null
) {

    fun selectCandidates(
        apps: List<ManagedAppInfo>,
        mode: KillMode,
        topForegroundPackage: String?,
        categoryFilter: Set<String>? = null
    ): List<ManagedAppInfo> {
        return apps.filter { app ->
            if (!safetyGuard.canForceStop(app.packageName, app.whitelistLevel, topForegroundPackage)) {
                return@filter false
            }
            if (categoryFilter != null && app.category !in categoryFilter) {
                return@filter false
            }
            when (mode) {
                KillMode.SMART -> app.processState == ProcessState.RUNNING_BACKGROUND
                KillMode.DEEP -> app.processState == ProcessState.RUNNING_BACKGROUND ||
                    app.processState == ProcessState.CACHED_FROZEN
            }
        }
    }

    suspend fun executeKill(
        apps: List<ManagedAppInfo>,
        mode: KillMode,
        categoryFilter: Set<String>? = null,
        lockAfterKill: Boolean = (mode == KillMode.DEEP)
    ): KillReport {
        val foregroundPkg = executor.getTopResumedPackage()
        var skippedProtected = 0
        var skippedFrozen = 0

        for (app in apps) {
            if (!safetyGuard.canForceStop(app.packageName, app.whitelistLevel, foregroundPkg)) {
                skippedProtected++
            } else if (mode == KillMode.SMART && app.processState == ProcessState.CACHED_FROZEN) {
                skippedFrozen++
            }
        }

        val candidates = selectCandidates(apps, mode, foregroundPkg, categoryFilter)
        val stopped = mutableListOf<String>()
        val locked = mutableListOf<String>()
        val failed = mutableMapOf<String, String>()
        var fallbackCount = 0

        for (candidate in candidates) {
            val res = if (lockAfterKill) {
                if (policyEngine != null) {
                    policyEngine.forceStopAndLock(candidate.packageName)
                } else {
                    executor.forceStopAndLockPackage(candidate.packageName)
                }
            } else {
                executor.forceStopPackage(candidate.packageName)
            }

            if (res.success) {
                stopped.add(candidate.packageName)
                if (lockAfterKill) {
                    locked.add(candidate.packageName)
                }
                if (res.track == ExecTrack.SHELL_FALLBACK) {
                    fallbackCount++
                }
            } else {
                failed[candidate.packageName] = res.errorMessage ?: "未知錯誤"
            }
        }

        return KillReport(
            mode = mode,
            stoppedPackages = stopped,
            lockedPackages = locked,
            skippedFrozenCount = skippedFrozen,
            skippedProtectedCount = skippedProtected,
            failedPackages = failed,
            usedFallbackCount = fallbackCount
        )
    }

    suspend fun forceStopSingle(
        app: ManagedAppInfo,
        lock: Boolean = false,
        topForegroundPackage: String? = null
    ): Pair<Boolean, String> {
        val fg = topForegroundPackage ?: executor.getTopResumedPackage()
        if (!safetyGuard.canForceStop(app.packageName, app.whitelistLevel, fg)) {
            return false to "受白名單或前景保護，已攔截強制停止"
        }
        val res = if (lock) {
            if (policyEngine != null) {
                policyEngine.forceStopAndLock(app.packageName)
            } else {
                executor.forceStopAndLockPackage(app.packageName)
            }
        } else {
            executor.forceStopPackage(app.packageName)
        }
        return if (res.success) {
            val trackTag = if (res.track == ExecTrack.BINDER) "Binder" else "Shell"
            val verb = if (lock) "已強制停止並鎖定背景" else "已強制停止"
            true to "$verb ${app.appName} ($trackTag)"
        } else {
            false to "操作失敗：${res.errorMessage ?: "Shizuku 未連線"}"
        }
    }
}
