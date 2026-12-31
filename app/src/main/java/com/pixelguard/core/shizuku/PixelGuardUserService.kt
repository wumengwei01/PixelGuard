package com.pixelguard.core.shizuku

import android.annotation.SuppressLint
import android.os.IBinder
import android.os.Process
import androidx.annotation.Keep
import com.pixelguard.shizuku.IPixelGuardService
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Remote privileged service executed inside Shizuku's UID 2000 (ADB Shell) or UID 0 process.
 *
 * Dual-Track Execution Architecture:
 *  - Track 1 (Fast Path): Direct system Binder invocation via reflection.
 *  - Track 2 (Resilient Fallback): Safe ProcessBuilder invocation of AOSP `am`/`cmd`/`settings` CLI
 *    so Android 15/16/17 QPR hidden API signature changes never break functionality.
 */
@Keep
class PixelGuardUserService : IPixelGuardService.Stub() {

    companion object {
        private val VALID_PACKAGE_REGEX = Regex("^[a-zA-Z0-9._]{2,128}$")
        private val VALID_BUCKETS = setOf("active", "working_set", "frequent", "rare", "restricted")
        private val VALID_TRIM_LEVELS = setOf("HIDDEN", "RUNNING_MODERATE", "BACKGROUND", "RUNNING_LOW", "MODERATE", "RUNNING_CRITICAL", "COMPLETE")
        private const val MAX_IPC_CHARS = 180_000
        private const val CMD_TIMEOUT_SECONDS = 8L
    }

