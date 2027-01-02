package com.pixelguard.core.system

import android.content.Context
import android.content.SharedPreferences
import com.pixelguard.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class StabilityGrade(val labelZh: String) {
    EXCELLENT("運行極穩定"),
    GOOD("穩定良好"),
    DEGRADED("偵測異常波動")
}

data class StabilitySnapshot(
    val sessionStartedAtMs: Long = System.currentTimeMillis(),
    val ipcSuccessCount: Int = 0,
    val ipcFailureCount: Int = 0,
    val ipcTimeoutCount: Int = 0,
    val avgIpcLatencyMs: Long = 0L,
    val maxIpcLatencyMs: Long = 0L,
    val shizukuDisconnectCount: Int = 0,
    val shizukuReconnectCount: Int = 0,
    val scanSuccessCount: Int = 0,
    val scanSkippedBusyCount: Int = 0,
    val scanErrorCount: Int = 0,
    val persistedCrashCount: Int = 0,
    val lastCrashTimestampMs: Long = 0L,
    val lastCrashSummary: String = "",
    val lastErrorTimestampMs: Long = 0L,
    val lastErrorSource: String = "",
    val lastErrorMessage: String = ""
) {
    val totalIpcCalls: Int
        get() = ipcSuccessCount + ipcFailureCount + ipcTimeoutCount

    val ipcSuccessRatePercent: Int
        get() = if (totalIpcCalls <= 0) 100 else ((ipcSuccessCount * 100) / totalIpcCalls).coerceIn(0, 100)

    val grade: StabilityGrade
        get() = when {
            persistedCrashCount > 0 || ipcTimeoutCount >= 2 || ipcSuccessRatePercent < 80 || scanErrorCount >= 3 ->
                StabilityGrade.DEGRADED
            ipcFailureCount > 0 || shizukuDisconnectCount > 0 || ipcTimeoutCount == 1 || ipcSuccessRatePercent < 95 ->
                StabilityGrade.GOOD
            else -> StabilityGrade.EXCELLENT
        }

    fun formatUptime(nowMs: Long = System.currentTimeMillis()): String {
        val elapsedMin = ((nowMs - sessionStartedAtMs).coerceAtLeast(0L)) / 60_000L
        val hours = elapsedMin / 60L
        val mins = elapsedMin % 60L
        return if (hours > 0L) "${hours}h ${mins}m" else "${mins}m"
    }

    fun buildDiagnosticReport(
        deviceModel: String,
        osLabel: String,
        androidLabel: String,
        appVersion: String = BuildConfig.VERSION_NAME
    ): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return buildString {
            appendLine("=== PixelGuard Stability Report ===")
            appendLine("App: v$appVersion (${BuildConfig.VERSION_CODE})")
            appendLine("Device: $deviceModel | $osLabel | $androidLabel")
            appendLine("Grade: ${grade.name} (${grade.labelZh})")
            appendLine("Session Uptime: ${formatUptime()}")
            appendLine("IPC: $ipcSuccessRatePercent% ($ipcSuccessCount ok / $ipcFailureCount err / $ipcTimeoutCount timeout)")
            appendLine("IPC Latency: avg ${avgIpcLatencyMs}ms / max ${maxIpcLatencyMs}ms")
            appendLine("Shizuku: $shizukuDisconnectCount disconnects / $shizukuReconnectCount reconnects")
            appendLine("Scans: $scanSuccessCount ok / $scanSkippedBusyCount skipped-busy / $scanErrorCount err")
            appendLine("Crashes: $persistedCrashCount")
            if (lastCrashSummary.isNotBlank()) {
                val ts = if (lastCrashTimestampMs > 0L) fmt.format(Date(lastCrashTimestampMs)) else "-"
                appendLine("Last Crash [$ts]: $lastCrashSummary")
            }
            if (lastErrorMessage.isNotBlank()) {
                val ts = if (lastErrorTimestampMs > 0L) fmt.format(Date(lastErrorTimestampMs)) else "-"
                appendLine("Last Error [$ts] ($lastErrorSource): $lastErrorMessage")
            }
        }.trim()
    }
}

/**
 * Lightweight, zero-overhead runtime stability telemetry tracker with crash-safe persistence.
 * Safe to instantiate without a Context in pure JVM unit tests (prefs = null).
 */
