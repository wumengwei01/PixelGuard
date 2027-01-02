package com.pixelguard.core.domain

import android.content.Context
import android.content.SharedPreferences
import com.pixelguard.core.model.BatteryTelemetry
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.ProcessState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AutoDrainGuardConfig(
    val enabled: Boolean = true,
    val drainScoreThreshold: Int = 55,
    val requiredStrikes: Int = 2,
    val pauseWhileCharging: Boolean = true,
    val notifyOnAutoLock: Boolean = true
)

data class TrackedDrainerState(
    val packageName: String,
    val appName: String,
    val drainScore: Int,
    val consecutiveStrikes: Int,
    val requiredStrikes: Int,
    val hasWakeLock: Boolean,
    val alarmWakeupCount: Int,
    val firstSeenMs: Long,
    val lastSeenMs: Long
)

data class AutoLockedRecord(
    val packageName: String,
    val appName: String,
    val drainScore: Int,
    val reason: String,
    val timestampMs: Long
)

data class AutoDrainGuardState(
    val enabled: Boolean = true,
    val isPausedByCharging: Boolean = false,
    val watchingApps: List<TrackedDrainerState> = emptyList(),
    val recentAutoLocks: List<AutoLockedRecord> = emptyList(),
    val totalAutoLockedCount: Int = 0,
    val lastEvaluatedAtMs: Long = 0L
)

data class AutoDrainGuardOutcome(
    val newlyLocked: List<AutoLockedRecord> = emptyList(),
    val watchingApps: List<TrackedDrainerState> = emptyList(),
    val isPausedByCharging: Boolean = false,
    val shouldScheduleConfirmProbe: Boolean = false,
    val shouldNotify: Boolean = false,
    val notificationTitle: String? = null,
    val notificationBody: String? = null,
    val summaryMessage: String? = null
)

/**
 * Autonomous background high-power-drain tracker & auto-locker.
 *
 * Design principles:
 *  1. Zero false-positive streak detection: tracks consecutive high-drain detections before locking,
 *     automatically resetting strikes if an app goes idle/foreground or expires past [STRIKE_DECAY_MS].
 *  2. Strict safety rails: never touches L0 system, L1 recommended, L2 user-whitelisted, foreground,
 *     already deep-locked, or cached-frozen apps.
 *  3. Manual-unlock respect: unlocking an app grants a [USER_UNLOCK_COOLDOWN_MS] grace window so
 *     the engine never fights the user by immediately re-locking it.
 *  4. Process-death resilience: persists active suspects, unlock cooldowns, and auto-lock history
 *     in lightweight SharedPreferences (optional / nullable for pure JVM unit tests).
 */