    override fun destroy() {
        exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    override fun forceStopPackage(packageName: String?, userId: Int): String {
        val pkg = validatePackage(packageName) ?: return "ERR:INVALID_PACKAGE"
        if (tryBinderForceStop(pkg, userId)) {
            return "BINDER_OK"
        }
        val (code, output) = runCommand(listOf("am", "force-stop", "--user", userId.toString(), pkg))
        return if (code == 0) "SHELL_OK" else "ERR:$code:$output"
    }

    override fun setBackgroundRestricted(packageName: String?, userId: Int, restricted: Boolean): String {
        val pkg = validatePackage(packageName) ?: return "ERR:INVALID_PACKAGE"
        val mode = if (restricted) "ignore" else "allow"
        val (codeAny, outAny) = runCommand(
            listOf("cmd", "appops", "set", "--user", userId.toString(), pkg, "RUN_ANY_IN_BACKGROUND", mode)
        )
        // Best-effort legacy op sync (Android 7/8 compatibility)
        runCommand(
            listOf("cmd", "appops", "set", "--user", userId.toString(), pkg, "RUN_IN_BACKGROUND", mode)
        )
        return if (codeAny == 0) "SHELL_OK" else "ERR:$codeAny:$outAny"
    }

    override fun setWakeLockRestricted(packageName: String?, userId: Int, restricted: Boolean): String {
        val pkg = validatePackage(packageName) ?: return "ERR:INVALID_PACKAGE"
        val mode = if (restricted) "ignore" else "allow"
        val (code, out) = runCommand(
            listOf("cmd", "appops", "set", "--user", userId.toString(), pkg, "WAKE_LOCK", mode)
        )
        return if (code == 0) "SHELL_OK" else "ERR:$code:$out"
    }

    override fun getBackgroundRestrictionMode(packageName: String?, userId: Int): String {
        val pkg = validatePackage(packageName) ?: return "ERR:INVALID_PACKAGE"
        val (code, out) = runCommand(
            listOf("cmd", "appops", "get", "--user", userId.toString(), pkg, "RUN_ANY_IN_BACKGROUND")
        )
        return if (code == 0) out else "ERR:$code:$out"
    }

    override fun setStandbyBucket(packageName: String?, userId: Int, bucketName: String?): String {
        val pkg = validatePackage(packageName) ?: return "ERR:INVALID_PACKAGE"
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
        val (code, out) = runCommand(
            listOf("am", "get-standby-bucket", "--user", userId.toString(), pkg)
        )
        return if (code == 0) out.trim() else "ERR:$code:$out"
    }

    override fun setLowPowerMode(enabled: Boolean): String {
        val value = if (enabled) "1" else "0"
        val (code, out) = runCommand(listOf("settings", "put", "global", "low_power", value))
        if (isXiaomiHyperOs()) {
            // Best-effort sync for Xiaomi / POCO HyperOS battery saver setting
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
        val mfr = android.os.Build.MANUFACTURER.orEmpty().lowercase()
        val brd = android.os.Build.BRAND.orEmpty().lowercase()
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
                line.contains("ResumedActivity")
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
     * Locks background permissions & standby bucket FIRST, then issues force-stop LAST so the
     * process cannot be resurrected by broadcasts/alarms during the transition window.
     */
    override fun forceStopAndLockPackage(packageName: String?, userId: Int): String {
        val pkg = validatePackage(packageName) ?: return "ERR:INVALID_PACKAGE"
        // 1. Lock background execution and wakelocks
        runCommand(listOf("cmd", "appops", "set", "--user", userId.toString(), pkg, "RUN_ANY_IN_BACKGROUND", "ignore"))
        runCommand(listOf("cmd", "appops", "set", "--user", userId.toString(), pkg, "RUN_IN_BACKGROUND", "ignore"))
        runCommand(listOf("cmd", "appops", "set", "--user", userId.toString(), pkg, "WAKE_LOCK", "ignore"))
        // 2. Drop standby bucket to RESTRICTED (45)
        if (!tryBinderSetStandbyBucket(pkg, 45, userId)) {
            runCommand(listOf("am", "set-standby-bucket", "--user", userId.toString(), pkg, "restricted"))
        }
        // 3. Force stop last so it stays terminated
        if (tryBinderForceStop(pkg, userId)) {
            return "BINDER_OK"
        }
        val (code, output) = runCommand(listOf("am", "force-stop", "--user", userId.toString(), pkg))
        return if (code == 0) "SHELL_OK" else "ERR:$code:$output"
    }

    @SuppressLint("PrivateApi")
    private fun tryBinderKillAllBackgroundProcesses(): Boolean {
        return try {
            val sm = Class.forName("android.os.ServiceManager")
            val getService = sm.getMethod("getService", String::class.java)
            val binder = getService.invoke(null, "activity") as? IBinder ?: return false
            val stub = Class.forName("android.app.IActivityManager\$Stub")
            val asInterface = stub.getMethod("asInterface", IBinder::class.java)
            val am = asInterface.invoke(null, binder) ?: return false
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
            val sm = Class.forName("android.os.ServiceManager")
            val getService = sm.getMethod("getService", String::class.java)
            val binder = getService.invoke(null, "activity") as? IBinder ?: return false
            val stub = Class.forName("android.app.IActivityManager\$Stub")
            val asInterface = stub.getMethod("asInterface", IBinder::class.java)
            val am = asInterface.invoke(null, binder) ?: return false
            val method = am.javaClass.getMethod("forceStopPackage", String::class.java, Int::class.javaPrimitiveType)
            method.invoke(am, packageName, userId)
            true
        } catch (_: Throwable) {
            false
        }
    }

    @SuppressLint("PrivateApi")
    private fun tryBinderSetStandbyBucket(packageName: String, bucket: Int, userId: Int): Boolean {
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

    private fun runCommand(args: List<String>): Pair<Int, String> {
        return try {
            val process = ProcessBuilder(args)
                .redirectErrorStream(true)
                .start()
            val sb = StringBuilder()
            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null && sb.length < MAX_IPC_CHARS) {
                    sb.append(line).append('\n')
                }
            }
            val finished = process.waitFor(CMD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return -1 to "TIMEOUT"
            }
            process.exitValue() to sb.toString().trim()
        } catch (t: Throwable) {
            -1 to (t.message ?: t.javaClass.simpleName)
        }
    }

    private fun runFilteredCommand(args: List<String>, predicate: (String) -> Boolean): String {
        return try {
            val process = ProcessBuilder(args)
                .redirectErrorStream(true)
                .start()
            val sb = StringBuilder()
            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null && sb.length < MAX_IPC_CHARS) {
                    val l = line ?: continue
                    if (predicate(l)) {
                        sb.append(l).append('\n')
                    }
                }
            }
            if (!process.waitFor(CMD_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
            }
            sb.toString()
        } catch (_: Throwable) {
            ""
        }
    }
}