class StabilityTracker(
    private val prefs: SharedPreferences? = null,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        private const val PREFS_NAME = "pixelguard_stability_prefs"
        private const val KEY_CRASH_COUNT = "crash_count"
        private const val KEY_LAST_CRASH_TS = "last_crash_ts"
        private const val KEY_LAST_CRASH_SUMMARY = "last_crash_summary"

        fun create(context: Context): StabilityTracker {
            val sp = runCatching {
                context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }.getOrNull()
            return StabilityTracker(sp)
        }
    }

    private val lock = Any()
    private var totalLatencyMs: Long = 0L
    private var latencySamples: Int = 0
    private var previousUncaughtHandler: Thread.UncaughtExceptionHandler? = null

    private val _snapshot = MutableStateFlow(
        StabilitySnapshot(
            sessionStartedAtMs = clockMs(),
            persistedCrashCount = prefs?.getInt(KEY_CRASH_COUNT, 0) ?: 0,
            lastCrashTimestampMs = prefs?.getLong(KEY_LAST_CRASH_TS, 0L) ?: 0L,
            lastCrashSummary = prefs?.getString(KEY_LAST_CRASH_SUMMARY, "").orEmpty()
        )
    )
    val snapshot: StateFlow<StabilitySnapshot> = _snapshot.asStateFlow()

    fun installCrashHandler() {
        synchronized(lock) {
            if (previousUncaughtHandler != null) return
            val existing = Thread.getDefaultUncaughtExceptionHandler()
            previousUncaughtHandler = existing
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching { recordUncaughtCrash(thread.name, throwable) }
                existing?.uncaughtException(thread, throwable)
            }
        }
    }

    fun recordUncaughtCrash(threadName: String, throwable: Throwable) {
        synchronized(lock) {
            val now = clockMs()
            val topFrame = throwable.stackTrace.firstOrNull()?.let {
                "${it.className.substringAfterLast('.')}:${it.lineNumber}"
            } ?: "unknown"
            val summary = "${throwable.javaClass.simpleName}: ${throwable.message.orEmpty().take(120)} @ $topFrame [$threadName]"
            val nextCount = _snapshot.value.persistedCrashCount + 1
            prefs?.edit()
                ?.putInt(KEY_CRASH_COUNT, nextCount)
                ?.putLong(KEY_LAST_CRASH_TS, now)
                ?.putString(KEY_LAST_CRASH_SUMMARY, summary)
                ?.commit() // synchronous commit required before process exits
            _snapshot.value = _snapshot.value.copy(
                persistedCrashCount = nextCount,
                lastCrashTimestampMs = now,
                lastCrashSummary = summary
            )
        }
    }

    fun recordIpcCall(success: Boolean, latencyMs: Long, timedOut: Boolean = false, errorMessage: String? = null) {
        synchronized(lock) {
            val cur = _snapshot.value
            val clampedLat = latencyMs.coerceIn(0L, 60_000L)
            totalLatencyMs += clampedLat
            latencySamples += 1
            val avg = totalLatencyMs / latencySamples
            val max = maxOf(cur.maxIpcLatencyMs, clampedLat)
            val now = clockMs()
            _snapshot.value = cur.copy(
                ipcSuccessCount = cur.ipcSuccessCount + if (success) 1 else 0,
                ipcFailureCount = cur.ipcFailureCount + if (!success && !timedOut) 1 else 0,
                ipcTimeoutCount = cur.ipcTimeoutCount + if (timedOut) 1 else 0,
                avgIpcLatencyMs = avg,
                maxIpcLatencyMs = max,
                lastErrorTimestampMs = if (!success) now else cur.lastErrorTimestampMs,
                lastErrorSource = if (!success) "Shizuku IPC" else cur.lastErrorSource,
                lastErrorMessage = if (!success) {
                    errorMessage?.take(160) ?: if (timedOut) "IPC timeout" else "IPC failed"
                } else {
                    cur.lastErrorMessage
                }
            )
        }
    }

    fun recordShizukuDisconnect(reason: String) {
        synchronized(lock) {
            val cur = _snapshot.value
            _snapshot.value = cur.copy(
                shizukuDisconnectCount = cur.shizukuDisconnectCount + 1,
                lastErrorTimestampMs = clockMs(),
                lastErrorSource = "Shizuku Binder",
                lastErrorMessage = reason.take(160)
            )
        }
    }

    fun recordShizukuReconnect() {
        synchronized(lock) {
            val cur = _snapshot.value
            _snapshot.value = cur.copy(
                shizukuReconnectCount = cur.shizukuReconnectCount + 1
            )
        }
    }

    fun recordScanResult(success: Boolean, skippedBusy: Boolean = false, errorMessage: String? = null) {
        synchronized(lock) {
            val cur = _snapshot.value
            _snapshot.value = cur.copy(
                scanSuccessCount = cur.scanSuccessCount + if (success && !skippedBusy) 1 else 0,
                scanSkippedBusyCount = cur.scanSkippedBusyCount + if (skippedBusy) 1 else 0,
                scanErrorCount = cur.scanErrorCount + if (!success) 1 else 0,
                lastErrorTimestampMs = if (!success) clockMs() else cur.lastErrorTimestampMs,
                lastErrorSource = if (!success) "FullScan" else cur.lastErrorSource,
                lastErrorMessage = if (!success) errorMessage?.take(160).orEmpty() else cur.lastErrorMessage
            )
        }
    }

    fun recordHandledError(source: String, throwable: Throwable) {
        synchronized(lock) {
            val cur = _snapshot.value
            val msg = "${throwable.javaClass.simpleName}: ${throwable.message.orEmpty().take(120)}"
            _snapshot.value = cur.copy(
                lastErrorTimestampMs = clockMs(),
                lastErrorSource = source,
                lastErrorMessage = msg
            )
        }
    }

    fun resetStats() {
        synchronized(lock) {
            totalLatencyMs = 0L
            latencySamples = 0
            prefs?.edit()
                ?.remove(KEY_CRASH_COUNT)
                ?.remove(KEY_LAST_CRASH_TS)
                ?.remove(KEY_LAST_CRASH_SUMMARY)
                ?.apply()
            _snapshot.value = StabilitySnapshot(sessionStartedAtMs = clockMs())
        }
    }
}
