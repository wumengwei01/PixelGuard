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
import com.pixelguard.core.model.WhitelistLevel
import com.pixelguard.core.ota.OtaUpdateManager
import com.pixelguard.core.shizuku.DumpsysParser
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun otaZipHeaderGuardAcceptsApkMagicAndRejectsCaptivePortalHtml() {
        assertTrue(OtaUpdateManager.hasValidApkZipHeader(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)))
        assertFalse(OtaUpdateManager.hasValidApkZipHeader("<!DOCTYPE html>".toByteArray()))
        assertFalse(OtaUpdateManager.hasValidApkZipHeader(byteArrayOf(0x50, 0x4B, 0x03)))
        assertFalse(OtaUpdateManager.hasValidApkZipHeader(ByteArray(0)))
    }

    @Test
    fun otaUrlGuardAllowsOnlyHttpAndHttpsSchemes() {
        assertTrue(OtaUpdateManager.isAllowedHttpUrl("https://raw.githubusercontent.com/wumengwei01/PixelGuard/ota/latest.json"))
        assertTrue(OtaUpdateManager.isAllowedHttpUrl("  HTTP://example.com/update.apk  "))
        assertFalse(OtaUpdateManager.isAllowedHttpUrl("file:///etc/passwd"))
        assertFalse(OtaUpdateManager.isAllowedHttpUrl("javascript:alert(1)"))
        assertFalse(OtaUpdateManager.isAllowedHttpUrl("content://com.pixelguard.fileprovider/ota/a.apk"))
        assertFalse(OtaUpdateManager.isAllowedHttpUrl(""))
    }

    @Test
    fun systemPackageInstallersRemainHardLockedInL0Whitelist() {
        val guard = SafetyWhitelistGuard("com.pixelguard")
        val installers = listOf(
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.miui.packageinstaller",
            "com.samsung.android.packageinstaller"
        )
        for (pkg in installers) {
            assertTrue("Expected $pkg to be L0 system locked", guard.isSystemLocked(pkg))
            assertEquals(
                WhitelistLevel.L0_SYSTEM_LOCKED,
                guard.resolveWhitelistLevel(pkg, userOverride = "UNPROTECTED")
            )
            assertFalse(guard.canForceStop(pkg, WhitelistLevel.NONE, topForegroundPackage = null))
        }
    }

    @Test
    fun resolveIsChargingRejectsStickyFullStatusWhenCableUnplugged() {
        // Android BatteryManager constants: CHARGING=2, DISCHARGING=3, NOT_CHARGING=4, FULL=5
        // Unplugged at 100% with sticky BATTERY_STATUS_FULL -> must be false!
        assertFalse(DeviceTelemetrySource.resolveIsCharging(status = 5, plugged = 0))
        // Unplugged discharging -> false
        assertFalse(DeviceTelemetrySource.resolveIsCharging(status = 3, plugged = 0))
        // Explicitly discharging even if plugged bit lags -> false
        assertFalse(DeviceTelemetrySource.resolveIsCharging(status = 3, plugged = 1))
        // Plugged AC + charging -> true
        assertTrue(DeviceTelemetrySource.resolveIsCharging(status = 2, plugged = 1))
        // Plugged AC + full 100% -> true
        assertTrue(DeviceTelemetrySource.resolveIsCharging(status = 5, plugged = 1))
        // Plugged AC + Pixel 80% charging limit bypass (NOT_CHARGING) -> true
        assertTrue(DeviceTelemetrySource.resolveIsCharging(status = 4, plugged = 1))
        // Legacy fallback when EXTRA_PLUGGED is absent (-1)
        assertTrue(DeviceTelemetrySource.resolveIsCharging(status = 5, plugged = -1))
        assertFalse(DeviceTelemetrySource.resolveIsCharging(status = 3, plugged = -1))
    }
}
