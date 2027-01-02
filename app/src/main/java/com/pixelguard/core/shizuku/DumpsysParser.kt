package com.pixelguard.core.shizuku

import com.pixelguard.core.model.PackageRuntimeTelemetry
import com.pixelguard.core.model.ProcessState

/**
 * Pure-Kotlin parser for Android 13-16 (Pixel) dumpsys snapshots.
 * Designed to parse pre-filtered or full dumpsys text for processes, services, alarms, and wakelocks.
 */
object DumpsysParser {

    private val PROC_RECORD_REGEX = Regex("""ProcessRecord\{[0-9a-fA-F]+\s+\d+:([a-zA-Z0-9._]+)(?::[^\s/]+)?/u\d+a\d+\}""")
    private val SERVICE_RECORD_REGEX = Regex("""ServiceRecord\{[0-9a-fA-F]+\s+u\d+\s+([a-zA-Z0-9._]+)/""")
    private val ALARM_STATS_PKG_REGEX = Regex("""^\s*u\d+a\d+:([a-zA-Z0-9._]+)\s+""")
    private val ALARM_WAKEUPS_REGEX = Regex("""(\d+)\s+wakeups""")
    private val WAKE_LOCK_PKG_REGEX = Regex("""(?:pkg=|WorkSource\{[^}]*\s)([a-zA-Z0-9._]+)""")
    private val RESUMED_ACTIVITY_REGEX = Regex("""(?:topResumedActivity|mResumedActivity|ResumedActivity|mFocusedActivity).*?\s([a-zA-Z0-9._]+)/[a-zA-Z0-9._$]+""")

    data class ProcessEntry(
        val packageName: String,
        val isCached: Boolean,
        val isFrozen: Boolean
    )

    fun parseProcesses(raw: String): Map<String, ProcessEntry> {
        val result = mutableMapOf<String, ProcessEntry>()
        var currentPkg: String? = null
        var currentCached = false
        var currentFrozen = false

        fun flush() {
            val pkg = currentPkg ?: return
            val existing = result[pkg]
            // If a package has multiple processes and ANY is non-cached active, prefer non-cached
            if (existing == null || (existing.isCached && !currentCached)) {
                result[pkg] = ProcessEntry(pkg, currentCached, currentFrozen)
            } else if (existing.isCached == currentCached && currentFrozen) {
                result[pkg] = existing.copy(isFrozen = true)
            }
        }

        for (line in raw.lineSequence()) {
            val procMatch = PROC_RECORD_REGEX.find(line)
            if (procMatch != null && (line.contains("Proc #") || line.contains("*APP*") || line.contains("ProcessRecord{"))) {
                flush()
                currentPkg = procMatch.groupValues[1]
                // Check inline hints on the ProcessRecord header line (e.g., "cch-empty", "cch+15", "fg-service")
                currentCached = line.contains(" cch") || line.contains("CACHED") || line.contains("cached=")
                currentFrozen = line.contains("frozen=true") || line.contains(" frz")
                continue
            }

            if (currentPkg != null) {
                if (line.contains("cached=true") || line.contains("curProcState=14") ||
                    line.contains("curProcState=15") || line.contains("curProcState=16") ||
                    line.contains("curProcState=17") || line.contains("curProcState=18") ||
                    line.contains("curProcState=19") || line.contains("CACHED_")
                ) {
                    currentCached = true
                } else if (line.contains("cached=false") || line.contains("FOREGROUND_SERVICE") ||
                    line.contains("BOUND_FOREGROUND_SERVICE") || line.contains("SERVICE ")
                ) {
                    currentCached = false
                }

                if (line.contains("frozen=true") || line.contains("isFrozen=true")) {
                    currentFrozen = true
                }
            }
        }
        flush()
        return result
    }

    fun parseActiveServices(raw: String): Map<String, Int> {
        val counts = mutableMapOf<String, Int>()
        for (line in raw.lineSequence()) {
            val match = SERVICE_RECORD_REGEX.find(line) ?: continue
            val pkg = match.groupValues[1]
            counts[pkg] = (counts[pkg] ?: 0) + 1
        }
        return counts
    }

    fun parseAlarmWakeups(raw: String): Map<String, Int> {
        val wakeups = mutableMapOf<String, Int>()
        var currentPkg: String? = null

        for (line in raw.lineSequence()) {
            val pkgMatch = ALARM_STATS_PKG_REGEX.find(line)
            if (pkgMatch != null) {
                currentPkg = pkgMatch.groupValues[1]
                val inlineWake = ALARM_WAKEUPS_REGEX.find(line)?.groupValues?.get(1)?.toIntOrNull()
                if (inlineWake != null) {
                    wakeups[currentPkg] = maxOf(wakeups[currentPkg] ?: 0, inlineWake)
                }
                continue
            }
            if (currentPkg != null && line.contains("wakeups")) {
                val count = ALARM_WAKEUPS_REGEX.find(line)?.groupValues?.get(1)?.toIntOrNull()
                if (count != null) {
                    wakeups[currentPkg] = maxOf(wakeups[currentPkg] ?: 0, count)
                }
            }
        }
        return wakeups
    }

    fun parsePartialWakeLocks(raw: String): Set<String> {
        val holders = mutableSetOf<String>()
        for (line in raw.lineSequence()) {
            if (!line.contains("PARTIAL_WAKE_LOCK")) continue
            WAKE_LOCK_PKG_REGEX.findAll(line).forEach { m ->
                val pkg = m.groupValues[1]
                if (pkg.contains('.')) {
                    holders.add(pkg)
                }
            }
        }
        return holders
    }

