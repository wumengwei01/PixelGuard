package com.pixelguard.core.domain

import com.pixelguard.core.model.KillMode
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.MemoryCleanMode
import com.pixelguard.core.model.MemoryCleanReport
import com.pixelguard.core.model.MemoryTelemetry
import com.pixelguard.core.model.ProcessState
import com.pixelguard.core.shizuku.PrivilegedExecutor
import kotlinx.coroutines.delay

/**
 * Pixel RAM reclamation engine powered by Shizuku UID 2000 privileges.
 *
 * - [MemoryCleanMode.STANDARD]: Requests non-protected background/cached apps to release caches
 *   via `am send-trim-memory COMPLETE`, then runs `IActivityManager.killAllBackgroundProcesses` (`am kill-all`)
 *   to reclaim background cache RAM without disturbing foreground apps or critical services.
 * - [MemoryCleanMode.DEEP]: Additionally runs [SmartKillEngine] in [KillMode.DEEP] to force-stop
 *   stubborn non-whitelisted background apps holding native heap, followed by `am kill-all`.
 */
class MemoryCleanerEngine(
    private val executor: PrivilegedExecutor,
    private val smartKillEngine: SmartKillEngine,
    private val safetyGuard: SafetyWhitelistGuard,
    private val settleDelayMs: Long = 350L
) {

    suspend fun cleanMemory(
        apps: List<ManagedAppInfo>,
        mode: MemoryCleanMode,
        readCurrentMemory: suspend () -> MemoryTelemetry
    ): MemoryCleanReport {
        val before = readCurrentMemory()
        val foregroundPkg = executor.getTopResumedPackage()

        // 1. Send trim-memory signal to non-protected running or cached apps to flush UI/bitmap pools
        var trimmedCount = 0
        val trimCandidates = apps.filter { app ->
            safetyGuard.canForceStop(app.packageName, app.whitelistLevel, foregroundPkg) &&
                (app.processState == ProcessState.RUNNING_BACKGROUND || app.processState == ProcessState.CACHED_FROZEN)
        }
        for (app in trimCandidates) {
            if (executor.sendTrimMemory(app.packageName, "COMPLETE").success) {
                trimmedCount++
            }
        }

        // 2. Deep mode additionally force-stops non-whitelisted processes holding persistent RAM
        var forceStoppedCount = 0
        if (mode == MemoryCleanMode.DEEP) {
            val killReport = smartKillEngine.executeKill(apps, KillMode.DEEP, lockAfterKill = false)
            forceStoppedCount = killReport.stoppedPackages.size
        }

        // 3. Reclaim OS-managed background & cached process memory
        val killAllRes = executor.killAllBackgroundProcesses()

        // Trigger local GC for PixelGuard's own heap
        System.gc()

        if (settleDelayMs > 0L) {
            delay(settleDelayMs)
        }
        val after = readCurrentMemory()

        return MemoryCleanReport(
            mode = mode,
            availableBeforeMb = before.availableRamMb,
            availableAfterMb = after.availableRamMb,
            trimmedCount = trimmedCount,
            forceStoppedCount = forceStoppedCount,
            killedBackgroundCache = killAllRes.success
        )
    }
}
