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

    @Test
    fun unpluggingExitsChargingRelaxAndReturnsImmediatelyToBalancedOrNightProfile() = runTest {
        val fake = FakePrivilegedExecutor()
        val dao = InMemoryAppPolicyDao()
        val guard = SafetyWhitelistGuard("com.pixelguard")
        val autoEngine = AutomationRuleEngine(
            SmartKillEngine(fake, guard),
            BackgroundPolicyEngine(fake, dao, guard),
            fake
        )
        var rules = AutomationRuleEngine.defaultRules()
        fun applyOutcome(
            outcome: com.pixelguard.core.domain.RuleEvaluationOutcome
        ) {
            val updates = (outcome.triggeredRules + outcome.deactivatedRules).associateBy { it.id }
            rules = rules.map { updates[it.id] ?: it }
        }

        // 1. Plug in during daytime (14:00) -> enters 充電放行模式
        val plugIn1 = autoEngine.evaluateAndApply(
            rules = rules,
            telemetry = BatteryTelemetry(levelPercent = 100, isCharging = true, temperatureC = 26f),
            apps = emptyList(),
            currentMinuteOfDay = 14 * 60,
            nowMs = 1_000_000L,
            allowSystemPowerSaverLinkage = false,
            allow60HzLinkage = false,
            savedRefreshRateHz = null
        )
        assertEquals("充電放行模式", plugIn1.activeProfileName)
        assertTrue(plugIn1.triggeredRules.any { it.id == "rule_charging_relax" && it.isActiveNow })
        applyOutcome(plugIn1)

        // 2. Unplug 1 minute later (14:01) -> must immediately jump back to 均衡省電
        val unplug1 = autoEngine.evaluateAndApply(
            rules = rules,
            telemetry = BatteryTelemetry(levelPercent = 100, isCharging = false, temperatureC = 25.1f),
            apps = emptyList(),
            currentMinuteOfDay = 14 * 60 + 1,
            nowMs = 1_060_000L,
            allowSystemPowerSaverLinkage = false,
            allow60HzLinkage = false,
            savedRefreshRateHz = null
        )
        assertEquals("均衡省電", unplug1.activeProfileName)
        assertTrue(unplug1.deactivatedRules.any { it.id == "rule_charging_relax" && !it.isActiveNow })
        applyOutcome(unplug1)

        // 3. Plug back in 1 minute later (within old 5m cooldown) -> immediately re-enters 充電放行模式
        val plugIn2 = autoEngine.evaluateAndApply(
            rules = rules,
            telemetry = BatteryTelemetry(levelPercent = 100, isCharging = true, temperatureC = 25.5f),
            apps = emptyList(),
            currentMinuteOfDay = 23 * 60 + 50,
            nowMs = 1_120_000L,
            allowSystemPowerSaverLinkage = false,
            allow60HzLinkage = false,
            savedRefreshRateHz = null
        )
        assertEquals("充電放行模式", plugIn2.activeProfileName)
        assertTrue(plugIn2.triggeredRules.any { it.id == "rule_charging_relax" && it.isActiveNow })
        applyOutcome(plugIn2)

        // 4. Unplug at 23:53 (inside 23:30..07:00 night schedule) -> exits charging and enters 夜間極致待機
        val unplugAtNight = autoEngine.evaluateAndApply(
            rules = rules,
            telemetry = BatteryTelemetry(levelPercent = 100, isCharging = false, temperatureC = 25.1f),
            apps = emptyList(),
            currentMinuteOfDay = 23 * 60 + 53,
            nowMs = 1_300_000L,
            allowSystemPowerSaverLinkage = false,
            allow60HzLinkage = false,
            savedRefreshRateHz = null
        )
        assertEquals("夜間極致待機", unplugAtNight.activeProfileName)
        assertTrue(unplugAtNight.deactivatedRules.any { it.id == "rule_charging_relax" })
        assertTrue(unplugAtNight.triggeredRules.any { it.id == "rule_night_standby" })
        applyOutcome(unplugAtNight)

        // 5. Morning 07:05 -> night schedule deactivates and activeProfileName immediately clears to 均衡省電
        val morningExit = autoEngine.evaluateAndApply(
            rules = rules,
            telemetry = BatteryTelemetry(levelPercent = 96, isCharging = false, temperatureC = 24.5f),
            apps = emptyList(),
            currentMinuteOfDay = 7 * 60 + 5,
            nowMs = 30_000_000L,
            allowSystemPowerSaverLinkage = false,
            allow60HzLinkage = false,
            savedRefreshRateHz = null
        )
        assertEquals("均衡省電", morningExit.activeProfileName)
        assertTrue(morningExit.deactivatedRules.any { it.id == "rule_night_standby" })
    }
}