    fun parseTopResumedPackage(raw: String): String? {
        for (line in raw.lineSequence()) {
            val match = RESUMED_ACTIVITY_REGEX.find(line)
            if (match != null) {
                return match.groupValues[1]
            }
        }
        return null
    }

    fun combine(
        processesRaw: String,
        servicesRaw: String,
        alarmsRaw: String,
        powerRaw: String
    ): Map<String, PackageRuntimeTelemetry> {
        val procs = parseProcesses(processesRaw)
        val services = parseActiveServices(servicesRaw)
        val alarms = parseAlarmWakeups(alarmsRaw)
        val wakeLocks = parsePartialWakeLocks(powerRaw)

        val allPackages = procs.keys + services.keys + alarms.keys + wakeLocks
        return allPackages.associateWith { pkg ->
            val proc = procs[pkg]
            val svcCount = services[pkg] ?: 0
            val hasWl = wakeLocks.contains(pkg)
            val alarmCount = alarms[pkg] ?: 0

            val state = when {
                proc == null && svcCount == 0 -> ProcessState.STOPPED
                svcCount > 0 || hasWl -> ProcessState.RUNNING_BACKGROUND
                proc != null && (!proc.isCached) -> ProcessState.RUNNING_BACKGROUND
                proc != null && proc.isCached -> ProcessState.CACHED_FROZEN
                else -> ProcessState.STOPPED
            }

            PackageRuntimeTelemetry(
                packageName = pkg,
                processState = state,
                isFrozen = proc?.isFrozen == true || (proc?.isCached == true && svcCount == 0 && !hasWl),
                runningServicesCount = svcCount,
                alarmWakeups = alarmCount,
                hasPartialWakeLock = hasWl
            )
        }
    }

    data class BatteryDumpSnapshot(
        val maxChargingVoltageMv: Int? = null,
        val maxChargingCurrentMa: Int? = null,
        val chargeCounterMah: Int? = null
    )

    fun parseBatteryDump(raw: String): BatteryDumpSnapshot {
        var maxVoltMv: Int? = null
        var maxCurrMa: Int? = null
        var counterMah: Int? = null

        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            val sep = trimmed.indexOf(':')
            if (sep <= 0) continue
            val key = trimmed.substring(0, sep).trim().lowercase()
            val value = trimmed.substring(sep + 1).trim().toLongOrNull() ?: continue

            when (key) {
                "max charging voltage" -> {
                    val mv = when {
                        value > 100_000L -> (value / 1000L).toInt() // uV -> mV
                        value in 1L..30L -> (value * 1000L).toInt() // V -> mV
                        else -> value.toInt()
                    }
                    if (mv > 0) maxVoltMv = mv
                }
                "max charging current" -> {
                    val ma = if (value > 20_000L) (value / 1000L).toInt() else value.toInt()
                    if (ma > 0) maxCurrMa = ma
                }
                "charge counter" -> {
                    val mah = if (value > 50_000L) (value / 1000L).toInt() else value.toInt()
                    if (mah > 0) counterMah = mah
                }
            }
        }
        return BatteryDumpSnapshot(
            maxChargingVoltageMv = maxVoltMv,
            maxChargingCurrentMa = maxCurrMa,
            chargeCounterMah = counterMah
        )
    }

    fun parseHyperOsPowerState(
        rawState: String,
        batteryDumpRaw: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): com.pixelguard.core.model.HyperOsPowerState {
        val map = mutableMapOf<String, String>()
        for (line in rawState.lineSequence()) {
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val k = line.substring(0, eq).trim()
            val v = line.substring(eq + 1).trim()
            if (v.isNotEmpty() && !v.equals("null", ignoreCase = true)) {
                map[k] = v
            }
        }

        val osName = map["os_name"].orEmpty()
        val osCode = map["os_code"].orEmpty()
        val osInc = map["os_incremental"].orEmpty()
        val major = com.pixelguard.core.model.DeviceProfile.parseHyperOsMajor(osName, osCode, osInc)

        val saveOpen = map["power_save_open"] == "1" || map["low_power"] == "1"
        val perfOpen = map["power_perf_open"] == "1"
        val hasAnyPowerFlag = map.containsKey("power_save_open") ||
            map.containsKey("power_perf_open") ||
            map.containsKey("low_power")
        val mode = when {
            saveOpen -> com.pixelguard.core.model.HyperOsPowerMode.POWER_SAVE
            perfOpen -> com.pixelguard.core.model.HyperOsPowerMode.PERFORMANCE
            hasAnyPowerFlag -> com.pixelguard.core.model.HyperOsPowerMode.BALANCED
            else -> com.pixelguard.core.model.HyperOsPowerMode.UNKNOWN
        }

        val protect80 = map["protect_80"]?.let { it == "1" || it.equals("true", ignoreCase = true) }
        val smartChg = map["smart_charge"]?.let { it == "1" || it.equals("true", ignoreCase = true) }
        val batDump = parseBatteryDump(batteryDumpRaw)

        return com.pixelguard.core.model.HyperOsPowerState(
            hyperOsVersionName = osName,
            hyperOsIncremental = osInc,
            hyperOsMajorVersion = major,
            powerMode = mode,
            native80ProtectionEnabled = protect80,
            smartChargingEnabled = smartChg,
            negotiatedChargeVoltageMv = batDump.maxChargingVoltageMv,
            negotiatedChargeCurrentMa = batDump.maxChargingCurrentMa,
            settingsWriteBlocked = false,
            lastSyncedAtMs = nowMs
        )
    }
}
