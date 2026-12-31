package com.pixelguard

import com.pixelguard.core.domain.BackgroundPolicyEngine
import com.pixelguard.core.domain.SafetyWhitelistGuard
import com.pixelguard.core.domain.SmartKillEngine
import com.pixelguard.core.model.ExecTrack
import com.pixelguard.core.model.KillMode
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.ProcessState
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.core.model.WhitelistLevel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartKillEngineTest {

    private fun sampleApps(): List<ManagedAppInfo> = listOf(
        ManagedAppInfo("com.instagram.android", "Instagram", "社群", false, ProcessState.RUNNING_BACKGROUND, false, true, 50, false, false, StandbyBucket.ACTIVE, WhitelistLevel.NONE),
        ManagedAppInfo("com.shopee.tw", "蝦皮購物", "電商/外送", false, ProcessState.RUNNING_BACKGROUND, false, false, 40, false, false, StandbyBucket.WORKING_SET, WhitelistLevel.NONE),
        ManagedAppInfo("com.google.android.apps.maps", "Google 地圖", "導航", false, ProcessState.CACHED_FROZEN, true, false, 5, false, false, StandbyBucket.FREQUENT, WhitelistLevel.NONE),
        ManagedAppInfo("jp.naver.line.android", "LINE", "通訊", false, ProcessState.RUNNING_BACKGROUND, false, false, 30, false, false, StandbyBucket.ACTIVE, WhitelistLevel.L1_RECOMMENDED),
        ManagedAppInfo("com.android.systemui", "SystemUI", "系統工具", true, ProcessState.RUNNING_BACKGROUND, false, false, 0, false, false, StandbyBucket.ACTIVE, WhitelistLevel.L0_SYSTEM_LOCKED)
    )

    @Test
    fun smartModeKillsOnlyActiveNonWhitelistedAndSparesFrozenAndForeground() = runTest {
        val fake = FakePrivilegedExecutor().apply {
            topResumedPkg = "com.shopee.tw" // currently in foreground!
            forceStopTrack = ExecTrack.SHELL_FALLBACK
        }
        val guard = SafetyWhitelistGuard("com.pixelguard")
        val engine = SmartKillEngine(fake, guard)

        val report = engine.executeKill(sampleApps(), KillMode.SMART)

        assertEquals(listOf("com.instagram.android"), report.stoppedPackages)
        assertTrue(report.lockedPackages.isEmpty())
        assertEquals(1, report.skippedFrozenCount)
        assertEquals(3, report.skippedProtectedCount) // LINE (L1), SystemUI (L0), Shopee (foreground)
        assertEquals(1, report.usedFallbackCount)
        assertFalse(fake.stoppedPackages.contains("com.google.android.apps.maps"))
        assertFalse(fake.stoppedPackages.contains("com.shopee.tw"))
        assertFalse(fake.stoppedPackages.contains("jp.naver.line.android"))
    }

    @Test
    fun deepModeStopsAndLocksNonWhitelistedAppsAndPersistsSnapshot() = runTest {
        val fake = FakePrivilegedExecutor().apply {
            buckets["com.instagram.android"] = StandbyBucket.ACTIVE
            buckets["com.shopee.tw"] = StandbyBucket.WORKING_SET
            buckets["com.google.android.apps.maps"] = StandbyBucket.FREQUENT
        }
        val dao = InMemoryAppPolicyDao()
        val guard = SafetyWhitelistGuard("com.pixelguard")
        val policyEngine = BackgroundPolicyEngine(fake, dao, guard)
        val engine = SmartKillEngine(fake, guard, policyEngine)

        val report = engine.executeKill(sampleApps(), KillMode.DEEP)

        assertEquals(3, report.stoppedPackages.size)
        assertEquals(3, report.lockedPackages.size)
        assertTrue(report.lockedPackages.contains("com.instagram.android"))
        assertTrue(report.lockedPackages.contains("com.shopee.tw"))
        assertTrue(report.lockedPackages.contains("com.google.android.apps.maps"))
        assertEquals(0, report.skippedFrozenCount)

        // All 3 are locked in executor & persisted in DAO with original snapshots
        assertEquals(StandbyBucket.RESTRICTED, fake.buckets["com.instagram.android"])
        assertEquals(true, fake.bgRestrictions["com.instagram.android"])
        assertEquals(true, fake.wakeLockRestrictions["com.instagram.android"])
        assertEquals(3, dao.getAllLocked().size)
        assertEquals(StandbyBucket.FREQUENT.name, dao.getByPackage("com.google.android.apps.maps")?.originalBucket)

        // Protected apps remain untouched
        assertFalse(fake.lockedPackages.contains("jp.naver.line.android"))
        assertFalse(fake.lockedPackages.contains("com.android.systemui"))
    }
}
