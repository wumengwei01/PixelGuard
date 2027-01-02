package com.pixelguard.core.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.telecom.TelecomManager
import com.pixelguard.core.model.BatteryHealthState
import com.pixelguard.core.model.BatteryTelemetry
import com.pixelguard.core.model.DeviceProfile
import com.pixelguard.core.model.MemoryTelemetry
import com.pixelguard.core.model.PluggedSource
import com.pixelguard.core.model.ThermalSeverity
import java.io.File

data class InstalledAppMeta(
    val packageName: String,
    val appName: String,
    val isSystemApp: Boolean,
    val category: String
)

/**
 * Standard Android API telemetry source (zero privileged requirement, safe during Shizuku outage).
 */
class DeviceTelemetrySource(private val context: Context) {

    fun readDeviceProfile(): DeviceProfile {
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.orEmpty()
        } else {
            Build.HARDWARE.orEmpty()
        }
        return DeviceProfile.detect(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            model = Build.MODEL.orEmpty(),
            socModel = soc,
            sdkInt = Build.VERSION.SDK_INT,
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            hyperOsVersionName = readSystemProperty("ro.mi.os.version.name"),
            hyperOsVersionCode = readSystemProperty("ro.mi.os.version.code"),
            hyperOsIncremental = readSystemProperty("ro.mi.os.version.incremental")
                .ifBlank { Build.VERSION.INCREMENTAL.orEmpty() }
        )
    }

    fun readBatteryTelemetry(): BatteryTelemetry {
        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) ?: -1
        val isCharging = resolveIsCharging(status, plugged)
        val pluggedSource = resolvePluggedSource(plugged)

        val rawVoltage = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 3900) ?: 3900
        val voltageMv = normalizeBatteryVoltageMv(rawVoltage)
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 320) ?: 320
        val tempC = (tempTenths / 10f).coerceIn(-20f, 95f)

        val rawHealth = batteryIntent?.getIntExtra(
            BatteryManager.EXTRA_HEALTH,
            BatteryManager.BATTERY_HEALTH_GOOD
        ) ?: BatteryManager.BATTERY_HEALTH_GOOD
        val healthState = resolveBatteryHealth(rawHealth)

        val cycleCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            batteryIntent?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)
                ?.takeIf { it >= 0 }
        } else {
            null
        }

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawCurrent = runCatching {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        }.getOrDefault(0)
        // Guard against Android 5-7 fuel-gauge sentinel Int.MIN_VALUE and normalize uA -> mA
        val currentMa = normalizeBatteryCurrentMa(rawCurrent)

        val chargeTimeRemainingMin = if (isCharging && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val ms = bm?.computeChargeTimeRemaining() ?: -1L
                if (ms > 0L) (ms / 60_000L).coerceAtLeast(1L) else null
            }.getOrNull()
        } else {
            null
        }

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val thermalSeverity = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when (runCatching { pm?.currentThermalStatus }.getOrNull()) {
                PowerManager.THERMAL_STATUS_LIGHT -> ThermalSeverity.LIGHT
                PowerManager.THERMAL_STATUS_MODERATE -> ThermalSeverity.MODERATE
                PowerManager.THERMAL_STATUS_SEVERE -> ThermalSeverity.SEVERE
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalSeverity.CRITICAL
                else -> inferThermalSeverityFromTemp(tempC)
            }
        } else {
            inferThermalSeverityFromTemp(tempC)
        }

        val headroom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val value = pm?.getThermalHeadroom(10) ?: Float.NaN
                if (value.isNaN()) null else value
            }.getOrNull()
        } else {
            null
        }

        return BatteryTelemetry(
            levelPercent = pct.coerceIn(0, 100),
            isCharging = isCharging,
            currentNowMa = currentMa,
            voltageMv = voltageMv,
            temperatureC = tempC,
            thermalSeverity = thermalSeverity,
            thermalHeadroom = headroom,
            isPowerSaveMode = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false),
            pluggedSource = pluggedSource,
            healthState = healthState,
            cycleCount = cycleCount,
            chargeTimeRemainingMin = chargeTimeRemainingMin,
            timestampMs = System.currentTimeMillis()
        )
    }

    fun readMemoryTelemetry(procMemInfoOverride: String? = null): MemoryTelemetry {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(info) }

        val rawProc = procMemInfoOverride?.takeIf { it.isNotBlank() }
            ?: runCatching { File("/proc/meminfo").readText() }.getOrDefault("")
        val parsed = parseProcMemInfoKb(rawProc)

        val totalMb = (info.totalMem / (1024L * 1024L))
            .takeIf { it > 0L }
            ?: ((parsed["MemTotal"] ?: 0L) / 1024L)
        val availMb = (info.availMem / (1024L * 1024L))
            .takeIf { it > 0L }
            ?: ((parsed["MemAvailable"] ?: 0L) / 1024L)
        val cachedMb = (parsed["Cached"] ?: 0L) / 1024L
        val swapTotalMb = (parsed["SwapTotal"] ?: 0L) / 1024L
        val swapFreeMb = (parsed["SwapFree"] ?: 0L) / 1024L
        val swapUsedMb = (swapTotalMb - swapFreeMb).coerceAtLeast(0L)

        return MemoryTelemetry(
            totalRamMb = totalMb,
            availableRamMb = availMb.coerceAtMost(totalMb),
            cachedRamMb = cachedMb,
            swapTotalMb = swapTotalMb,
            swapUsedMb = swapUsedMb,
            isLowMemory = info.lowMemory,
            timestampMs = System.currentTimeMillis()
        )
    }

    fun getInstalledApps(includeSystem: Boolean = false): List<InstalledAppMeta> {
        val pm = context.packageManager
        // Avoid GET_META_DATA to prevent Binder TransactionTooLargeException on devices with many apps
        val apps = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        return apps.mapNotNull { info ->
            val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSys = (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (!includeSystem && isSys && !isUpdatedSys) return@mapNotNull null

            val label = runCatching { pm.getApplicationLabel(info).toString() }
                .getOrDefault(info.packageName)
            val appCategory = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                info.category
            } else {
                -1
            }
            InstalledAppMeta(
                packageName = info.packageName,
                appName = label,
                isSystemApp = isSys && !isUpdatedSys,
                category = classifyApp(info.packageName, appCategory)
            )
        }.sortedBy { it.appName.lowercase() }
    }

    fun detectActiveInputMethodPackage(): String? {
        val raw = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        }.getOrNull() ?: return null
        return raw.substringBefore('/').takeIf { it.isNotBlank() }
    }

    fun detectDefaultDialerPackage(): String? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                tm?.defaultDialerPackage
            } else {
                val dialIntent = Intent(Intent.ACTION_DIAL)
                context.packageManager.resolveActivity(dialIntent, PackageManager.MATCH_DEFAULT_ONLY)
                    ?.activityInfo?.packageName
            }
        }.getOrNull()
    }

    fun detectDefaultLauncherPackage(): String? {
        return runCatching {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
        }.getOrNull()
    }

    companion object {
        private val MEMINFO_LINE_REGEX = Regex("""^([A-Za-z0-9_()]+):\s+(\d+)\s*kB""")
        // Constants matching ApplicationInfo.CATEGORY_* (API 26+) so classifyApp stays safe on API 21-25
        private const val CAT_GAME = 0
        private const val CAT_AUDIO = 1
        private const val CAT_VIDEO = 2
        private const val CAT_SOCIAL = 4
        private const val CAT_MAPS = 6

        /**
         * Determines whether the device is actively on external power.
         * Checking [plugged] prevents a classic Pixel/AOSP bug where [BatteryManager.BATTERY_STATUS_FULL]
         * remains sticky for seconds after unplugging at 100% even though [plugged] is already 0.
         */
        fun resolveIsCharging(status: Int, plugged: Int): Boolean {
            if (plugged == 0) return false
            if (status == BatteryManager.BATTERY_STATUS_DISCHARGING) return false
            if (plugged > 0) {
                return status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL ||
                    status == BatteryManager.BATTERY_STATUS_NOT_CHARGING
            }
            return status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
        }

        @android.annotation.SuppressLint("PrivateApi")
        fun readSystemProperty(key: String): String = runCatching {
            val spClass = Class.forName("android.os.SystemProperties")
            val getMethod = spClass.getMethod("get", String::class.java, String::class.java)
            (getMethod.invoke(null, key, "") as? String).orEmpty().trim()
        }.getOrDefault("")

        fun normalizeBatteryVoltageMv(rawVoltage: Int): Int {
            if (rawVoltage <= 0 || rawVoltage == Int.MAX_VALUE) return 3900
            val mv = when {
                rawVoltage > 100_000 -> rawVoltage / 1000 // microvolts -> mV
                rawVoltage in 1..20 -> rawVoltage * 1000  // volts -> mV
                else -> rawVoltage
            }
            return mv.coerceIn(2500, 10_000)
        }

        fun resolvePluggedSource(plugged: Int): PluggedSource = when {
            plugged <= 0 -> PluggedSource.UNPLUGGED
            (plugged and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> PluggedSource.AC
            (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> PluggedSource.USB
            (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> PluggedSource.WIRELESS
            (plugged and 8) != 0 -> PluggedSource.DOCK // BATTERY_PLUGGED_DOCK (API 33+)
            else -> PluggedSource.AC
        }

        fun resolveBatteryHealth(rawHealth: Int): BatteryHealthState = when (rawHealth) {
            BatteryManager.BATTERY_HEALTH_GOOD -> BatteryHealthState.GOOD
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> BatteryHealthState.OVERHEAT
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> BatteryHealthState.OVER_VOLTAGE
            BatteryManager.BATTERY_HEALTH_COLD -> BatteryHealthState.COLD
            BatteryManager.BATTERY_HEALTH_DEAD,
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> BatteryHealthState.DEGRADED
            else -> BatteryHealthState.UNKNOWN
        }

        fun normalizeBatteryCurrentMa(rawValue: Int): Int {
            if (rawValue == Int.MIN_VALUE || rawValue == Int.MAX_VALUE) return 0
            val ma = if (kotlin.math.abs(rawValue) > 10_000) rawValue / 1000 else rawValue
            return ma.coerceIn(-15_000, 15_000)
        }

        fun inferThermalSeverityFromTemp(tempC: Float): ThermalSeverity = when {
            tempC >= 46.0f -> ThermalSeverity.CRITICAL
            tempC >= 43.0f -> ThermalSeverity.SEVERE
            tempC >= 40.0f -> ThermalSeverity.MODERATE
            tempC >= 38.0f -> ThermalSeverity.LIGHT
            else -> ThermalSeverity.NONE
        }

        fun parseProcMemInfoKb(raw: String): Map<String, Long> {
            val map = mutableMapOf<String, Long>()
            for (line in raw.lineSequence()) {
                val m = MEMINFO_LINE_REGEX.find(line.trim()) ?: continue
                val key = m.groupValues[1]
                val kb = m.groupValues[2].toLongOrNull() ?: continue
                map[key] = kb
            }
            return map
        }

        fun classifyApp(packageName: String, androidCategory: Int): String {
            val pkg = packageName.lowercase()
            return when {
                pkg.contains("line") || pkg.contains("whatsapp") || pkg.contains("telegram") ||
                    pkg.contains("signal") || pkg.contains("discord") -> "通訊"
                pkg.contains("instagram") || pkg.contains("facebook") || pkg.contains("threads") ||
                    pkg.contains("twitter") || pkg.contains("barcelona") || pkg.contains("dcard") ||
                    pkg.contains("ptt") || pkg.contains("reddit") -> "社群"
                pkg.contains("shopee") || pkg.contains("momo") || pkg.contains("pchome") ||
                    pkg.contains("coupang") || pkg.contains("amazon") || pkg.contains("taobao") ||
                    pkg.contains("ubercab.eats") || pkg.contains("foodpanda") -> "電商/外送"
                pkg.contains("tiktok") || pkg.contains("musically") || pkg.contains("youtube") ||
                    pkg.contains("netflix") || pkg.contains("twitch") -> "影音"
                pkg.contains("bank") || pkg.contains("wallet") || pkg.contains("pay") ||
                    pkg.contains("cathay") || pkg.contains("ctbc") || pkg.contains("esun") ||
                    pkg.contains("richart") || pkg.contains("fubon") || pkg.contains("authenticator") -> "金融/驗證"
                pkg.contains("deskclock") || pkg.contains("calendar") || pkg.contains("alarm") -> "系統工具"
                androidCategory == CAT_SOCIAL -> "社群"
                androidCategory == CAT_VIDEO || androidCategory == CAT_AUDIO -> "影音"
                androidCategory == CAT_MAPS -> "導航"
                androidCategory == CAT_GAME -> "遊戲"
                else -> "一般應用"
            }
        }
    }
}
