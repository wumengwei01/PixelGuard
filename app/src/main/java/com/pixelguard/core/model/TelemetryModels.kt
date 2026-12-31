package com.pixelguard.core.model

enum class ThermalSeverity(val labelZh: String, val isElevated: Boolean) {
    NONE("熱狀態正常", false),
    LIGHT("微幅升溫", false),
    MODERATE("溫控警戒", true),
    SEVERE("高溫降頻", true),
    CRITICAL("過熱危急", true)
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
    val timestampMs: Long = System.currentTimeMillis()
) {
    val powerWatts: Float
        get() = kotlin.math.abs(currentNowMa * voltageMv) / 1_000_000f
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
    val activeBgCount: Int
)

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
    val androidRelease: String = ""
) {
    val isHyperOsFamily: Boolean
        get() = oemFamily == OemFamily.XIAOMI_HYPEROS

    val androidVersionLabel: String
        get() = if (androidRelease.isNotBlank()) "Android $androidRelease (API $sdkInt)" else "API $sdkInt"

    companion object {
        fun detect(
            manufacturer: String,
            brand: String,
            model: String,
            socModel: String,
            sdkInt: Int = 35,
            androidRelease: String = ""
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

            return DeviceProfile(
                manufacturer = manufacturer.trim(),
                brand = brand.trim(),
                model = mdl.ifBlank { "Android" },
                socModel = soc,
                oemFamily = oem,
                chipLabel = chip,
                sdkInt = sdkInt,
                androidRelease = androidRelease.trim()
            )
        }
    }
}
