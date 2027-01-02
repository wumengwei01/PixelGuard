package com.pixelguard.core.shizuku

import com.pixelguard.core.model.HyperOsPowerMode
import com.pixelguard.core.model.HyperOsPowerState
import com.pixelguard.core.model.PackageRuntimeTelemetry
import com.pixelguard.core.model.PrivilegedCommandResult
import com.pixelguard.core.model.ShizukuConnectionState
import com.pixelguard.core.model.StandbyBucket
import kotlinx.coroutines.flow.StateFlow

/**
 * Abstraction over Shizuku privileged operations so domain engines stay pure and unit-testable.
 */
interface PrivilegedExecutor {
    val connectionState: StateFlow<ShizukuConnectionState>

    fun refreshConnectionState()
    fun requestPermission()

    suspend fun forceStopPackage(packageName: String, userId: Int = 0): PrivilegedCommandResult
    suspend fun forceStopAndLockPackage(packageName: String, userId: Int = 0): PrivilegedCommandResult
    suspend fun setBackgroundRestricted(
        packageName: String,
        restricted: Boolean,
        userId: Int = 0
    ): PrivilegedCommandResult

    suspend fun setWakeLockRestricted(
        packageName: String,
        restricted: Boolean,
        userId: Int = 0
    ): PrivilegedCommandResult

    suspend fun getBackgroundRestricted(packageName: String, userId: Int = 0): Boolean?

    suspend fun setStandbyBucket(
        packageName: String,
        bucket: StandbyBucket,
        userId: Int = 0
    ): PrivilegedCommandResult

    suspend fun getStandbyBucket(packageName: String, userId: Int = 0): StandbyBucket?

    suspend fun setSystemLowPowerMode(enabled: Boolean): PrivilegedCommandResult
    suspend fun setPeakRefreshRate(hz: Float?): PrivilegedCommandResult
    suspend fun getPeakRefreshRate(): Float?

    suspend fun getTopResumedPackage(): String?
    suspend fun scanRuntimeTelemetry(): Map<String, PackageRuntimeTelemetry>

    suspend fun killAllBackgroundProcesses(): PrivilegedCommandResult
    suspend fun sendTrimMemory(packageName: String, level: String = "COMPLETE"): PrivilegedCommandResult
    suspend fun readProcMemInfo(): String

    suspend fun readHyperOsPowerState(): HyperOsPowerState
    suspend fun setHyperOsPowerMode(mode: HyperOsPowerMode): PrivilegedCommandResult
}
