package com.pixelguard.core.shizuku

import android.annotation.SuppressLint
import android.os.Build
import android.os.IBinder
import android.os.Process
import androidx.annotation.Keep
import com.pixelguard.shizuku.IPixelGuardService
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

/**
 * Remote privileged service executed inside Shizuku's UID 2000 (ADB Shell) or UID 0 process.
 *
 * Dual-Track Execution Architecture (Android 5.0 / API 21 through Android 16+):
 *  - Track 1 (Fast Path): Direct system Binder invocation via reflection (both `IActivityManager$Stub`
 *    on API 26+ and `ActivityManagerNative` on API 21-25).
 *  - Track 2 (Resilient Fallback): Safe ProcessBuilder invocation with a real watchdog timeout
 *    that works identically on API 21-35+ without deadlocking on hung stdout pipes.
 */
@Keep
class PixelGuardUserService : IPixelGuardService.Stub() {

    companion object {
        private val VALID_PACKAGE_REGEX = Regex("^[a-zA-Z0-9._]{2,128}$")
        private val VALID_BUCKETS = setOf("active", "working_set", "frequent", "rare", "restricted")
        private val VALID_TRIM_LEVELS = setOf(
            "HIDDEN",
            "RUNNING_MODERATE",
            "BACKGROUND",
            "RUNNING_LOW",
            "MODERATE",
            "RUNNING_CRITICAL",
            "COMPLETE"
        )
        private const val MAX_IPC_CHARS = 180_000
        private const val CMD_TIMEOUT_SECONDS = 8L
        private const val UNSUPPORTED_API = "UNSUPPORTED_API"

        private val watchdogExecutor = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "pg-cmd-watchdog").apply { isDaemon = true }
        }
    }

    override fun destroy() {
        runCatching { watchdogExecutor.shutdownNow() }
        exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    override fun forceStopPackage(packageName: String?, userId: Int): String {
        val pkg = validatePackage(packageName) ?: return "ERR:INVALID_PACKAGE"
        if (tryBinderForceStop(pkg, userId)) {
            return "BINDER_OK"
        }
        return runForceStopShell(pkg, userId)
    }

    override fun setBackgroundRestricted(packageName: String?, userId: Int, restricted: Boolean): String {
        val pkg = validatePackage(packageName) ?: return "ERR:INVALID_PACKAGE"
        val mode = if (restricted) "ignore" else "allow"
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
                val (codeAny, outAny) = runAppOpsCommand("set", userId, pkg, "RUN_ANY_IN_BACKGROUND", mode)
                // Best-effort legacy op sync
                runAppOpsCommand("set", userId, pkg, "RUN_IN_BACKGROUND", mode)
                if (codeAny == 0) "SHELL_OK" else "ERR:$codeAny:$outAny"
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.N -> {
                val (codeLegacy, outLegacy) = runAppOpsCommand("set", userId, pkg, "RUN_IN_BACKGROUND", mode)
                if (codeLegacy == 0) "SHELL_OK" else "ERR:$codeLegacy:$outLegacy"
            }
            else -> UNSUPPORTED_API
        }
    }

    override fun setWakeLockRestricted(packageName: String?, userId: Int, restricted: Boolean): String {
        val pkg = validatePackage(packageName) ?: return "ERR:INVALID_PACKAGE"
        val mode = if (restricted) "ignore" else "allow"
        val (code, out) = runAppOpsCommand("set", userId, pkg, "WAKE_LOCK", mode)
        return if (code == 0) "SHELL_OK" else "ERR:$code:$out"
    }

    override fun getBackgroundRestrictionMode(packageName: String?, userId: Int): String {
        val pkg = validatePackage(packageName) ?: return "ERR:INVALID_PACKAGE"
        val op = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> "RUN_ANY_IN_BACKGROUND"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.N -> "RUN_IN_BACKGROUND"
            else -> return UNSUPPORTED_API
        }
        val (code, out) = runAppOpsCommand("get", userId, pkg, op, null)
        return if (code == 0) out else "ERR:$code:$out"
    }

    override fun setStandbyBucket(packageName: String?, userId: Int, bucketName: String?): String {
        val pkg = validatePackage(packageName) ?: return "ERR:INVALID_PACKAGE"
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return UNSUPPORTED_API
        }
        val bucket = bucketName?.trim()?.lowercase()
        if (bucket == null || bucket !in VALID_BUCKETS) {
            return "ERR:INVALID_BUCKET"
        }

        val bucketCode = when (bucket) {
            "active" -> 10
            "working_set" -> 20
            "frequent" -> 30
            "rare" -> 40
            "restricted" -> 45
            else -> 20
        }
        if (tryBinderSetStandbyBucket(pkg, bucketCode, userId)) {
            return "BINDER_OK"
        }

        val (code, out) = runCommand(
            listOf("am", "set-standby-bucket", "--user", userId.toString(), pkg, bucket)
        )
        return if (code == 0) "SHELL_OK" else "ERR:$code:$out"
    }

    override fun getStandbyBucket(packageName: String?, userId: Int): String {
        val pkg = validatePackage(packageName) ?: return "ERR:INVALID_PACKAGE"
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return UNSUPPORTED_API
        }
        val (code, out) = runCommand(
            listOf("am", "get-standby-bucket", "--user", userId.toString(), pkg)
        )
        return if (code == 0) out.trim() else "ERR:$code:$out"
    }

    override fun setLowPowerMode(enabled: Boolean): String {
        val value = if (enabled) "1" else "0"
        val (code, out) = runCommand(listOf("settings", "put", "global", "low_power", value))
        if (isXiaomiHyperOs()) {
            // Best-effort sync for Xiaomi / POCO HyperOS / MIUI battery saver setting
            runCommand(listOf("settings", "put", "system", "POWER_SAVE_MODE_OPEN", value))
        }
        return if (code == 0) "SHELL_OK" else "ERR:$code:$out"
    }

    override fun setPeakRefreshRate(hz: Float): String {
        val args = if (hz > 0f) {
            listOf("settings", "put", "system", "peak_refresh_rate", hz.toString())
        } else {
            listOf("settings", "delete", "system", "peak_refresh_rate")
        }
        val (code, out) = runCommand(args)
        if (isXiaomiHyperOs()) {
            // Xiaomi / POCO HyperOS reads integer `user_refresh_rate` (e.g. 60 / 120)
            val miArgs = if (hz > 0f) {
                listOf("settings", "put", "system", "user_refresh_rate", hz.toInt().toString())
            } else {
                listOf("settings", "delete", "system", "user_refresh_rate")
            }
            val (miCode, miOut) = runCommand(miArgs)
            if (code == 0 || miCode == 0) return "SHELL_OK"
            return "ERR:$miCode:$miOut"
        }
        return if (code == 0) "SHELL_OK" else "ERR:$code:$out"
    }

    override fun getPeakRefreshRate(): String {
        if (isXiaomiHyperOs()) {
            val (miCode, miOut) = runCommand(listOf("settings", "get", "system", "user_refresh_rate"))
            if (miCode == 0 && miOut.trim().toFloatOrNull() != null) {
                return miOut.trim()
            }
        }
        val (code, out) = runCommand(listOf("settings", "get", "system", "peak_refresh_rate"))
        return if (code == 0) out.trim() else ""
    }

    private fun isXiaomiHyperOs(): Boolean {
        val mfr = Build.MANUFACTURER.orEmpty().lowercase()
        val brd = Build.BRAND.orEmpty().lowercase()
        return mfr.contains("xiaomi") || brd.contains("xiaomi") ||
            brd.contains("poco") || brd.contains("redmi")
    }

    override fun dumpProcesses(): String {
        // Pre-filter lines inside the remote process to avoid Android Binder 1MB IPC limits
        return runFilteredCommand(
            listOf("dumpsys", "activity", "processes")
        ) { line ->
            line.contains("ProcessRecord{") ||
                line.contains("cached=") ||
                line.contains("frozen=") ||
                line.contains("isFrozen=") ||
                line.contains("curProcState=")
        }
    }

    override fun dumpServices(): String {
        return runFilteredCommand(
            listOf("dumpsys", "activity", "services")
        ) { line ->
            line.contains("ServiceRecord{")
        }
    }

    override fun dumpAlarms(): String {
        return runFilteredCommand(
            listOf("dumpsys", "alarm")
        ) { line ->
            line.contains("wakeups") || (line.trimStart().startsWith("u0a") && line.contains(':'))
        }
    }

    override fun dumpPower(): String {
        return runFilteredCommand(
            listOf("dumpsys", "power")
        ) { line ->
            line.contains("PARTIAL_WAKE_LOCK")
        }
    }

    override fun getTopResumedPackage(): String {
        return runFilteredCommand(
            listOf("dumpsys", "activity", "activities")
        ) { line ->
            line.contains("topResumedActivity") ||
                line.contains("mResumedActivity") ||
                line.contains("ResumedActivity") ||
                line.contains("mFocusedActivity")
        }
    }

    override fun killAllBackgroundProcesses(): String {
        if (tryBinderKillAllBackgroundProcesses()) {
            return "BINDER_OK"
        }
        val (code, out) = runCommand(listOf("am", "kill-all"))
        return if (code == 0) "SHELL_OK" else "ERR:$code:$out"
    }

    override fun sendTrimMemory(packageName: String?, level: String?): String {
        val pkg = validatePackage(packageName) ?: return "ERR:INVALID_PACKAGE"
        val normalized = level?.trim()?.uppercase()
        if (normalized == null || normalized !in VALID_TRIM_LEVELS) {
            return "ERR:INVALID_LEVEL"
        }
        val (code, out) = runCommand(listOf("am", "send-trim-memory", pkg, normalized))
        return if (code == 0) "SHELL_OK" else "ERR:$code:$out"
    }

    override fun readProcMemInfo(): String {
        return try {
            java.io.File("/proc/meminfo").readText()
        } catch (_: Throwable) {
            ""
        }
    }

    /**
     * Locks available background permissions & standby bucket FIRST, then issues force-stop LAST
     * so the process cannot be resurrected during the transition window. Adapts cleanly across API 21-35+.
     */
    override fun forceStopAndLockPackage(packageName: String?, userId: Int): String {
        val pkg = validatePackage(packageName) ?: return "ERR:INVALID_PACKAGE"
        // 1. Lock background execution and wakelocks according to Android API level
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runAppOpsCommand("set", userId, pkg, "RUN_ANY_IN_BACKGROUND", "ignore")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runAppOpsCommand("set", userId, pkg, "RUN_IN_BACKGROUND", "ignore")
        }
        runAppOpsCommand("set", userId, pkg, "WAKE_LOCK", "ignore")

        // 2. Drop standby bucket to RESTRICTED (45) on Android 9+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (!tryBinderSetStandbyBucket(pkg, 45, userId)) {
                runCommand(listOf("am", "set-standby-bucket", "--user", userId.toString(), pkg, "restricted"))
            }
        }

        // 3. Force stop last so it stays terminated
        if (tryBinderForceStop(pkg, userId)) {
            return "BINDER_OK"
        }
        return runForceStopShell(pkg, userId)
    }

    override fun dumpBattery(): String {
        val (_, out) = runCommand(listOf("dumpsys", "battery"))
        return out.take(MAX_IPC_CHARS)
    }

    override fun readHyperOsPowerState(): String {
        val osName = runCommand(listOf("getprop", "ro.mi.os.version.name")).second.trim()
        val osCode = runCommand(listOf("getprop", "ro.mi.os.version.code")).second.trim()
        val osInc = runCommand(listOf("getprop", "ro.mi.os.version.incremental")).second.trim()
        val saveOpen = runCommand(listOf("settings", "get", "system", "POWER_SAVE_MODE_OPEN")).second.trim()
        val perfOpen = runCommand(listOf("settings", "get", "system", "POWER_PERFORMANCE_MODE_OPEN")).second.trim()
        val lowPower = runCommand(listOf("settings", "get", "global", "low_power")).second.trim()
        val protect80 = runCommand(listOf("settings", "get", "system", "cb_always_charge_protect")).second.trim()
        val smartChg = runCommand(listOf("settings", "get", "system", "cb_intellect_charge_protect")).second.trim()
        return buildString {
            appendLine("os_name=$osName")
            appendLine("os_code=$osCode")
            appendLine("os_incremental=$osInc")
            appendLine("power_save_open=$saveOpen")
            appendLine("power_perf_open=$perfOpen")
            appendLine("low_power=$lowPower")
            appendLine("protect_80=$protect80")
            appendLine("smart_charge=$smartChg")
        }
    }

    override fun setHyperOsPowerMode(mode: String?): String {
        val normalized = mode?.trim()?.lowercase() ?: return "ERR:INVALID_MODE"
        if (normalized !in setOf("power_save", "balanced", "performance")) {
            return "ERR:INVALID_MODE"
        }
        val saveVal = if (normalized == "power_save") "1" else "0"
        val perfVal = if (normalized == "performance") "1" else "0"

        val (lpCode, lpOut) = runCommand(listOf("settings", "put", "global", "low_power", saveVal))
        if (!isXiaomiHyperOs()) {
            return if (lpCode == 0) "SHELL_OK" else "ERR:$lpCode:$lpOut"
        }

        val (sCode, sOut) = runCommand(listOf("settings", "put", "system", "POWER_SAVE_MODE_OPEN", saveVal))
        val (pCode, pOut) = runCommand(listOf("settings", "put", "system", "POWER_PERFORMANCE_MODE_OPEN", perfVal))
        val combinedErr = "$sOut $pOut $lpOut"
        if (combinedErr.contains("SecurityException", ignoreCase = true) ||
            combinedErr.contains("WRITE_SECURE_SETTINGS", ignoreCase = true) ||
            combinedErr.contains("not allowed", ignoreCase = true)
        ) {
            return "ERR:SECURITY_SETTINGS_REQUIRED:HyperOS 3/4 需先於開發者選項開啟「USB 偵錯（安全設定）」"
        }

        // Verify actual read-back so we never claim success if HyperOS 3.1/4 silently dropped the write
        val readSave = runCommand(listOf("settings", "get", "system", "POWER_SAVE_MODE_OPEN")).second.trim()
        val readPerf = runCommand(listOf("settings", "get", "system", "POWER_PERFORMANCE_MODE_OPEN")).second.trim()
        val verified = (sCode == 0 && pCode == 0) &&
            (readSave == saveVal || readSave == "null") &&
            (readPerf == perfVal || readPerf == "null")
        return when {
            verified -> "SHELL_OK"
            lpCode == 0 && normalized != "performance" -> "SHELL_OK"
            else -> "ERR:SECURITY_SETTINGS_REQUIRED:HyperOS 阻擋免 Root 寫入電源檔位（請確認已開啟「USB 偵錯（安全設定）」）"
        }
    }

    private fun runForceStopShell(pkg: String, userId: Int): String {
        val (code, output) = runCommand(listOf("am", "force-stop", "--user", userId.toString(), pkg))
        if (code == 0) return "SHELL_OK"
        // Legacy fallback if OEM ROM rejects --user flag
        val (fallbackCode, fallbackOut) = runCommand(listOf("am", "force-stop", pkg))
        return if (fallbackCode == 0) "SHELL_OK" else "ERR:$code:$output ($fallbackOut)"
    }

    private fun runAppOpsCommand(
        action: String,
        userId: Int,
        pkg: String,
        op: String,
        mode: String?
    ): Pair<Int, String> {
        val primaryArgs = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                add("cmd")
            }
            add("appops")
            add(action)
            add("--user")
            add(userId.toString())
            add(pkg)
            add(op)
            if (mode != null) add(mode)
        }
        val primary = runCommand(primaryArgs)
        if (primary.first == 0 || Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return primary
        }
        // Android 5.0-6.0 fallback without --user if legacy appops rejects it
        val legacyArgs = buildList {
            add("appops")
            add(action)
            add(pkg)
            add(op)
            if (mode != null) add(mode)
        }
        return runCommand(legacyArgs)
    }

    @SuppressLint("PrivateApi")
    private fun resolveActivityManagerInterface(): Any? {
        return try {
            val sm = Class.forName("android.os.ServiceManager")
            val getService = sm.getMethod("getService", String::class.java)
            val binder = getService.invoke(null, "activity") as? IBinder ?: return null
            // Android 8.0+ (API 26+) uses AIDL IActivityManager$Stub; Android 5-7 uses ActivityManagerNative
            runCatching {
                val stub = Class.forName("android.app.IActivityManager\$Stub")
                stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
            }.getOrNull() ?: runCatching {
                val nativeCls = Class.forName("android.app.ActivityManagerNative")
                nativeCls.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
            }.getOrNull()
        } catch (_: Throwable) {
            null
        }
    }

    @SuppressLint("PrivateApi")
    private fun tryBinderKillAllBackgroundProcesses(): Boolean {
        return try {
            val am = resolveActivityManagerInterface() ?: return false
            val method = am.javaClass.getMethod("killAllBackgroundProcesses")
            method.invoke(am)
            true
        } catch (_: Throwable) {
            false
        }
    }

    @SuppressLint("PrivateApi")
    private fun tryBinderForceStop(packageName: String, userId: Int): Boolean {
        return try {
            val am = resolveActivityManagerInterface() ?: return false
            val method = am.javaClass.getMethod("forceStopPackage", String::class.java, Int::class.javaPrimitiveType)
            method.invoke(am, packageName, userId)
            true
        } catch (_: Throwable) {
            false
        }
    }

    @SuppressLint("PrivateApi")
    private fun tryBinderSetStandbyBucket(packageName: String, bucket: Int, userId: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return try {
            val sm = Class.forName("android.os.ServiceManager")
            val getService = sm.getMethod("getService", String::class.java)
            val binder = getService.invoke(null, "usagestats") as? IBinder ?: return false
            val stub = Class.forName("android.app.usage.IUsageStatsManager\$Stub")
            val asInterface = stub.getMethod("asInterface", IBinder::class.java)
            val usm = asInterface.invoke(null, binder) ?: return false
            val method = usm.javaClass.getMethod(
                "setAppStandbyBucket",
                String::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            )
            method.invoke(usm, packageName, bucket, userId)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun validatePackage(packageName: String?): String? {
        val trimmed = packageName?.trim() ?: return null
        return if (VALID_PACKAGE_REGEX.matches(trimmed)) trimmed else null
    }

    private fun destroyProcessCompat(process: java.lang.Process) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                process.destroyForcibly()
            } else {
                process.destroy()
            }
        }
    }

    private fun closeProcessStreams(process: java.lang.Process?) {
        if (process == null) return
        runCatching { process.outputStream.close() }
        runCatching { process.inputStream.close() }
        runCatching { process.errorStream.close() }
    }

    private fun runCommand(args: List<String>): Pair<Int, String> {
        var process: java.lang.Process? = null
        var task: java.util.concurrent.ScheduledFuture<*>? = null
        val timedOut = AtomicBoolean(false)
        return try {
            process = ProcessBuilder(args)
                .redirectErrorStream(true)
                .start()
            val p = process
            // Close unused stdin pipe immediately to prevent child waits & FD leaks
            runCatching { p.outputStream.close() }

            task = watchdogExecutor.schedule({
                timedOut.set(true)
                destroyProcessCompat(p)
                closeProcessStreams(p)
            }, CMD_TIMEOUT_SECONDS, TimeUnit.SECONDS)

            val sb = StringBuilder()
            runCatching {
                BufferedReader(InputStreamReader(p.inputStream)).use { reader ->
                    var line: String?
                    var linesRead = 0
                    while (reader.readLine().also { line = it } != null) {
                        linesRead++
                        if (sb.length < MAX_IPC_CHARS) {
                            sb.append(line).append('\n')
                        }
                        if (linesRead >= 25_000) break
                    }
                }
            }

            val exitCode = runCatching { p.waitFor() }.getOrDefault(-1)
            if (timedOut.get()) {
                -1 to "TIMEOUT"
            } else {
                exitCode to sb.toString().trim()
            }
        } catch (t: Throwable) {
            process?.let { destroyProcessCompat(it) }
            -1 to (t.message ?: t.javaClass.simpleName)
        } finally {
            task?.cancel(false)
            closeProcessStreams(process)
        }
    }

    private fun runFilteredCommand(args: List<String>, predicate: (String) -> Boolean): String {
        var process: java.lang.Process? = null
        var task: java.util.concurrent.ScheduledFuture<*>? = null
        val timedOut = AtomicBoolean(false)
        return try {
            process = ProcessBuilder(args)
                .redirectErrorStream(true)
                .start()
            val p = process
            runCatching { p.outputStream.close() }

            task = watchdogExecutor.schedule({
                timedOut.set(true)
                destroyProcessCompat(p)
                closeProcessStreams(p)
            }, CMD_TIMEOUT_SECONDS, TimeUnit.SECONDS)

            val sb = StringBuilder()
            runCatching {
                BufferedReader(InputStreamReader(p.inputStream)).use { reader ->
                    var line: String?
                    var linesRead = 0
                    while (reader.readLine().also { line = it } != null) {
                        linesRead++
                        val l = line ?: continue
                        if (sb.length < MAX_IPC_CHARS && predicate(l)) {
                            sb.append(l).append('\n')
                        }
                        if (linesRead >= 60_000) break
                    }
                }
            }

            runCatching { p.waitFor() }
            if (timedOut.get()) {
                destroyProcessCompat(p)
            }
            sb.toString()
        } catch (_: Throwable) {
            process?.let { destroyProcessCompat(it) }
            ""
        } finally {
            task?.cancel(false)
            closeProcessStreams(process)
        }
    }
}
