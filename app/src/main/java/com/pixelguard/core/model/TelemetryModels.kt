package com.pixelguard.core.model

enum class ThermalSeverity(val labelZh: String, val isElevated: Boolean) {
    NONE("熱狀態正常", false),
    LIGHT("微幅升溫", false),
    MODERATE("溫控警戒", true),
    SEVERE("高溫降頻", true),
    CRITICAL("過熱危急", true)
}

enum class VoltageZone(val labelZh: String, val isElevated: Boolean) {
    LOW("低壓區", false),
    OPTIMAL("最佳壽命區", false),
    HIGH_CHARGE("中高壓充電區", false),
    STRESS_HIGH("高壓老化警戒", true)
}

enum class PluggedSource(val labelZh: String) {
    UNPLUGGED("電池供電"),
    AC("AC 快充"),
    USB("USB 充電"),
    WIRELESS("無線充電"),
    DOCK("底座供電")
}

enum class BatteryHealthState(val labelZh: String, val isAlert: Boolean) {
    GOOD("健康良好", false),
    OVERHEAT("電池過熱", true),
    OVER_VOLTAGE("電池過壓", true),
    COLD("低溫保護", false),
    DEGRADED("老化警示", true),
    UNKNOWN("一般", false)
}

enum class HyperOsPowerMode(val wireValue: String, val labelZh: String) {
    POWER_SAVE("power_save", "省電模式"),
    BALANCED("balanced", "均衡模式"),
    PERFORMANCE("performance", "效能模式"),
    UNKNOWN("unknown", "未讀取")
}

data class HyperOsPowerState(
    val hyperOsVersionName: String = "",
    val hyperOsIncremental: String = "",
    val hyperOsMajorVersion: Int = 0,
    val powerMode: HyperOsPowerMode = HyperOsPowerMode.UNKNOWN,
    val native80ProtectionEnabled: Boolean? = null,
    val smartChargingEnabled: Boolean? = null,
    val negotiatedChargeVoltageMv: Int? = null,
    val negotiatedChargeCurrentMa: Int? = null,
    val settingsWriteBlocked: Boolean = false,
    val lastSyncedAtMs: Long = 0L
) {
    val isHyperOs3Or4: Boolean
        get() = hyperOsMajorVersion >= 3

    val negotiatedInputLabel: String?
        get() {
            val v = negotiatedChargeVoltageMv?.takeIf { it > 0 } ?: return null
            val a = negotiatedChargeCurrentMa?.takeIf { it > 0 }
            val vStr = java.lang.String.format(java.util.Locale.US, "%.1fV", v / 1000f)
            return if (a != null) {
                val aStr = java.lang.String.format(java.util.Locale.US, "%.1fA", a / 1000f)
                "$vStr · $aStr"
            } else {
                vStr
            }
        }
}

data class BatteryTelemetry(
    val levelPercent: Int = 100,
    val isCharging: Boolean = false,
    val currentNowMa: Int = 0,          // negative = discharging, positive = charging
    val voltageMv: Int = 3900,
    val temperatureC: Float = 32.0f,
    val thermalSeverity: ThermalSeverity = ThermalSeverity.NONE,
    val thermalHeadroom: Float? = null, // 0.0..1.0+, >= 1.0 means throttling imminent
    val isPowerSaveMode: Boolean = false,
    val pluggedSource: PluggedSource = PluggedSource.UNPLUGGED,
    val healthState: BatteryHealthState = BatteryHealthState.GOOD,
    val cycleCount: Int? = null,
    val chargeTimeRemainingMin: Long? = null,
    val timestampMs: Long = System.currentTimeMillis()
) {
    val powerWatts: Float
        get() = kotlin.math.abs(currentNowMa * voltageMv) / 1_000_000f

    /** Some 120W+ Xiaomi dual-cell (2S) devices report combined pack voltage ~7.4V-9.0V. */
    val isDualCellPack: Boolean
        get() = voltageMv >= 6000

    /** Normalized single-cell equivalent voltage in mV for uniform lithium voltage stress grading. */
    val perCellVoltageMv: Int
        get() = if (isDualCellPack) voltageMv / 2 else voltageMv

    val perCellVoltageV: Float
        get() = perCellVoltageMv / 1000f

    val voltageZone: VoltageZone
        get() = when {
            healthState == BatteryHealthState.OVER_VOLTAGE || perCellVoltageMv >= 4300 -> VoltageZone.STRESS_HIGH
            perCellVoltageMv >= 4150 -> VoltageZone.HIGH_CHARGE
            perCellVoltageMv >= 3700 -> VoltageZone.OPTIMAL
            else -> VoltageZone.LOW
        }
}

