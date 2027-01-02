package com.pixelguard

import com.pixelguard.core.data.AppPolicyDao
import com.pixelguard.core.data.AppPolicyEntity
import com.pixelguard.core.model.ExecTrack
import com.pixelguard.core.model.PackageRuntimeTelemetry
import com.pixelguard.core.model.PrivilegedCommandResult
import com.pixelguard.core.model.ShizukuConnectionState
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.core.shizuku.PrivilegedExecutor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

open class FakePrivilegedExecutor : PrivilegedExecutor {
    override val connectionState: StateFlow<ShizukuConnectionState> =
        MutableStateFlow(
            ShizukuConnectionState(
                isInstalled = true,
                isBinderAlive = true,
                isPermissionGranted = true,
                isUserServiceBound = true,
                serverUid = 2000
            )
        )

    var topResumedPkg: String? = null
    var forceStopTrack: ExecTrack = ExecTrack.BINDER
    val stoppedPackages = mutableListOf<String>()
    val lockedPackages = mutableListOf<String>()
    val trimmedPackages = mutableListOf<Pair<String, String>>()
    var killAllCount: Int = 0
    var fakeProcMemInfo: String = ""
    val bgRestrictions = mutableMapOf<String, Boolean>()
    val wakeLockRestrictions = mutableMapOf<String, Boolean>()
    val buckets = mutableMapOf<String, StandbyBucket>()
    var lowPowerEnabled: Boolean? = null
    var peakRefreshRateHz: Float? = 120f

    override fun refreshConnectionState() {}
    override fun requestPermission() {}

    override suspend fun forceStopPackage(packageName: String, userId: Int): PrivilegedCommandResult {
        stoppedPackages.add(packageName)
        return PrivilegedCommandResult(success = true, track = forceStopTrack)
    }

    override suspend fun forceStopAndLockPackage(packageName: String, userId: Int): PrivilegedCommandResult {
        bgRestrictions[packageName] = true
        wakeLockRestrictions[packageName] = true
        buckets[packageName] = StandbyBucket.RESTRICTED
        stoppedPackages.add(packageName)
        lockedPackages.add(packageName)
        return PrivilegedCommandResult(success = true, track = forceStopTrack)
    }

    override suspend fun setBackgroundRestricted(
        packageName: String,
        restricted: Boolean,
        userId: Int
    ): PrivilegedCommandResult {
        bgRestrictions[packageName] = restricted
        return PrivilegedCommandResult(success = true, track = ExecTrack.SHELL_FALLBACK)
    }

    override suspend fun setWakeLockRestricted(
        packageName: String,
        restricted: Boolean,
        userId: Int
    ): PrivilegedCommandResult {
        wakeLockRestrictions[packageName] = restricted
        return PrivilegedCommandResult(success = true, track = ExecTrack.SHELL_FALLBACK)
    }

    override suspend fun getBackgroundRestricted(packageName: String, userId: Int): Boolean? =
        bgRestrictions[packageName] ?: false

    override suspend fun setStandbyBucket(
        packageName: String,
        bucket: StandbyBucket,
        userId: Int
    ): PrivilegedCommandResult {
        buckets[packageName] = bucket
        return PrivilegedCommandResult(success = true, track = ExecTrack.BINDER)
    }

    override suspend fun getStandbyBucket(packageName: String, userId: Int): StandbyBucket? =
        buckets[packageName] ?: StandbyBucket.WORKING_SET

    override suspend fun setSystemLowPowerMode(enabled: Boolean): PrivilegedCommandResult {
        lowPowerEnabled = enabled
        return PrivilegedCommandResult(success = true, track = ExecTrack.SHELL_FALLBACK)
    }

    override suspend fun setPeakRefreshRate(hz: Float?): PrivilegedCommandResult {
        peakRefreshRateHz = hz
        return PrivilegedCommandResult(success = true, track = ExecTrack.SHELL_FALLBACK)
    }

    override suspend fun getPeakRefreshRate(): Float? = peakRefreshRateHz

    override suspend fun getTopResumedPackage(): String? = topResumedPkg

    override suspend fun scanRuntimeTelemetry(): Map<String, PackageRuntimeTelemetry> = emptyMap()

    override suspend fun killAllBackgroundProcesses(): PrivilegedCommandResult {
        killAllCount++
        return PrivilegedCommandResult(success = true, track = ExecTrack.BINDER)
    }

    override suspend fun sendTrimMemory(packageName: String, level: String): PrivilegedCommandResult {
        trimmedPackages.add(packageName to level)
        return PrivilegedCommandResult(success = true, track = ExecTrack.SHELL_FALLBACK)
    }

    override suspend fun readProcMemInfo(): String = fakeProcMemInfo

    var fakeHyperOsPowerState: com.pixelguard.core.model.HyperOsPowerState =
        com.pixelguard.core.model.HyperOsPowerState()
    var lastSetHyperOsMode: com.pixelguard.core.model.HyperOsPowerMode? = null

    override suspend fun readHyperOsPowerState(): com.pixelguard.core.model.HyperOsPowerState =
        fakeHyperOsPowerState

    override suspend fun setHyperOsPowerMode(
        mode: com.pixelguard.core.model.HyperOsPowerMode
    ): PrivilegedCommandResult {
        lastSetHyperOsMode = mode
        fakeHyperOsPowerState = fakeHyperOsPowerState.copy(powerMode = mode)
        return PrivilegedCommandResult(success = true, track = ExecTrack.SHELL_FALLBACK)
    }
}

class InMemoryAppPolicyDao : AppPolicyDao {
    private val map = MutableStateFlow<Map<String, AppPolicyEntity>>(emptyMap())

    override fun observeAll(): Flow<List<AppPolicyEntity>> = map.map { it.values.toList() }
    override suspend fun getAll(): List<AppPolicyEntity> = map.value.values.toList()
    override suspend fun getByPackage(pkg: String): AppPolicyEntity? = map.value[pkg]
    override suspend fun getAllModified(): List<AppPolicyEntity> =
        map.value.values.filter { it.modifiedByPixelGuard }

    override suspend fun getAllLocked(): List<AppPolicyEntity> =
        map.value.values.filter { it.isDeepLocked }

    override suspend fun upsert(entity: AppPolicyEntity) {
        map.value = map.value + (entity.packageName to entity)
    }

    override suspend fun upsertAll(entities: List<AppPolicyEntity>) {
        map.value = map.value + entities.associateBy { it.packageName }
    }
}
