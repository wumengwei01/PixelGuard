package com.pixelguard.core.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.pixelguard.BuildConfig
import com.pixelguard.core.model.ExecTrack
import com.pixelguard.core.model.PackageRuntimeTelemetry
import com.pixelguard.core.model.PrivilegedCommandResult
import com.pixelguard.core.model.ShizukuConnectionState
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.shizuku.IPixelGuardService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * Manages Shizuku binder lifecycle, runtime permission checks, and remote UserService IPC.
 */
class ShizukuBridge(private val context: Context) : PrivilegedExecutor {

    companion object {
        const val SHIZUKU_MANAGER_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE_SHIZUKU = 2026
    }

    private val _connectionState = MutableStateFlow(ShizukuConnectionState())
    override val connectionState: StateFlow<ShizukuConnectionState> = _connectionState.asStateFlow()

    @Volatile
    private var remoteService: IPixelGuardService? = null

    private var listenersRegistered = false

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, PixelGuardUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shizuku_priv")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service != null && service.pingBinder()) {
                val aidl = IPixelGuardService.Stub.asInterface(service)
                remoteService = aidl
                val uid = runCatching { aidl.uid }.getOrDefault(-1)
                _connectionState.value = _connectionState.value.copy(
                    isInstalled = true,
                    isBinderAlive = true,
                    isPermissionGranted = true,
                    isUserServiceBound = true,
                    serverUid = uid,
                    statusMessage = "Shizuku 已連線 (UID $uid)"
                )
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remoteService = null
            _connectionState.value = _connectionState.value.copy(
                isUserServiceBound = false,
                statusMessage = "Shizuku 特權服務已中斷"
            )
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshConnectionState()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        remoteService = null
        _connectionState.value = ShizukuConnectionState(
            isInstalled = isShizukuInstalled(),
            isBinderAlive = false,
            isPermissionGranted = false,
            isUserServiceBound = false,
            serverUid = -1,
            statusMessage = "Shizuku 服務已停止（若剛重開機請重新啟動無線偵錯）"
        )
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE_SHIZUKU) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    bindRemoteUserService()
                }
                refreshConnectionState()
            }
        }

    fun registerLifecycleListeners() {
        if (listenersRegistered) return
        listenersRegistered = true
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)
        refreshConnectionState()
    }

    fun unregisterLifecycleListeners() {
        if (!listenersRegistered) return
        listenersRegistered = false
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        runCatching {
            if (Shizuku.pingBinder()) {
                Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
            }
        }
        remoteService = null
    }

    @Volatile
    private var lastBindAttemptMs: Long = 0L

    @Volatile
    private var lastBindError: String? = null

    override fun refreshConnectionState() {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val installed = isShizukuInstalled()

        if (!alive) {
            remoteService = null
            lastBindAttemptMs = 0L
            _connectionState.value = ShizukuConnectionState(
                isInstalled = installed,
                isBinderAlive = false,
                statusMessage = if (installed) {
                    "Shizuku 尚未啟動（請在 Shizuku 內確認顯示「Shizuku 正在執行」）"
                } else {
                    "尚未偵測到 Shizuku 服務（請安裝 Shizuku 並以無線偵錯啟動）"
                }
            )
            return
        }

        val granted = runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        if (granted) {
            val bound = remoteService?.asBinder()?.pingBinder() == true
            if (!bound) {
                val now = System.currentTimeMillis()
                if (now - lastBindAttemptMs > 4_000L) {
                    lastBindAttemptMs = now
                    bindRemoteUserService()
                }
            }
            val boundNow = remoteService?.asBinder()?.pingBinder() == true
            val uid = if (boundNow) {
                runCatching { remoteService?.uid ?: -1 }.getOrDefault(-1)
            } else {
                runCatching { Shizuku.getUid() }.getOrDefault(-1)
            }
            val errSuffix = lastBindError?.let { "（$it）" } ?: ""
            _connectionState.value = ShizukuConnectionState(
                isInstalled = true,
                isBinderAlive = true,
                isPermissionGranted = true,
                isUserServiceBound = boundNow,
                serverUid = uid,
                statusMessage = if (boundNow) {
                    "Shizuku 已連線 (UID $uid)"
                } else {
                    "已取得授權，正在綁定特權服務...$errSuffix"
                }
            )
        } else {
            _connectionState.value = ShizukuConnectionState(
                isInstalled = true,
                isBinderAlive = true,
                isPermissionGranted = false,
                isUserServiceBound = false,
                serverUid = runCatching { Shizuku.getUid() }.getOrDefault(-1),
                statusMessage = "已連線至 Shizuku，請點擊「授權 Shizuku」完成權限授予"
            )
        }
    }

    override fun requestPermission() {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) {
            refreshConnectionState()
            return
        }
        val granted = runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        if (granted) {
            lastBindAttemptMs = System.currentTimeMillis()
            bindRemoteUserService()
            refreshConnectionState()
        } else {
            runCatching { Shizuku.requestPermission(REQUEST_CODE_SHIZUKU) }
                .onFailure { err ->
                    lastBindError = err.message ?: err.javaClass.simpleName
                    refreshConnectionState()
                }
        }
    }

    private fun bindRemoteUserService() {
        runCatching {
            lastBindError = null
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        }.onFailure { err ->
            lastBindError = err.message ?: err.javaClass.simpleName
        }
    }

    private fun isShizukuInstalled(): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(SHIZUKU_MANAGER_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    private suspend inline fun <T> withService(
        fallback: T,
        crossinline block: (IPixelGuardService) -> T
    ): T = withContext(Dispatchers.IO) {
        val svc = remoteService
        if (svc == null || !svc.asBinder().pingBinder()) {
            return@withContext fallback
        }
        runCatching { block(svc) }.getOrDefault(fallback)
    }

    private fun parseExecResult(raw: String): PrivilegedCommandResult {
        return when {
            raw == "BINDER_OK" -> PrivilegedCommandResult(true, ExecTrack.BINDER, raw)
            raw == "SHELL_OK" -> PrivilegedCommandResult(true, ExecTrack.SHELL_FALLBACK, raw)
            raw.startsWith("ERR:") -> PrivilegedCommandResult(false, ExecTrack.FAILED, raw, raw.removePrefix("ERR:"))
            raw.isEmpty() -> PrivilegedCommandResult(false, ExecTrack.FAILED, "", "Shizuku UserService 未連線")
            else -> PrivilegedCommandResult(true, ExecTrack.SHELL_FALLBACK, raw)
        }
    }

    override suspend fun forceStopPackage(packageName: String, userId: Int): PrivilegedCommandResult {
        val raw = withService("") { it.forceStopPackage(packageName, userId) }
        return parseExecResult(raw)
    }

    override suspend fun forceStopAndLockPackage(packageName: String, userId: Int): PrivilegedCommandResult {
        val raw = withService("") { it.forceStopAndLockPackage(packageName, userId) }
        return parseExecResult(raw)
    }

    override suspend fun setBackgroundRestricted(
        packageName: String,
        restricted: Boolean,
        userId: Int
    ): PrivilegedCommandResult {
        val raw = withService("") { it.setBackgroundRestricted(packageName, userId, restricted) }
        return parseExecResult(raw)
    }

    override suspend fun setWakeLockRestricted(
        packageName: String,
        restricted: Boolean,
        userId: Int
    ): PrivilegedCommandResult {
        val raw = withService("") { it.setWakeLockRestricted(packageName, userId, restricted) }
        return parseExecResult(raw)
    }

    override suspend fun getBackgroundRestricted(packageName: String, userId: Int): Boolean? {
        val raw = withService("") { it.getBackgroundRestrictionMode(packageName, userId) }
        if (raw.isBlank() || raw.startsWith("ERR:")) return null
        return raw.contains("ignore", ignoreCase = true) || raw.contains("deny", ignoreCase = true)
    }

    override suspend fun setStandbyBucket(
        packageName: String,
        bucket: StandbyBucket,
        userId: Int
    ): PrivilegedCommandResult {
        val raw = withService("") { it.setStandbyBucket(packageName, userId, bucket.cliName) }
        return parseExecResult(raw)
    }

    override suspend fun getStandbyBucket(packageName: String, userId: Int): StandbyBucket? {
        val raw = withService("") { it.getStandbyBucket(packageName, userId) }
        if (raw.isBlank() || raw.startsWith("ERR:")) return null
        return StandbyBucket.fromCliOrCode(raw)
    }

    override suspend fun setSystemLowPowerMode(enabled: Boolean): PrivilegedCommandResult {
        val raw = withService("") { it.setLowPowerMode(enabled) }
        return parseExecResult(raw)
    }

    override suspend fun setPeakRefreshRate(hz: Float?): PrivilegedCommandResult {
        val raw = withService("") { it.setPeakRefreshRate(hz ?: -1f) }
        return parseExecResult(raw)
    }

    override suspend fun getPeakRefreshRate(): Float? {
        val raw = withService("") { it.getPeakRefreshRate() }
        return raw.toFloatOrNull()
    }

    override suspend fun getTopResumedPackage(): String? {
        val raw = withService("") { it.topResumedPackage }
        if (raw.isBlank()) return null
        return DumpsysParser.parseTopResumedPackage(raw)
    }

    override suspend fun scanRuntimeTelemetry(): Map<String, PackageRuntimeTelemetry> {
        return withService(emptyMap()) { svc ->
            val procs = svc.dumpProcesses()
            val svcs = svc.dumpServices()
            val alarms = svc.dumpAlarms()
            val power = svc.dumpPower()
            DumpsysParser.combine(procs, svcs, alarms, power)
        }
    }

    override suspend fun killAllBackgroundProcesses(): PrivilegedCommandResult {
        val raw = withService("") { it.killAllBackgroundProcesses() }
        return parseExecResult(raw)
    }

    override suspend fun sendTrimMemory(packageName: String, level: String): PrivilegedCommandResult {
        val raw = withService("") { it.sendTrimMemory(packageName, level) }
        return parseExecResult(raw)
    }

    override suspend fun readProcMemInfo(): String {
        return withService("") { it.readProcMemInfo() }
    }
}
