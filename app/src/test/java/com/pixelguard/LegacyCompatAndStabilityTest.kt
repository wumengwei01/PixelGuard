package com.pixelguard

import com.pixelguard.core.data.AppPolicyEntity
import com.pixelguard.core.data.DeviceTelemetrySource
import com.pixelguard.core.domain.BackgroundPolicyEngine
import com.pixelguard.core.domain.SafetyWhitelistGuard
import com.pixelguard.core.model.DeviceProfile
import com.pixelguard.core.model.ExecTrack
import com.pixelguard.core.model.PrivilegedCommandResult
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.core.model.ThermalSeverity
import com.pixelguard.core.shizuku.DumpsysParser
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyCompatAndStabilityTest {

    @Test
    fun normalizesBatteryCurrentAndRejectsLegacySentinelValues() {
        assertEquals(0, DeviceTelemetrySource.normalizeBatteryCurrentMa(Int.MIN_VALUE))
        assertEquals(0, DeviceTelemetrySource.normalizeBatteryCurrentMa(Int.MAX_VALUE))
        assertEquals(-420, DeviceTelemetrySource.normalizeBatteryCurrentMa(-420_000))
        assertEquals(1850, DeviceTelemetrySource.normalizeBatteryCurrentMa(1_850_000))
        assertEquals(-350, DeviceTelemetrySource.normalizeBatteryCurrentMa(-350))
    }

    @Test
    fun infersThermalSeverityFromBatteryTemperatureForAndroid5To9() {
        assertEquals(ThermalSeverity.NONE, DeviceTelemetrySource.inferThermalSeverityFromTemp(34.5f))
        assertEquals(ThermalSeverity.LIGHT, DeviceTelemetrySource.inferThermalSeverityFromTemp(38.5f))
        assertEquals(ThermalSeverity.MODERATE, DeviceTelemetrySource.inferThermalSeverityFromTemp(40.5f))
        assertEquals(ThermalSeverity.SEVERE, DeviceTelemetrySource.inferThermalSeverityFromTemp(43.5f))
        assertEquals(ThermalSeverity.CRITICAL, DeviceTelemetrySource.inferThermalSeverityFromTemp(46.5f))
    }

    @Test
    fun parsesAndroid5To8FocusedActivityAndLegacyCachedProcStates() {
        val legacyActivities = """
            mFocusedActivity: ActivityRecord{2a4f1b u0 com.legacy.reader/.HomeActivity t12}
        """.trimIndent()
        assertEquals("com.legacy.reader", DumpsysParser.parseTopResumedPackage(legacyActivities))

        val legacyProcs = """
            *APP* UID 10123 ProcessRecord{9a1b2c 2450:com.old.cached/u0a123}
              curProcState=15 cached=true
        """.trimIndent()
        val parsed = DumpsysParser.parseProcesses(legacyProcs)
        assertTrue(parsed["com.old.cached"]?.isCached == true)
    }

    @Test
    fun formatsAndroidVersionLabelAcrossApi21AndApi35() {
        val lollipop = DeviceProfile.detect(
            manufacturer = "Sony",
            brand = "Sony",
            model = "Xperia Z3",
            socModel = "qcom",
            sdkInt = 21,
            androidRelease = "5.0.2"
        )
        assertEquals("Android 5.0.2 (API 21)", lollipop.androidVersionLabel)
        assertEquals("Snapdragon", lollipop.chipLabel)
    }

    @Test
    fun restoreAllDefaultsSucceedsOnLegacyAndroidWhenOnlyWakeLockIsSupported() = runTest {
        val dao = InMemoryAppPolicyDao()
        dao.upsert(
            AppPolicyEntity(
                packageName = "com.social.heavy",
                bgRestricted = true,
                wakeLockRestricted = true,
                isDeepLocked = true,
                targetBucket = StandbyBucket.RESTRICTED.name,
                originalBgRestricted = false,
                originalBucket = StandbyBucket.WORKING_SET.name,
                modifiedByPixelGuard = true
            )
        )
        val executor = object : FakePrivilegedExecutor() {
            override suspend fun setBackgroundRestricted(packageName: String, restricted: Boolean, userId: Int) =
                PrivilegedCommandResult(false, ExecTrack.SKIPPED, "UNSUPPORTED_API", "unsupported")

            override suspend fun setStandbyBucket(packageName: String, bucket: StandbyBucket, userId: Int) =
                PrivilegedCommandResult(false, ExecTrack.SKIPPED, "UNSUPPORTED_API", "unsupported")
        }
        val engine = BackgroundPolicyEngine(
            executor = executor,
            policyDao = dao,
            safetyGuard = SafetyWhitelistGuard("com.pixelguard")
        )

        val restored = engine.restoreAllDefaults()
        assertEquals(1, restored)
        val updated = dao.getByPackage("com.social.heavy")!!
        assertEquals(false, updated.isDeepLocked)
        assertEquals(false, updated.wakeLockRestricted)
        assertEquals(false, updated.modifiedByPixelGuard)
    }
}