class AutoDrainGuardEngine(
    private val smartKillEngine: SmartKillEngine,
    private val prefs: SharedPreferences? = null
) {
    companion object {
        private const val PREFS_NAME = "pixelguard_auto_drain_guard"
        private const val KEY_TOTAL_LOCKED = "total_auto_locked"
        private const val KEY_RECENT_LOCKS = "recent_auto_locks"
        private const val KEY_SUSPECTS = "active_suspects"
        private const val KEY_COOLDOWNS = "manual_unlock_cooldowns"

        const val MIN_THRESHOLD = 35
        const val MAX_THRESHOLD = 90
        const val MIN_STRIKES = 1
        const val MAX_STRIKES = 5

        /** Consecutive-scan debounce so back-to-back foreground + rule scans don't double-count. */
        const val SAME_SCAN_DEBOUNCE_MS = 8_000L

        /** Stale suspect strikes older than 45 minutes decay back to 1 on next appearance. */
        const val STRIKE_DECAY_MS = 45 * 60_000L

        /** Grace cooldown after user manually unlocks an app so it is not re-locked immediately. */
        const val USER_UNLOCK_COOLDOWN_MS = 60 * 60_000L

        const val MAX_LOCKS_PER_CYCLE = 6
        const val MAX_RECENT_RECORDS = 20

        val THRESHOLD_PRESETS = listOf(45, 55, 70)
        val STRIKE_PRESETS = listOf(1, 2, 3)

        fun create(context: Context, smartKillEngine: SmartKillEngine): AutoDrainGuardEngine {
            val sp = runCatching {
                context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }.getOrNull()
            return AutoDrainGuardEngine(smartKillEngine = smartKillEngine, prefs = sp)
        }
    }

    private val lock = Any()
    private val suspects = LinkedHashMap<String, TrackedDrainerState>()
    private val manualUnlockCooldownUntil = HashMap<String, Long>()
    private val recentLocks = ArrayDeque<AutoLockedRecord>()
    private var totalAutoLockedCount: Int = 0

    private val _state = MutableStateFlow(AutoDrainGuardState())
    val state: StateFlow<AutoDrainGuardState> = _state.asStateFlow()

    init {
        loadPersistedState()
    }

    fun markUserUnlocked(packageName: String, nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            suspects.remove(packageName)
            manualUnlockCooldownUntil[packageName] = nowMs + USER_UNLOCK_COOLDOWN_MS
            persistStateLocked()
            _state.value = _state.value.copy(
                watchingApps = suspects.values.sortedByDescending { it.drainScore }
            )
        }
    }

    fun markUserUnlockedAll(packageNames: Collection<String>, nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            for (pkg in packageNames) {
                suspects.remove(pkg)
                manualUnlockCooldownUntil[pkg] = nowMs + USER_UNLOCK_COOLDOWN_MS
            }
            persistStateLocked()
            _state.value = _state.value.copy(
                watchingApps = suspects.values.sortedByDescending { it.drainScore }
            )
        }
    }

    fun clearHistory() {
        synchronized(lock) {
            recentLocks.clear()
            persistStateLocked()
            _state.value = _state.value.copy(recentAutoLocks = emptyList())
        }
    }

    fun clearWatchingSuspects() {
        synchronized(lock) {
            suspects.clear()
            persistStateLocked()
            _state.value = _state.value.copy(watchingApps = emptyList())
        }
    }

    suspend fun evaluate(
        apps: List<ManagedAppInfo>,
        battery: BatteryTelemetry,
        config: AutoDrainGuardConfig,
        shizukuReady: Boolean,
        nowMs: Long = System.currentTimeMillis(),
        bypassDebounce: Boolean = false
    ): AutoDrainGuardOutcome {
        val threshold = config.drainScoreThreshold.coerceIn(MIN_THRESHOLD, MAX_THRESHOLD)
        val requiredStrikes = config.requiredStrikes.coerceIn(MIN_STRIKES, MAX_STRIKES)

        if (!config.enabled) {
            synchronized(lock) {
                suspects.clear()
                persistStateLocked()
                _state.value = _state.value.copy(
                    enabled = false,
                    isPausedByCharging = false,
                    watchingApps = emptyList(),
                    lastEvaluatedAtMs = nowMs
                )
            }
            return AutoDrainGuardOutcome()
        }

        if (config.pauseWhileCharging && battery.isCharging) {
            synchronized(lock) {
                suspects.clear()
                persistStateLocked()
                _state.value = _state.value.copy(
                    enabled = true,
                    isPausedByCharging = true,
                    watchingApps = emptyList(),
                    lastEvaluatedAtMs = nowMs
                )
            }
            return AutoDrainGuardOutcome(isPausedByCharging = true)
        }

        if (!shizukuReady || apps.isEmpty()) {
            synchronized(lock) {
                _state.value = _state.value.copy(
                    enabled = true,
                    isPausedByCharging = false,
                    watchingApps = suspects.values.sortedByDescending { it.drainScore },
                    lastEvaluatedAtMs = nowMs
                )
            }
            return AutoDrainGuardOutcome(
                watchingApps = _state.value.watchingApps
            )
        }

        // Phase 1: Update suspect strike map under lock & identify apps ready to auto-lock
        val readyToLock = ArrayList<Pair<ManagedAppInfo, TrackedDrainerState>>()
        synchronized(lock) {
            // Prune expired manual-unlock cooldowns
            val cooldownIter = manualUnlockCooldownUntil.entries.iterator()
            while (cooldownIter.hasNext()) {
                if (cooldownIter.next().value <= nowMs) {
                    cooldownIter.remove()
                }
            }

            val qualifyingByPkg = HashMap<String, ManagedAppInfo>()
            for (app in apps) {
                val cooldownUntil = manualUnlockCooldownUntil[app.packageName] ?: 0L
                val inCooldown = cooldownUntil > nowMs
                val qualifies = !app.isProtected &&
                    !app.isDeepLocked &&
                    !inCooldown &&
                    app.processState == ProcessState.RUNNING_BACKGROUND &&
                    app.drainScore >= threshold
                if (qualifies) {
                    qualifyingByPkg[app.packageName] = app
                }
            }

            // Clear strikes for apps that stopped draining, went foreground, were locked, or whitelisted
            val suspectIter = suspects.entries.iterator()
            while (suspectIter.hasNext()) {
                val entry = suspectIter.next()
                if (entry.key !in qualifyingByPkg) {
                    suspectIter.remove()
                }
            }

            // Update or insert qualifying suspects
            for ((pkg, app) in qualifyingByPkg) {
                val existing = suspects[pkg]
                val nextState = if (existing == null) {
                    TrackedDrainerState(
                        packageName = pkg,
                        appName = app.appName,
                        drainScore = app.drainScore,
                        consecutiveStrikes = 1,
                        requiredStrikes = requiredStrikes,
                        hasWakeLock = app.hasActiveWakeLock,
                        alarmWakeupCount = app.alarmWakeupCount,
                        firstSeenMs = nowMs,
                        lastSeenMs = nowMs
                    )
                } else {
                    val elapsedSinceLast = (nowMs - existing.lastSeenMs).coerceAtLeast(0L)
                    val newStrikes = when {
                        elapsedSinceLast > STRIKE_DECAY_MS -> 1
                        !bypassDebounce && elapsedSinceLast < SAME_SCAN_DEBOUNCE_MS -> existing.consecutiveStrikes
                        else -> existing.consecutiveStrikes + 1
                    }
                    existing.copy(
                        appName = app.appName,
                        drainScore = app.drainScore,
                        consecutiveStrikes = newStrikes,
                        requiredStrikes = requiredStrikes,
                        hasWakeLock = app.hasActiveWakeLock,
                        alarmWakeupCount = app.alarmWakeupCount,
                        firstSeenMs = if (elapsedSinceLast > STRIKE_DECAY_MS) nowMs else existing.firstSeenMs,
                        lastSeenMs = if (!bypassDebounce && elapsedSinceLast < SAME_SCAN_DEBOUNCE_MS) {
                            existing.lastSeenMs
                        } else {
                            nowMs
                        }
                    )
                }
                suspects[pkg] = nextState
                if (nextState.consecutiveStrikes >= requiredStrikes) {
                    readyToLock.add(app to nextState)
                }
            }
        }

        // Phase 2: Execute privileged deep force-stop & lock outside synchronized block
        val lockedRecords = ArrayList<AutoLockedRecord>()
        val sortedTargets = readyToLock
            .sortedByDescending { it.first.drainScore }
            .take(MAX_LOCKS_PER_CYCLE)

        for ((app, tracked) in sortedTargets) {
            val (ok, _) = smartKillEngine.forceStopSingle(app, lock = true)
            if (ok) {
                val reason = buildLockReason(app, tracked)
                lockedRecords.add(
                    AutoLockedRecord(
                        packageName = app.packageName,
                        appName = app.appName,
                        drainScore = app.drainScore,
                        reason = reason,
                        timestampMs = nowMs
                    )
                )
            }
        }

        // Phase 3: Commit locked records & persist state
        val remainingWatching: List<TrackedDrainerState>
        synchronized(lock) {
            for (rec in lockedRecords) {
                suspects.remove(rec.packageName)
                recentLocks.addFirst(rec)
                while (recentLocks.size > MAX_RECENT_RECORDS) {
                    recentLocks.removeLast()
                }
                totalAutoLockedCount += 1
            }
            remainingWatching = suspects.values.sortedByDescending { it.drainScore }
            persistStateLocked()
            _state.value = AutoDrainGuardState(
                enabled = true,
                isPausedByCharging = false,
                watchingApps = remainingWatching,
                recentAutoLocks = recentLocks.toList(),
                totalAutoLockedCount = totalAutoLockedCount,
                lastEvaluatedAtMs = nowMs
            )
        }

        val shouldNotify = config.notifyOnAutoLock && lockedRecords.isNotEmpty()
        val notifTitle = if (lockedRecords.isNotEmpty()) {
            "已自動追蹤並鎖定 ${lockedRecords.size} 個高耗電背景"
        } else {
            null
        }
        val notifBody = if (lockedRecords.isNotEmpty()) {
            val names = lockedRecords.take(3).joinToString("、") { "${it.appName}(${it.drainScore}分)" }
            val more = if (lockedRecords.size > 3) " 等 ${lockedRecords.size} 個 App" else ""
            "已強制停止並鎖定 $names$more，封鎖背景喚醒與 WakeLock。如需放行可於「耗電」分頁一鍵解除或加入白名單。"
        } else {
            null
        }
        val summary = if (lockedRecords.isNotEmpty()) {
            val names = lockedRecords.take(3).joinToString("、") { it.appName }
            "自動高耗電鎖定：$names（共 ${lockedRecords.size} 個 App，已深鎖背景與 WakeLock）"
        } else {
            null
        }

        return AutoDrainGuardOutcome(
            newlyLocked = lockedRecords,
            watchingApps = remainingWatching,
            isPausedByCharging = false,
            shouldScheduleConfirmProbe = remainingWatching.isNotEmpty() && lockedRecords.isEmpty(),
            shouldNotify = shouldNotify,
            notificationTitle = notifTitle,
            notificationBody = notifBody,
            summaryMessage = summary
        )
    }

    private fun buildLockReason(app: ManagedAppInfo, tracked: TrackedDrainerState): String {
        val parts = ArrayList<String>()
        if (app.hasActiveWakeLock) parts.add("持有 WakeLock")
        if (app.alarmWakeupCount >= 6) parts.add("喚醒 ${app.alarmWakeupCount} 次")
        if (parts.isEmpty()) parts.add("持續高耗電背景")
        if (tracked.requiredStrikes > 1) {
            parts.add("連續 ${tracked.consecutiveStrikes} 次達標")
        }
        return "${parts.joinToString(" · ")}（${app.drainScore}分）"
    }

    private fun loadPersistedState() {
        val sp = prefs ?: return
        synchronized(lock) {
            totalAutoLockedCount = sp.getInt(KEY_TOTAL_LOCKED, 0).coerceAtLeast(0)

            val rawLocks = sp.getString(KEY_RECENT_LOCKS, "").orEmpty()
            recentLocks.clear()
            rawLocks.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                val parts = line.split('\t')
                if (parts.size >= 5) {
                    val rec = AutoLockedRecord(
                        packageName = unescapeField(parts[0]),
                        appName = unescapeField(parts[1]),
                        drainScore = parts[2].toIntOrNull() ?: 0,
                        reason = unescapeField(parts[3]),
                        timestampMs = parts[4].toLongOrNull() ?: 0L
                    )
                    if (rec.packageName.isNotBlank() && recentLocks.size < MAX_RECENT_RECORDS) {
                        recentLocks.addLast(rec)
                    }
                }
            }

            val rawSuspects = sp.getString(KEY_SUSPECTS, "").orEmpty()
            suspects.clear()
            rawSuspects.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                val parts = line.split('\t')
                if (parts.size >= 9) {
                    val st = TrackedDrainerState(
                        packageName = unescapeField(parts[0]),
                        appName = unescapeField(parts[1]),
                        drainScore = parts[2].toIntOrNull() ?: 0,
                        consecutiveStrikes = parts[3].toIntOrNull() ?: 1,
                        requiredStrikes = parts[4].toIntOrNull() ?: 2,
                        hasWakeLock = parts[5] == "1",
                        alarmWakeupCount = parts[6].toIntOrNull() ?: 0,
                        firstSeenMs = parts[7].toLongOrNull() ?: 0L,
                        lastSeenMs = parts[8].toLongOrNull() ?: 0L
                    )
                    if (st.packageName.isNotBlank()) {
                        suspects[st.packageName] = st
                    }
                }
            }

            val rawCooldowns = sp.getString(KEY_COOLDOWNS, "").orEmpty()
            manualUnlockCooldownUntil.clear()
            val now = System.currentTimeMillis()
            rawCooldowns.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                val parts = line.split('\t')
                if (parts.size >= 2) {
                    val pkg = unescapeField(parts[0])
                    val until = parts[1].toLongOrNull() ?: 0L
                    if (pkg.isNotBlank() && until > now) {
                        manualUnlockCooldownUntil[pkg] = until
                    }
                }
            }

            _state.value = AutoDrainGuardState(
                enabled = true,
                isPausedByCharging = false,
                watchingApps = suspects.values.sortedByDescending { it.drainScore },
                recentAutoLocks = recentLocks.toList(),
                totalAutoLockedCount = totalAutoLockedCount,
                lastEvaluatedAtMs = 0L
            )
        }
    }

    private fun persistStateLocked() {
        val sp = prefs ?: return
        val encodedLocks = recentLocks.joinToString("\n") { r ->
            listOf(
                escapeField(r.packageName),
                escapeField(r.appName),
                r.drainScore.toString(),
                escapeField(r.reason),
                r.timestampMs.toString()
            ).joinToString("\t")
        }
        val encodedSuspects = suspects.values.joinToString("\n") { s ->
            listOf(
                escapeField(s.packageName),
                escapeField(s.appName),
                s.drainScore.toString(),
                s.consecutiveStrikes.toString(),
                s.requiredStrikes.toString(),
                if (s.hasWakeLock) "1" else "0",
                s.alarmWakeupCount.toString(),
                s.firstSeenMs.toString(),
                s.lastSeenMs.toString()
            ).joinToString("\t")
        }
        val encodedCooldowns = manualUnlockCooldownUntil.entries.joinToString("\n") { (pkg, until) ->
            "${escapeField(pkg)}\t$until"
        }
        sp.edit()
            .putInt(KEY_TOTAL_LOCKED, totalAutoLockedCount)
            .putString(KEY_RECENT_LOCKS, encodedLocks)
            .putString(KEY_SUSPECTS, encodedSuspects)
            .putString(KEY_COOLDOWNS, encodedCooldowns)
            .apply()
    }

    private fun escapeField(raw: String): String =
        raw.replace("\\", "\\\\").replace("\t", " ").replace("\n", " ").replace("\r", " ")

    private fun unescapeField(raw: String): String =
        raw.replace("\\\\", "\\")
}
