package com.pixelguard

import com.pixelguard.core.data.DeviceTelemetrySource
import com.pixelguard.core.domain.SafetyWhitelistGuard
import com.pixelguard.core.domain.SmartKillEngine
import com.pixelguard.core.domain.VoltageGuardConfig
import com.pixelguard.core.domain.VoltageGuardEngine
import com.pixelguard.core.model.BatteryHealthState
import com.pixelguard.core.model.BatteryTelemetry
import com.pixelguard.core.model.DeviceProfile
import com.pixelguard.core.model.HyperOsPowerMode
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.OemFamily
import com.pixelguard.core.model.ProcessState
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.core.model.VoltageZone
import com.pixelguard.core.model.WhitelistLevel
import com.pixelguard.core.shizuku.DumpsysParser
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HyperOsVoltageGuardTest {

    @Test
    fun detectsHyperOs3AndHyperOs4VersionsOnXiaomiAndPocoDevices() {
        val pocoOs3 = DeviceProfile.detect(
            manufacturer = "Xiaomi",
            brand = "POCO",
            model = "POCO F7 Pro",
            socModel = "SM8650-AB",
            sdkInt = 36,
            androidRelease = "16",
            hyperOsVersionName = "OS3.0",
            hyperOsVersionCode = "3",
            hyperOsIncremental = "OS3.0.4.0.WOKMIXM"
        )
        assertEquals(OemFamily.XIAOMI_HYPEROS, pocoOs3.oemFamily)
        assertEquals(3, pocoOs3.hyperOsMajorVersion)
        assertTrue(pocoOs3.isHyperOs3Or4)
        assertEquals("HyperOS 3 (OS3.0)", pocoOs3.osDisplayLabel)

        val xiaomiOs4 = DeviceProfile.detect(
            manufacturer = "Xiaomi",
            brand = "Xiaomi",
            model = "Xiaomi 17 Pro",
            socModel = "SM8850",
            sdkInt = 37,
            androidRelease = "17",
            hyperOsVersionName = "",
            hyperOsVersionCode = "",
            hyperOsIncremental = "OS4.0.8.0.XBLCNXM"
        )
        assertEquals(4, xiaomiOs4.hyperOsMajorVersion)
        assertTrue(xiaomiOs4.isHyperOs3Or4)
        assertEquals("HyperOS 4 (OS4)", xiaomiOs4.osDisplayLabel)
    }

    @Test
    fun normalizesSingleAndDualCellVoltagesAndGradesStressZones() {
        assertEquals(4245, DeviceTelemetrySource.normalizeBatteryVoltageMv(4245))
        assertEquals(4250, DeviceTelemetrySource.normalizeBatteryVoltageMv(4_250_000))
        assertEquals(4000, DeviceTelemetrySource.normalizeBatteryVoltageMv(4))
        assertEquals(3900, DeviceTelemetrySource.normalizeBatteryVoltageMv(0))

        // Dual-cell 120W Xiaomi pack (8420 mV total -> 4210 mV per cell -> HIGH_CHARGE)
        val dualCell = BatteryTelemetry(voltageMv = 8420)
        assertTrue(dualCell.isDualCellPack)
        assertEquals(4210, dualCell.perCellVoltageMv)
        assertEquals(VoltageZone.HIGH_CHARGE, dualCell.voltageZone)

        // Single-cell high stress (4340 mV -> STRESS_HIGH)
        assertEquals(VoltageZone.STRESS_HIGH, BatteryTelemetry(voltageMv = 4340).voltageZone)
        // Optimal longevity band (3950 mV -> OPTIMAL)
        assertEquals(VoltageZone.OPTIMAL, BatteryTelemetry(voltageMv = 3950).voltageZone)
        // Low voltage band (3620 mV -> LOW)
        assertEquals(VoltageZone.LOW, BatteryTelemetry(voltageMv = 3620).voltageZone)
        // Hardware over-voltage health overrides normal voltage
        assertEquals(
            VoltageZone.STRESS_HIGH,
            BatteryTelemetry(voltageMv = 4050, healthState = BatteryHealthState.OVER_VOLTAGE).voltageZone
        )
    }

    @Test
    fun parsesDumpsysBatteryAndHyperOsPowerStateCorrectly() {
        val batteryDump = """
            Current Battery Service state:
              AC powered: true
              USB powered: false
              Wireless powered: false
              Max charging current: 6000000
              Max charging voltage: 11000000
              Charge counter: 5120000
              level: 82
              voltage: 4260
        """.trimIndent()

        val rawState = """
            os_name=OS4.0
            os_code=4
            os_incremental=OS4.0.8.0.XBLCNXM
            power_save_open=1
            power_perf_open=0
            low_power=1
            protect_80=1
            smart_charge=0
        """.trimIndent()

        val parsed = DumpsysParser.parseHyperOsPowerState(rawState, batteryDump, nowMs = 1234L)
        assertEquals(4, parsed.hyperOsMajorVersion)
        assertTrue(parsed.isHyperOs3Or4)
        assertEquals(HyperOsPowerMode.POWER_SAVE, parsed.powerMode)
        assertEquals(true, parsed.native80ProtectionEnabled)
        assertEquals(false, parsed.smartChargingEnabled)
        assertEquals(11000, parsed.negotiatedChargeVoltageMv)
        assertEquals(6000, parsed.negotiatedChargeCurrentMa)
        assertEquals("11.0V · 6.0A", parsed.negotiatedInputLabel)
    }

    @Test
    fun voltageGuardNotifiesMitigatesHotDrainersAndResetsOnUnplug() = runTest {
        val fake = FakePrivilegedExecutor()
        val guard = SafetyWhitelistGuard("com.pixelguard")
        val killEngine = SmartKillEngine(fake, guard)
        val engine = VoltageGuardEngine(killEngine)

        val apps = listOf(
            // High drainScore (>= 40): running + wakelock + alarms -> should be stopped
            ManagedAppInfo(
                packageName = "com.social.heavy",
                appName = "HeavySocial",
                category = "社群",
                isSystemApp = false,
                processState = ProcessState.RUNNING_BACKGROUND,
                isFrozenByOs = false,
                hasActiveWakeLock = true,
                alarmWakeupCount = 60,
                backgroundRestricted = false,
                wakeLockRestricted = false,
                standbyBucket = StandbyBucket.ACTIVE,
                whitelistLevel = WhitelistLevel.NONE
            ),
            // Protected messaging app -> MUST NOT be stopped
            ManagedAppInfo(
                packageName = "jp.naver.line.android",
                appName = "LINE",
                category = "通訊",
                isSystemApp = false,
                processState = ProcessState.RUNNING_BACKGROUND,
                isFrozenByOs = false,
                hasActiveWakeLock = true,
                alarmWakeupCount = 80,
                backgroundRestricted = false,
                wakeLockRestricted = false,
                standbyBucket = StandbyBucket.ACTIVE,
                whitelistLevel = WhitelistLevel.L1_RECOMMENDED
            )
        )

        val cfg = VoltageGuardConfig(
            enabled = true,
            voltageAlertMv = 4250,
            thermalCapC = 39.0f,
            notifyUnplug = true,
            autoMitigateLoad = true
        )

        // 1. Safe charging (4.05V, 33C) -> no alert, no kill
        val safe = engine.evaluate(
            telemetry = BatteryTelemetry(levelPercent = 65, isCharging = true, voltageMv = 4050, temperatureC = 33.0f),
            config = cfg,
            apps = apps,
            shizukuReady = true,
            isHyperOs = true,
            nowMs = 1_000_000L
        )
        assertFalse(safe.voltageAlertActive)
        assertFalse(safe.shouldNotify)
        assertEquals(0, safe.mitigatedCount)

        // 2. Crosses 4.25V + 39.5C -> alerts once & stops heavy non-whitelisted app
        val alert1 = engine.evaluate(
            telemetry = BatteryTelemetry(levelPercent = 84, isCharging = true, voltageMv = 4270, temperatureC = 39.5f),
            config = cfg,
            apps = apps,
            shizukuReady = true,
            isHyperOs = true,
            nowMs = 2_000_000L
        )
        assertTrue(alert1.voltageAlertActive)
        assertTrue(alert1.thermalAlertActive)
        assertTrue(alert1.shouldNotify)
        assertEquals(1, alert1.mitigatedCount)
        assertEquals(listOf("com.social.heavy"), fake.stoppedPackages)

        // 3. 2 minutes later while still charging -> cooldown prevents notification spam
        val cooldown = engine.evaluate(
            telemetry = BatteryTelemetry(levelPercent = 85, isCharging = true, voltageMv = 4280, temperatureC = 39.8f),
            config = cfg,
            apps = apps,
            shizukuReady = true,
            isHyperOs = true,
            nowMs = 2_120_000L
        )
        assertTrue(cooldown.voltageAlertActive)
        assertFalse(cooldown.shouldNotify)
        assertNull(cooldown.notificationTitle)
        assertEquals(0, cooldown.mitigatedCount)

        // 4. Cable unplugged -> dismisses alert notification and resets session
        val unplugged = engine.evaluate(
            telemetry = BatteryTelemetry(levelPercent = 85, isCharging = false, voltageMv = 4200, temperatureC = 36.0f),
            config = cfg,
            apps = apps,
            shizukuReady = true,
            isHyperOs = true,
            nowMs = 2_200_000L
        )
        assertFalse(unplugged.voltageAlertActive)
        assertTrue(unplugged.shouldDismissNotification)
    }
}
