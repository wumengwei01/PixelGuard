package com.pixelguard

import com.pixelguard.core.model.BatteryTelemetry
import com.pixelguard.core.model.PowerAnalyticsSummary
import com.pixelguard.core.model.PowerSamplePoint
import com.pixelguard.core.system.StabilityGrade
import com.pixelguard.core.system.StabilityTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StabilityAndPowerAnalyticsTest {

    @Test
    fun `stability tracker computes ipc success rate latency and grades accurately`() {
        var now = 1_000_000L
        val tracker = StabilityTracker(prefs = null, clockMs = { now })

        // Fresh state is EXCELLENT
        assertEquals(StabilityGrade.EXCELLENT, tracker.snapshot.value.grade)
        assertEquals(100, tracker.snapshot.value.ipcSuccessRatePercent)

        // Successful IPC calls track avg and max latency
        tracker.recordIpcCall(success = true, latencyMs = 20L)
        tracker.recordIpcCall(success = true, latencyMs = 60L)
        tracker.recordIpcCall(success = true, latencyMs = 40L)

        var snap = tracker.snapshot.value
        assertEquals(3, snap.totalIpcCalls)
        assertEquals(100, snap.ipcSuccessRatePercent)
        assertEquals(40L, snap.avgIpcLatencyMs)
        assertEquals(60L, snap.maxIpcLatencyMs)
        assertEquals(StabilityGrade.EXCELLENT, snap.grade)

        // Single disconnect + reconnect degrades EXCELLENT -> GOOD
        now += 60_000L
        tracker.recordShizukuDisconnect("Binder died")
        tracker.recordShizukuReconnect()
        snap = tracker.snapshot.value
        assertEquals(1, snap.shizukuDisconnectCount)
        assertEquals(1, snap.shizukuReconnectCount)
        assertEquals("Shizuku Binder", snap.lastErrorSource)
        assertEquals("Binder died", snap.lastErrorMessage)
        assertEquals(StabilityGrade.GOOD, snap.grade)

        // Two timeouts degrade to DEGRADED
        tracker.recordIpcCall(success = false, latencyMs = 5000L, timedOut = true, errorMessage = "Timed out #1")
        tracker.recordIpcCall(success = false, latencyMs = 5000L, timedOut = true, errorMessage = "Timed out #2")
        snap = tracker.snapshot.value
        assertEquals(2, snap.ipcTimeoutCount)
        assertEquals(60, snap.ipcSuccessRatePercent) // 3 / 5 = 60%
        assertEquals(5000L, snap.maxIpcLatencyMs)
        assertEquals(StabilityGrade.DEGRADED, snap.grade)
    }

    @Test
    fun `stability tracker captures uncaught crash formats report and resets cleanly`() {
        var now = 10_000_000L
        val tracker = StabilityTracker(prefs = null, clockMs = { now })

        // Record scan health counters
        tracker.recordScanResult(success = true)
        tracker.recordScanResult(success = true, skippedBusy = true)
        tracker.recordScanResult(success = false, errorMessage = "dumpsys error")

        // Advance clock by 2h 15m and simulate uncaught crash
        now += (2 * 60 + 15) * 60_000L
        tracker.recordUncaughtCrash("main", IllegalStateException("Test crash boom"))

        val snap = tracker.snapshot.value
        assertEquals(1, snap.scanSuccessCount)
        assertEquals(1, snap.scanSkippedBusyCount)
        assertEquals(1, snap.scanErrorCount)
        assertEquals(1, snap.persistedCrashCount)
        assertEquals(now, snap.lastCrashTimestampMs)
        assertTrue(snap.lastCrashSummary.contains("IllegalStateException"))
        assertTrue(snap.lastCrashSummary.contains("Test crash boom"))
        assertTrue(snap.lastCrashSummary.contains("[main]"))
        assertEquals(StabilityGrade.DEGRADED, snap.grade)
        assertEquals("2h 15m", snap.formatUptime(now))

        val report = snap.buildDiagnosticReport(
            deviceModel = "POCO F7 Pro",
            osLabel = "HyperOS 3.0",
            androidLabel = "Android 15 (API 35)",
            appVersion = "1.2.0"
        )
        assertTrue(report.contains("PixelGuard Stability Report"))
        assertTrue(report.contains("POCO F7 Pro"))
        assertTrue(report.contains("DEGRADED"))
        assertTrue(report.contains("Test crash boom"))

        // Reset restores clean EXCELLENT baseline
        now += 5_000L
        tracker.resetStats()
        val resetSnap = tracker.snapshot.value
        assertEquals(0, resetSnap.totalIpcCalls)
        assertEquals(0, resetSnap.persistedCrashCount)
        assertEquals(0L, resetSnap.avgIpcLatencyMs)
        assertEquals(0L, resetSnap.maxIpcLatencyMs)
        assertEquals(now, resetSnap.sessionStartedAtMs)
        assertEquals("", resetSnap.lastCrashSummary)
        assertEquals(StabilityGrade.EXCELLENT, resetSnap.grade)
    }

    @Test
    fun `power analytics computes runtime hours drain rate remaining estimate and 48h min max`() {
        val baseTime = 1_700_000_000_000L
        val sessionStartMs = baseTime
        val nowMs = baseTime + (4 * 60 + 30) * 60_000L // 4.5 hours elapsed

        val history = listOf(
            PowerSamplePoint(
                timestampMs = baseTime + 10 * 60_000L,
                dischargeMa = 0, // charging or idle sample should be ignored in non-zero discharge stats
                temperatureC = 29.5f,
                activeBgCount = 3,
                batteryLevel = 90,
                voltageMv = 4280,
                topDrainerPkg = "",
                topDrainerName = "",
                topDrainerScore = 0
            ),
            PowerSamplePoint(
                timestampMs = baseTime + 90 * 60_000L,
                dischargeMa = 320,
                temperatureC = 34.0f,
                activeBgCount = 6,
                batteryLevel = 76,
                voltageMv = 4080,
                topDrainerPkg = "com.social.heavy",
                topDrainerName = "SocialApp",
                topDrainerScore = 62
            ),
            PowerSamplePoint(
                timestampMs = baseTime + 180 * 60_000L,
                dischargeMa = 680,
                temperatureC = 41.2f,
                activeBgCount = 11,
                batteryLevel = 58,
                voltageMv = 3860,
                topDrainerPkg = "com.social.heavy",
                topDrainerName = "SocialApp",
                topDrainerScore = 88
            ),
            PowerSamplePoint(
                timestampMs = nowMs,
                dischargeMa = 200,
                temperatureC = 33.0f,
                activeBgCount = 5,
                batteryLevel = 45,
                voltageMv = 3780,
                topDrainerPkg = "com.shop.tracker",
                topDrainerName = "ShopApp",
                topDrainerScore = 44
            )
        )

        val currentBattery = BatteryTelemetry(
            levelPercent = 45,
            isCharging = false,
            currentNowMa = -200,
            voltageMv = 3780,
            temperatureC = 33.0f,
            timestampMs = nowMs
        )

        val summary = PowerAnalyticsSummary.compute(
            history = history,
            currentBattery = currentBattery,
            sessionStartMs = sessionStartMs,
            sessionStartLevel = 90,
            lastDischargeDurationMs = 6 * 3_600_000L,
            nowMs = nowMs
        )

        assertEquals(4, summary.sampleCount)
        assertEquals(false, summary.isCharging)
        assertEquals(4L * 3_600_000L + 30L * 60_000L, summary.sessionElapsedMs)
        assertEquals(45, summary.consumedPercent) // 90 - 45
        assertEquals(10.0f, summary.drainRatePercentPerHour!!, 0.05f) // 45% / 4.5h = 10%/h
        assertEquals(4.5f, summary.estimatedRemainingHours!!, 0.05f) // 45% / 10%/h = 4.5h

        assertEquals(680, summary.maxDischargeMa)
        assertEquals(200, summary.minDischargeMa)
        assertEquals(400, summary.avgDischargeMa) // (320 + 680 + 200) / 3 = 400
        assertEquals(41.2f, summary.maxTempC, 0.01f)
        assertEquals(29.5f, summary.minTempC, 0.01f)
        assertEquals(4280, summary.maxVoltageMv)
        assertEquals(3780, summary.minVoltageMv)
        assertEquals(90, summary.maxBatteryLevel)
        assertEquals(45, summary.minBatteryLevel)
        assertEquals(11, summary.maxActiveBgCount)

        assertEquals(2, summary.historicalDrainerCounts["com.social.heavy"])
        assertEquals(1, summary.historicalDrainerCounts["com.shop.tracker"])
        assertNull(summary.historicalDrainerCounts[""])
    }

    @Test
    fun `power analytics normalizes dual cell 2s voltages and handles charging or empty history`() {
        val nowMs = 1_700_050_000_000L
        val dualCellHistory = listOf(
            PowerSamplePoint(
                timestampMs = nowMs - 30 * 60_000L,
                dischargeMa = 450,
                temperatureC = 36.5f,
                activeBgCount = 4,
                batteryLevel = 80,
                voltageMv = 8400 // 2S pack -> 4200 mV per cell
            ),
            PowerSamplePoint(
                timestampMs = nowMs,
                dischargeMa = 0,
                temperatureC = 38.0f,
                activeBgCount = 2,
                batteryLevel = 88,
                voltageMv = 7800 // 2S pack -> 3900 mV per cell
            )
        )

        val chargingBattery = BatteryTelemetry(
            levelPercent = 88,
            isCharging = true,
            currentNowMa = 2400,
            voltageMv = 8500,
            temperatureC = 38.0f,
            timestampMs = nowMs
        )

        val chargingSummary = PowerAnalyticsSummary.compute(
            history = dualCellHistory,
            currentBattery = chargingBattery,
            sessionStartMs = nowMs - 15 * 60_000L,
            sessionStartLevel = 75,
            lastDischargeDurationMs = 9 * 3_600_000L,
            nowMs = nowMs
        )

        assertEquals(true, chargingSummary.isCharging)
        assertEquals(0, chargingSummary.consumedPercent)
        assertNull(chargingSummary.drainRatePercentPerHour)
        assertNull(chargingSummary.estimatedRemainingHours)
        assertEquals(9 * 3_600_000L, chargingSummary.lastDischargeDurationMs)
        assertEquals(4200, chargingSummary.maxVoltageMv)
        assertEquals(3900, chargingSummary.minVoltageMv)

        // Empty history safely falls back to current battery telemetry
        val emptySummary = PowerAnalyticsSummary.compute(
            history = emptyList(),
            currentBattery = BatteryTelemetry(
                levelPercent = 64,
                isCharging = false,
                currentNowMa = -310,
                voltageMv = 3950,
                temperatureC = 31.5f,
                timestampMs = nowMs
            ),
            sessionStartMs = nowMs - 2 * 60_000L, // < 5 min -> no drain estimate yet
            sessionStartLevel = 65,
            lastDischargeDurationMs = 0L,
            nowMs = nowMs
        )
        assertEquals(0, emptySummary.sampleCount)
        assertNull(emptySummary.drainRatePercentPerHour)
        assertEquals(310, emptySummary.maxDischargeMa)
        assertEquals(310, emptySummary.minDischargeMa)
        assertEquals(3950, emptySummary.maxVoltageMv)
        assertEquals(64, emptySummary.minBatteryLevel)
    }
}