data class PackageRuntimeTelemetry(
    val packageName: String,
    val processState: ProcessState,
    val isFrozen: Boolean,
    val runningServicesCount: Int,
    val alarmWakeups: Int,
    val hasPartialWakeLock: Boolean
)

data class PowerSamplePoint(
    val timestampMs: Long,
    val dischargeMa: Int,
    val temperatureC: Float,
    val activeBgCount: Int,
    val batteryLevel: Int = 100,
    val voltageMv: Int = 3900,
    val topDrainerPkg: String = "",
    val topDrainerName: String = "",
    val topDrainerScore: Int = 0
) {
    val perCellVoltageMv: Int
        get() = if (voltageMv >= 6000) voltageMv / 2 else voltageMv
}

data class PowerAnalyticsSummary(
    val sampleCount: Int = 0,
    val isCharging: Boolean = false,
    val sessionElapsedMs: Long = 0L,
    val lastDischargeDurationMs: Long = 0L,
    val sessionStartLevel: Int = -1,
    val currentLevel: Int = 100,
    val consumedPercent: Int = 0,
    val drainRatePercentPerHour: Float? = null,
    val estimatedRemainingHours: Float? = null,
    val maxDischargeMa: Int = 0,
    val minDischargeMa: Int = 0,
    val avgDischargeMa: Int = 0,
    val maxTempC: Float = 0f,
    val minTempC: Float = 0f,
    val maxVoltageMv: Int = 0,
    val minVoltageMv: Int = 0,
    val maxBatteryLevel: Int = 0,
    val minBatteryLevel: Int = 0,
    val maxActiveBgCount: Int = 0,
    val historicalDrainerCounts: Map<String, Int> = emptyMap()
) {
    companion object {
        fun compute(
            history: List<PowerSamplePoint>,
            currentBattery: BatteryTelemetry,
            sessionStartMs: Long,
            sessionStartLevel: Int,
            lastDischargeDurationMs: Long,
            nowMs: Long = System.currentTimeMillis()
        ): PowerAnalyticsSummary {
            val effectiveStartMs = when {
                sessionStartMs > 0L -> sessionStartMs
                history.isNotEmpty() -> history.first().timestampMs
                else -> nowMs
            }
            val elapsedMs = (nowMs - effectiveStartMs).coerceAtLeast(0L)
            val startLvl = when {
                sessionStartLevel in 0..100 -> sessionStartLevel
                history.isNotEmpty() -> history.first().batteryLevel
                else -> currentBattery.levelPercent
            }
            val consumed = if (!currentBattery.isCharging) {
                (startLvl - currentBattery.levelPercent).coerceAtLeast(0)
            } else {
                0
            }
            val elapsedHours = elapsedMs / 3_600_000f
            val drainRate = if (!currentBattery.isCharging && elapsedMs >= 5 * 60_000L && consumed >= 1) {
                (consumed / elapsedHours).coerceIn(0.2f, 100f)
            } else {
                null
            }
            val remainingHours = drainRate?.let { rate ->
                if (rate > 0f) (currentBattery.levelPercent / rate).coerceIn(0.1f, 99.9f) else null
            }

            val allPoints = if (history.isEmpty()) {
                listOf(
                    PowerSamplePoint(
                        timestampMs = currentBattery.timestampMs,
                        dischargeMa = if (currentBattery.isCharging) 0 else kotlin.math.abs(currentBattery.currentNowMa),
                        temperatureC = currentBattery.temperatureC,
                        activeBgCount = 0,
                        batteryLevel = currentBattery.levelPercent,
                        voltageMv = currentBattery.voltageMv
                    )
                )
            } else {
                history
            }

            val nonZeroMa = allPoints.map { it.dischargeMa }.filter { it > 0 }
            val maxMa = nonZeroMa.maxOrNull() ?: allPoints.maxOf { it.dischargeMa }
            val minMa = nonZeroMa.minOrNull() ?: allPoints.minOf { it.dischargeMa }
            val avgMa = if (nonZeroMa.isNotEmpty()) nonZeroMa.average().toInt() else 0

            val drainerCounts = mutableMapOf<String, Int>()
            for (pt in history) {
                if (pt.topDrainerPkg.isNotBlank()) {
                    drainerCounts[pt.topDrainerPkg] = (drainerCounts[pt.topDrainerPkg] ?: 0) + 1
                }
            }

            return PowerAnalyticsSummary(
                sampleCount = history.size,
                isCharging = currentBattery.isCharging,
                sessionElapsedMs = elapsedMs,
                lastDischargeDurationMs = lastDischargeDurationMs,
                sessionStartLevel = startLvl,
                currentLevel = currentBattery.levelPercent,
                consumedPercent = consumed,
                drainRatePercentPerHour = drainRate,
                estimatedRemainingHours = remainingHours,
                maxDischargeMa = maxMa,
                minDischargeMa = minMa,
                avgDischargeMa = avgMa,
                maxTempC = allPoints.maxOf { it.temperatureC },
                minTempC = allPoints.minOf { it.temperatureC },
                maxVoltageMv = allPoints.maxOf { it.perCellVoltageMv },
                minVoltageMv = allPoints.minOf { it.perCellVoltageMv },
                maxBatteryLevel = allPoints.maxOf { it.batteryLevel },
                minBatteryLevel = allPoints.minOf { it.batteryLevel },
                maxActiveBgCount = allPoints.maxOf { it.activeBgCount },
                historicalDrainerCounts = drainerCounts
            )
        }
    }
}

