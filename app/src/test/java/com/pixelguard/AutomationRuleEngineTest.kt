package com.pixelguard

import com.pixelguard.core.domain.AutomationRuleEngine
import com.pixelguard.core.domain.BackgroundPolicyEngine
import com.pixelguard.core.domain.SafetyWhitelistGuard
import com.pixelguard.core.domain.SmartKillEngine
import com.pixelguard.core.model.BatteryTelemetry
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.ProcessState
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.core.model.ThermalSeverity
import com.pixelguard.core.model.WhitelistLevel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationRuleEngineTest {

    @Test
    fun overnightTimeWindowHandlesMidnightWrapCorrectly() {
        // 23:30..07:00
        assertTrue(AutomationRuleEngine.isWithinTimeWindow(23 * 60 + 30, 23, 30, 7, 0))
        assertTrue(AutomationRuleEngine.isWithinTimeWindow(2 * 60 + 15, 23, 30, 7, 0))
        assertFalse(AutomationRuleEngine.isWithinTimeWindow(7 * 60, 23, 30, 7, 0))
        assertFalse(AutomationRuleEngine.isWithinTimeWindow(14 * 60, 23, 30, 7, 0))
    }

    @Test
    fun lowBatteryTriggersAndRestoresLinkageOnExit() = runTest {
        val fake = FakePrivilegedExecutor().apply { peakRefreshRateHz = 120f }
        val dao = InMemoryAppPolicyDao()
        val guard = SafetyWhitelistGuard("com.pixelguard")
        val killEngine = SmartKillEngine(fake, guard)
        val policyEngine = BackgroundPolicyEngine(fake, dao, guard)
        val autoEngine = AutomationRuleEngine(killEngine, policyEngine, fake)

        val rules = AutomationRuleEngine.defaultRules().map {
            if (it.id == "rule_low_battery") it.copy(lock60HzRefreshRate = true) else it
        }
        val apps = listOf(
            ManagedAppInfo("com.instagram.android", "Instagram", "社群", false, ProcessState.RUNNING_BACKGROUND, false, true, 50, false, false, StandbyBucket.ACTIVE, WhitelistLevel.NONE)
        )

        var savedHz: Float? = null
        val lowBatTelemetry = BatteryTelemetry(levelPercent = 18, isCharging = false, temperatureC = 33f)

        val enterOutcome = autoEngine.evaluateAndApply(
            rules = rules,
            telemetry = lowBatTelemetry,
            apps = apps,
            currentMinuteOfDay = 15 * 60,
            nowMs = 1_000_000L,
            allowSystemPowerSaverLinkage = true,
            allow60HzLinkage = true,
            savedRefreshRateHz = savedHz,
            onSaveOriginalRefreshRate = { savedHz = it }
        )

        assertTrue(enterOutcome.triggeredRules.any { it.id == "rule_low_battery" })
        assertEquals(true, fake.lowPowerEnabled)
        assertEquals(60f, fake.peakRefreshRateHz)
        assertEquals(120f, savedHz)
        assertEquals(StandbyBucket.RESTRICTED, fake.buckets["com.instagram.android"])

        // Now user plugs in charger -> low battery rule deactivates and restores 120Hz & turns off low_power
        val updatedRules = rules.map { r ->
            enterOutcome.triggeredRules.firstOrNull { it.id == r.id } ?: r
        }
        val chargingTelemetry = BatteryTelemetry(levelPercent = 19, isCharging = true, temperatureC = 35f)
        val exitOutcome = autoEngine.evaluateAndApply(
            rules = updatedRules,
            telemetry = chargingTelemetry,
            apps = apps,
            currentMinuteOfDay = 15 * 60 + 5,
            nowMs = 1_300_000L,
            allowSystemPowerSaverLinkage = true,
            allow60HzLinkage = true,
            savedRefreshRateHz = savedHz
        )

        assertTrue(exitOutcome.deactivatedRules.any { it.id == "rule_low_battery" })
        assertEquals(false, fake.lowPowerEnabled)
        assertEquals(120f, fake.peakRefreshRateHz)
        assertEquals("充電放行模式", exitOutcome.activeProfileName)
    }

    @Test
    fun tensorThermalRuleTriggersOnHighTempOrModerateThermalStatus() = runTest {
        val fake = FakePrivilegedExecutor()
        val dao = InMemoryAppPolicyDao()
        val guard = SafetyWhitelistGuard("com.pixelguard")
        val autoEngine = AutomationRuleEngine(
            SmartKillEngine(fake, guard),
            BackgroundPolicyEngine(fake, dao, guard),
            fake
        )
        val thermalRule = AutomationRuleEngine.defaultRules().first { it.id == "rule_tensor_thermal" }

        assertTrue(
            autoEngine.isConditionMet(
                thermalRule,
                BatteryTelemetry(temperatureC = 39.5f, thermalSeverity = ThermalSeverity.NONE),
                12 * 60
            )
        )
        assertTrue(
            autoEngine.isConditionMet(
                thermalRule,
                BatteryTelemetry(temperatureC = 37.5f, thermalSeverity = ThermalSeverity.MODERATE),
                12 * 60
            )
        )
        assertFalse(
            autoEngine.isConditionMet(
                thermalRule,
                BatteryTelemetry(temperatureC = 35.0f, thermalSeverity = ThermalSeverity.NONE),
                12 * 60
            )
        )
    }
}
