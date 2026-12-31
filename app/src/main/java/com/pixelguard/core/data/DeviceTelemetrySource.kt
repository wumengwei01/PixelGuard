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
import com.pixelguard.core.model.BatteryTelemetry
import com.pixelguard.core.model.DeviceProfile
import com.pixelguard.core.model.MemoryTelemetry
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

    fun readDeviceProfile(): DeviceProfile = DeviceProfile.detect(
        manufacturer = Build.MANUFACTURER.orEmpty(),
        brand = Build.BRAND.orEmpty(),
        model = Build.MODEL.orEmpty(),
        socModel = Build.SOC_MODEL.orEmpty()
    )

    fun readBatteryTelemetry(): BatteryTelemetry {
        val batteryIntent = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val voltageMv = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 3900)
            ?.takeIf { it > 0 } ?: 3900
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 320) ?: 320
        val tempC = tempTenths / 10f

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawMicroAmps = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        // Normalize Pixel microamps (typically +-100,000..+-3,000,000 uA) to mA
        val currentMa = if (kotlin.math.abs(rawMicroAmps) > 10_000) {
            rawMicroAmps / 1000
        } else {
            rawMicroAmps
        }

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val thermalSeverity = when (pm?.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_LIGHT -> ThermalSeverity.LIGHT
            PowerManager.THERMAL_STATUS_MODERATE -> ThermalSeverity.MODERATE
            PowerManager.THERMAL_STATUS_SEVERE -> ThermalSeverity.SEVERE
            PowerManager.THERMAL_STATUS_CRITICAL,
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalSeverity.CRITICAL
            else -> ThermalSeverity.NONE
        }

        val headroom = runCatching {
            val value = pm?.getThermalHeadroom(10) ?: Float.NaN
            if (value.isNaN()) null else value
        }.getOrNull()

        return BatteryTelemetry(
            levelPercent = pct.coerceIn(0, 100),
            isCharging = isCharging,
            currentNowMa = currentMa,
            voltageMv = voltageMv,
            temperatureC = tempC,
            thermalSeverity = thermalSeverity,
            thermalHeadroom = headroom,
            isPowerSaveMode = pm?.isPowerSaveMode == true,
            timestampMs = System.currentTimeMillis()
        )
    }

    fun readMemoryTelemetry(procMemInfoOverride: String? = null): MemoryTelemetry {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)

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
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        return apps.mapNotNull { info ->
            val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSys = (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (!includeSystem && isSys && !isUpdatedSys) return@mapNotNull null

            val label = runCatching { pm.getApplicationLabel(info).toString() }
                .getOrDefault(info.packageName)
            InstalledAppMeta(
                packageName = info.packageName,
                appName = label,
                isSystemApp = isSys && !isUpdatedSys,
                category = classifyApp(info.packageName, info.category)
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
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            tm?.defaultDialerPackage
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
                androidCategory == ApplicationInfo.CATEGORY_SOCIAL -> "社群"
                androidCategory == ApplicationInfo.CATEGORY_VIDEO ||
                    androidCategory == ApplicationInfo.CATEGORY_AUDIO -> "影音"
                androidCategory == ApplicationInfo.CATEGORY_MAPS -> "導航"
                androidCategory == ApplicationInfo.CATEGORY_GAME -> "遊戲"
                else -> "一般應用"
            }
        }
    }
}
