package com.pixelguard

import com.pixelguard.core.data.DeviceTelemetrySource
import com.pixelguard.core.domain.MemoryCleanerEngine
import com.pixelguard.core.domain.SafetyWhitelistGuard
import com.pixelguard.core.domain.SmartKillEngine
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.MemoryCleanMode
import com.pixelguard.core.model.MemoryTelemetry
import com.pixelguard.core.model.ProcessState
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.core.model.WhitelistLevel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryCleanerEngineTest {

    private fun sampleApps(): List<ManagedAppInfo> = listOf(
        ManagedAppInfo("com.instagram.android", "Instagram", "社群", false, ProcessState.RUNNING_BACKGROUND, false, false, 15, false, false, StandbyBucket.ACTIVE, WhitelistLevel.NONE),
        ManagedAppInfo("com.google.android.apps.maps", "Google 地圖", "導航", false, ProcessState.CACHED_FROZEN, true, false, 2, false, false, StandbyBucket.FREQUENT, WhitelistLevel.NONE),
        ManagedAppInfo("jp.naver.line.android", "LINE", "通訊", false, ProcessState.RUNNING_BACKGROUND, false, false, 10, false, false, StandbyBucket.ACTIVE, WhitelistLevel.L1_RECOMMENDED),
        ManagedAppInfo("com.shopee.tw", "蝦皮購物", "電商/外送", false, ProcessState.RUNNING_BACKGROUND, false, false, 25, false, false, StandbyBucket.WORKING_SET, WhitelistLevel.NONE)
    )

    @Test
    fun standardCleanTrimsNonProtectedRunsKillAllAndReportsReclaimedMb() = runTest {
        val fake = FakePrivilegedExecutor().apply {
            topResumedPkg = "com.shopee.tw"
        }
        val guard = SafetyWhitelistGuard("com.pixelguard")
        val cleaner = MemoryCleanerEngine(
            executor = fake,
            smartKillEngine = SmartKillEngine(fake, guard),
            safetyGuard = guard,
            settleDelayMs = 0L
        )

        var reads = 0
        val report = cleaner.cleanMemory(sampleApps(), MemoryCleanMode.STANDARD) {
            reads++
            if (reads == 1) {
                MemoryTelemetry(totalRamMb = 12288, availableRamMb = 4100)
            } else {
                MemoryTelemetry(totalRamMb = 12288, availableRamMb = 4850)
            }
        }

        assertEquals(750L, report.reclaimedMb)
        assertEquals(2, report.trimmedCount) // Instagram + Maps (LINE is L1, Shopee is foreground)
        assertEquals(0, report.forceStoppedCount)
        assertTrue(report.killedBackgroundCache)
        assertEquals(1, fake.killAllCount)
        assertTrue(fake.stoppedPackages.isEmpty())
        assertFalse(fake.trimmedPackages.any { it.first == "jp.naver.line.android" })
        assertFalse(fake.trimmedPackages.any { it.first == "com.shopee.tw" })
    }

    @Test
    fun deepCleanForceStopsNonProtectedAppsAndRunsKillAll() = runTest {
        val fake = FakePrivilegedExecutor()
        val guard = SafetyWhitelistGuard("com.pixelguard")
        val cleaner = MemoryCleanerEngine(
            executor = fake,
            smartKillEngine = SmartKillEngine(fake, guard),
            safetyGuard = guard,
            settleDelayMs = 0L
        )

        var reads = 0
        val report = cleaner.cleanMemory(sampleApps(), MemoryCleanMode.DEEP) {
            reads++
            if (reads == 1) {
                MemoryTelemetry(totalRamMb = 12288, availableRamMb = 3500)
            } else {
                MemoryTelemetry(totalRamMb = 12288, availableRamMb = 5100)
            }
        }

        assertEquals(1600L, report.reclaimedMb)
        assertEquals(3, report.forceStoppedCount) // IG, Maps, Shopee; LINE spared
        assertTrue(report.killedBackgroundCache)
        assertFalse(fake.stoppedPackages.contains("jp.naver.line.android"))
    }

    @Test
    fun procMemInfoParserExtractsRamCachedAndZramSwapKb() {
        val sample = """
            MemTotal:       11842560 kB
            MemFree:          452100 kB
            MemAvailable:    4812800 kB
            Cached:          3072000 kB
            SwapTotal:       4194304 kB
            SwapFree:        2097152 kB
        """.trimIndent()

        val parsed = DeviceTelemetrySource.parseProcMemInfoKb(sample)
        assertEquals(11842560L, parsed["MemTotal"])
        assertEquals(4812800L, parsed["MemAvailable"])
        assertEquals(3072000L, parsed["Cached"])
        assertEquals(4194304L, parsed["SwapTotal"])
        assertEquals(2097152L, parsed["SwapFree"])
    }
}