enum class MemoryCleanMode(val labelZh: String) {
    STANDARD("標準釋放"),
    DEEP("深度釋放")
}

data class MemoryTelemetry(
    val totalRamMb: Long = 0L,
    val availableRamMb: Long = 0L,
    val cachedRamMb: Long = 0L,
    val swapTotalMb: Long = 0L,
    val swapUsedMb: Long = 0L,
    val isLowMemory: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
) {
    val usedRamMb: Long
        get() = (totalRamMb - availableRamMb).coerceAtLeast(0L)

    val usedPercent: Int
        get() = if (totalRamMb > 0L) ((usedRamMb * 100L) / totalRamMb).toInt().coerceIn(0, 100) else 0
}

data class MemoryCleanReport(
    val mode: MemoryCleanMode,
    val availableBeforeMb: Long,
    val availableAfterMb: Long,
    val trimmedCount: Int,
    val forceStoppedCount: Int,
    val killedBackgroundCache: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
) {
    val reclaimedMb: Long
        get() = (availableAfterMb - availableBeforeMb).coerceAtLeast(0L)
}

enum class OemFamily(val labelZh: String) {
    PIXEL("Google Pixel"),
    XIAOMI_HYPEROS("Xiaomi / POCO HyperOS"),
    SAMSUNG("Samsung One UI"),
    GENERIC("Android 通用")
}

