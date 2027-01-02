package com.pixelguard

import com.pixelguard.core.domain.AutoDrainGuardConfig
import com.pixelguard.core.domain.AutoDrainGuardEngine
import com.pixelguard.core.domain.BackgroundPolicyEngine
import com.pixelguard.core.domain.SafetyWhitelistGuard
import com.pixelguard.core.domain.SmartKillEngine
import com.pixelguard.core.model.BatteryTelemetry
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.ProcessState
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.core.model.WhitelistLevel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoDrainGuardTest {

    private fun buildFixture(): Triple<AutoDrainGuardEngine, FakePrivilegedExecutor, InMemoryAppPolicyDao> {
        val executor = FakePrivilegedExecutor()
        val dao = InMemoryAppPolicyDao()
        val guard = SafetyWhitelistGuard(selfPackageName = "com.pixelguard")
        val policyEngine = BackgroundPolicyEngine(executor, dao, guard)
        val smartKillEngine = SmartKillEngine(executor, guard, policyEngine)
        val engine = AutoDrainGuardEngine(smartKillEngine = smartKillEngine, prefs = null)
        return Triple(engine, executor, dao)
    }

    private fun app(
        pkg: String,
        name: String = pkg.substringAfterLast('.'),
        state: ProcessState = ProcessState.RUNNING_BACKGROUND,
        wakeLock: Boolean = true,
        alarms: Int = 10,
        bgRestricted: Boolean = false,
        whitelist: WhitelistLevel = WhitelistLevel.NONE,
        foreground: Boolean = false,
        deepLocked: Boolean = false
    ) = ManagedAppInfo(
        packageName = pkg,
        appName = name,
        category = "社群",
        isSystemApp = false,
        processState = state,
        isFrozenByOs = state == ProcessState.CACHED_FROZEN,
        hasActiveWakeLock = wakeLock,
        alarmWakeupCount = alarms,
        backgroundRestricted = bgRestricted,
        wakeLockRestricted = false,
        standbyBucket = StandbyBucket.WORKING_SET,
        whitelistLevel = whitelist,
        isForeground = foreground,
        isDeepLocked = deepLocked
    )

    private val dischargingBattery = BatteryTelemetry(levelPercent = 72, isCharging = false)
    private val chargingBattery = BatteryTelemetry(levelPercent = 72, isCharging = true)

    @Test
    fun `tracks consecutive strikes debounces rapid scans and auto locks on second strike`() = runTest {
        val (engine, executor, dao) = buildFixture()
        val rogue = app("com.social.rogue", "RogueApp", wakeLock = true, alarms = 12) // score 96
        val config = AutoDrainGuardConfig(
            enabled = true,
            drainScoreThreshold = 55,
            requiredStrikes = 2,
            pauseWhileCharging = true,
            notifyOnAutoLock = true
        )

        var now = 100_000L

        // Scan 1 -> Strike 1/2, watching only, triggers confirm probe
        val out1 = engine.evaluate(listOf(rogue), dischargingBattery, config, shizukuReady = true, nowMs = now)
        assertTrue(out1.newlyLocked.isEmpty())
        assertEquals(1, out1.watchingApps.size)
        assertEquals(1, out1.watchingApps.first().consecutiveStrikes)
        assertTrue(out1.shouldScheduleConfirmProbe)
        assertTrue(executor.lockedPackages.isEmpty())

        // Rapid scan 3 seconds later (< 8s debounce) -> stays at Strike 1/2, no accidental double-count
        now += 3_000L
        val outDebounced = engine.evaluate(listOf(rogue), dischargingBattery, config, shizukuReady = true, nowMs = now)
        assertTrue(outDebounced.newlyLocked.isEmpty())
        assertEquals(1, outDebounced.watchingApps.first().consecutiveStrikes)

        // Scan 20 seconds later (>= 8s debounce) -> Strike 2/2 -> AUTO LOCK!
        now += 20_000L
        val out2 = engine.evaluate(listOf(rogue), dischargingBattery, config, shizukuReady = true, nowMs = now)
        assertEquals(1, out2.newlyLocked.size)
        assertEquals("com.social.rogue", out2.newlyLocked.first().packageName)
        assertTrue(out2.shouldNotify)
        assertFalse(out2.shouldScheduleConfirmProbe)
        assertTrue(out2.watchingApps.isEmpty())
        assertEquals(listOf("com.social.rogue"), executor.lockedPackages)
        assertEquals(true, dao.getByPackage("com.social.rogue")?.isDeepLocked)
        assertEquals(1, engine.state.value.totalAutoLockedCount)
        assertEquals(1, engine.state.value.recentAutoLocks.size)
    }

    @Test
    fun `transient spike clears suspect strike so brief background sync is never falsely locked`() = runTest {
        val (engine, executor, _) = buildFixture()
        val syncApp = app("com.sync.brief", "BriefSync", wakeLock = true)
        val idleApp = syncApp.copy(processState = ProcessState.CACHED_FROZEN, hasActiveWakeLock = false, alarmWakeupCount = 0)
        val config = AutoDrainGuardConfig(enabled = true, drainScoreThreshold = 55, requiredStrikes = 2)

        var now = 500_000L
        val out1 = engine.evaluate(listOf(syncApp), dischargingBattery, config, shizukuReady = true, nowMs = now)
        assertEquals(1, out1.watchingApps.size)

        // App finishes brief sync and freezes -> strike resets
        now += 15_000L
        val out2 = engine.evaluate(listOf(idleApp), dischargingBattery, config, shizukuReady = true, nowMs = now)
        assertTrue(out2.watchingApps.isEmpty())
        assertTrue(out2.newlyLocked.isEmpty())

        // Appears again later -> starts fresh at 1/2 instead of locking immediately
        now += 30_000L
        val out3 = engine.evaluate(listOf(syncApp), dischargingBattery, config, shizukuReady = true, nowMs = now)
        assertTrue(out3.newlyLocked.isEmpty())
        assertEquals(1, out3.watchingApps.first().consecutiveStrikes)
        assertTrue(executor.lockedPackages.isEmpty())
    }

    @Test
    fun `strictly excludes protected foreground frozen and already deep locked apps`() = runTest {
        val (engine, executor, _) = buildFixture()
        val apps = listOf(
            app("jp.naver.line.android", "LINE", whitelist = WhitelistLevel.L1_RECOMMENDED),
            app("com.user.vip", "UserVIP", whitelist = WhitelistLevel.L2_USER),
            app("com.android.systemui", "SystemUI", whitelist = WhitelistLevel.L0_SYSTEM_LOCKED),
            app("com.game.active", "ActiveGame", foreground = true),
            app("com.cached.quiet", "CachedApp", state = ProcessState.CACHED_FROZEN),
            app("com.already.locked", "AlreadyLocked", deepLocked = true),
            app("com.low.score", "LowScore", wakeLock = false, alarms = 0, bgRestricted = true) // score 40 < 55
        )
        val config = AutoDrainGuardConfig(enabled = true, drainScoreThreshold = 55, requiredStrikes = 1)

        val out = engine.evaluate(apps, dischargingBattery, config, shizukuReady = true, nowMs = 1_000_000L)
        assertTrue(out.newlyLocked.isEmpty())
        assertTrue(out.watchingApps.isEmpty())
        assertTrue(executor.lockedPackages.isEmpty())
    }

    @Test
    fun `respects pauseWhileCharging toggle and resumes immediately when unplugged`() = runTest {
        val (engine, executor, _) = buildFixture()
        val heavy = app("com.heavy.bg", "HeavyBG", wakeLock = true)
        val pausedConfig = AutoDrainGuardConfig(
            enabled = true,
            drainScoreThreshold = 55,
            requiredStrikes = 1,
            pauseWhileCharging = true
        )

        val outPaused = engine.evaluate(listOf(heavy), chargingBattery, pausedConfig, shizukuReady = true, nowMs = 100_000L)
        assertTrue(outPaused.isPausedByCharging)
        assertTrue(outPaused.newlyLocked.isEmpty())
        assertTrue(executor.lockedPackages.isEmpty())

        // If user disables pauseWhileCharging, locks even while charging
        val strictConfig = pausedConfig.copy(pauseWhileCharging = false)
        val outStrict = engine.evaluate(listOf(heavy), chargingBattery, strictConfig, shizukuReady = true, nowMs = 120_000L)
        assertFalse(outStrict.isPausedByCharging)
        assertEquals(1, outStrict.newlyLocked.size)
        assertEquals(listOf("com.heavy.bg"), executor.lockedPackages)
    }

    @Test
    fun `manual unlock grants 60 minute grace cooldown before auto locking resumes`() = runTest {
        val (engine, executor, _) = buildFixture()
        val heavy = app("com.heavy.video", "HeavyVideo", wakeLock = true)
        val config = AutoDrainGuardConfig(enabled = true, drainScoreThreshold = 55, requiredStrikes = 1)

        var now = 2_000_000L
        engine.markUserUnlocked("com.heavy.video", nowMs = now)

        // 30 minutes later -> still protected by 60-minute manual-unlock cooldown
        now += 30 * 60_000L
        val duringCooldown = engine.evaluate(listOf(heavy), dischargingBattery, config, shizukuReady = true, nowMs = now)
        assertTrue(duringCooldown.newlyLocked.isEmpty())
        assertTrue(duringCooldown.watchingApps.isEmpty())
        assertTrue(executor.lockedPackages.isEmpty())

        // 61 minutes after unlock -> cooldown expired, auto-locks again
        now += 31 * 60_000L
        val afterCooldown = engine.evaluate(listOf(heavy), dischargingBattery, config, shizukuReady = true, nowMs = now)
        assertEquals(1, afterCooldown.newlyLocked.size)
        assertEquals(listOf("com.heavy.video"), executor.lockedPackages)
    }

    @Test
    fun `stale strikes decay after 45 minutes and clearHistory empties recent records`() = runTest {
        val (engine, _, _) = buildFixture()
        val heavy = app("com.periodic.ad", "AdSDKApp", wakeLock = true)
        val config = AutoDrainGuardConfig(enabled = true, drainScoreThreshold = 55, requiredStrikes = 2)

        var now = 5_000_000L
        val out1 = engine.evaluate(listOf(heavy), dischargingBattery, config, shizukuReady = true, nowMs = now)
        assertEquals(1, out1.watchingApps.first().consecutiveStrikes)

        // 50 minutes later (> 45 min decay window) -> resets to Strike 1/2 instead of locking
        now += 50 * 60_000L
        val outDecayed = engine.evaluate(listOf(heavy), dischargingBattery, config, shizukuReady = true, nowMs = now)
        assertTrue(outDecayed.newlyLocked.isEmpty())
        assertEquals(1, outDecayed.watchingApps.first().consecutiveStrikes)

        // 15 seconds later -> Strike 2/2 -> locks, then clearHistory clears list
        now += 15_000L
        val outLocked = engine.evaluate(listOf(heavy), dischargingBattery, config, shizukuReady = true, nowMs = now)
        assertEquals(1, outLocked.newlyLocked.size)
        assertEquals(1, engine.state.value.recentAutoLocks.size)

        engine.clearHistory()
        assertTrue(engine.state.value.recentAutoLocks.isEmpty())
        assertEquals(1, engine.state.value.totalAutoLockedCount)
    }
}