data class DeviceProfile(
    val manufacturer: String = "",
    val brand: String = "",
    val model: String = "Android",
    val socModel: String = "",
    val oemFamily: OemFamily = OemFamily.GENERIC,
    val chipLabel: String = "SoC",
    val sdkInt: Int = 35,
    val androidRelease: String = "",
    val hyperOsVersionName: String = "",
    val hyperOsMajorVersion: Int = 0
) {
    val isHyperOsFamily: Boolean
        get() = oemFamily == OemFamily.XIAOMI_HYPEROS

    val isHyperOs3Or4: Boolean
        get() = isHyperOsFamily && hyperOsMajorVersion >= 3

    val osDisplayLabel: String
        get() = when {
            isHyperOsFamily && hyperOsMajorVersion > 0 -> {
                val ver = hyperOsVersionName.ifBlank { "OS$hyperOsMajorVersion" }
                "HyperOS $hyperOsMajorVersion ($ver)"
            }
            else -> oemFamily.labelZh
        }

    val androidVersionLabel: String
        get() = if (androidRelease.isNotBlank()) "Android $androidRelease (API $sdkInt)" else "API $sdkInt"

    companion object {
        private val HYPEROS_MAJOR_REGEX = Regex("""(?:OS|HyperOS\s*)(\d+)""", RegexOption.IGNORE_CASE)

        fun parseHyperOsMajor(
            versionName: String = "",
            versionCode: String = "",
            incremental: String = ""
        ): Int {
            versionCode.trim().toIntOrNull()?.takeIf { it in 1..20 }?.let { return it }
            for (candidate in listOf(versionName, incremental)) {
                val m = HYPEROS_MAJOR_REGEX.find(candidate.trim())
                val parsed = m?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (parsed != null && parsed in 1..20) return parsed
            }
            return 0
        }

        fun detect(
            manufacturer: String,
            brand: String,
            model: String,
            socModel: String,
            sdkInt: Int = 35,
            androidRelease: String = "",
            hyperOsVersionName: String = "",
            hyperOsVersionCode: String = "",
            hyperOsIncremental: String = ""
        ): DeviceProfile {
            val mfr = manufacturer.trim().lowercase()
            val brd = brand.trim().lowercase()
            val mdl = model.trim()
            val soc = socModel.trim()
            val socLower = soc.lowercase()

            val oem = when {
                mfr.contains("google") || brd.contains("google") || mdl.startsWith("Pixel", ignoreCase = true) ->
                    OemFamily.PIXEL
                mfr.contains("xiaomi") || brd.contains("xiaomi") ||
                    brd.contains("poco") || brd.contains("redmi") ||
                    mdl.contains("poco", ignoreCase = true) || mdl.contains("redmi", ignoreCase = true) ->
                    OemFamily.XIAOMI_HYPEROS
                mfr.contains("samsung") || brd.contains("samsung") ->
                    OemFamily.SAMSUNG
                else -> OemFamily.GENERIC
            }

            val chip = when {
                socLower.contains("tensor") || oem == OemFamily.PIXEL -> "Tensor"
                socLower.contains("sm8") || socLower.contains("sm7") || socLower.contains("sm6") ||
                    socLower.contains("snapdragon") || socLower.contains("qcom") || socLower.contains("qualcomm") ->
                    "Snapdragon"
                socLower.contains("mt6") || socLower.contains("dimensity") || socLower.contains("mediatek") ->
                    "Dimensity"
                socLower.contains("exynos") || socLower.contains("s5e") ->
                    "Exynos"
                soc.isNotBlank() -> soc
                else -> "SoC"
            }

            val hyperMajor = if (oem == OemFamily.XIAOMI_HYPEROS) {
                parseHyperOsMajor(hyperOsVersionName, hyperOsVersionCode, hyperOsIncremental)
            } else {
                0
            }

            return DeviceProfile(
                manufacturer = manufacturer.trim(),
                brand = brand.trim(),
                model = mdl.ifBlank { "Android" },
                socModel = soc,
                oemFamily = oem,
                chipLabel = chip,
                sdkInt = sdkInt,
                androidRelease = androidRelease.trim(),
                hyperOsVersionName = hyperOsVersionName.trim(),
                hyperOsMajorVersion = hyperMajor
            )
        }
    }
}
