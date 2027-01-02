package com.pixelguard.core.domain

import com.pixelguard.core.data.ActionAuditEntity
import com.pixelguard.core.data.AutomationRuleEntity
import com.pixelguard.core.data.DeviceTelemetrySource
import com.pixelguard.core.data.PixelGuardDatabase
import com.pixelguard.core.data.PixelGuardPreferences
import com.pixelguard.core.data.PowerSnapshotEntity
import com.pixelguard.core.data.PreferencesRepository
import com.pixelguard.core.model.AuditLogEntry
import com.pixelguard.core.model.AuditSource
import com.pixelguard.core.model.AutomationRule
import com.pixelguard.core.model.BatteryTelemetry
import com.pixelguard.core.model.CapabilityCheck
import com.pixelguard.core.model.DeviceProfile
import com.pixelguard.core.model.KillMode
import com.pixelguard.core.model.KillReport
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.MemoryCleanMode
import com.pixelguard.core.model.MemoryCleanReport
import com.pixelguard.core.model.MemoryTelemetry
import com.pixelguard.core.model.PowerSamplePoint
import com.pixelguard.core.model.ProcessState
import com.pixelguard.core.model.ShizukuConnectionState
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.core.model.TriggerType
import com.pixelguard.core.ota.OtaCheckStatus
import com.pixelguard.core.ota.OtaDownloadState
import com.pixelguard.core.ota.OtaReleaseInfo
import com.pixelguard.core.ota.OtaUpdateManager
import com.pixelguard.core.shizuku.PrivilegedExecutor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar

class PixelGuardRepository(
    private val db: PixelGuardDatabase,
    private val prefsRepo: PreferencesRepository,
    private val telemetrySource: DeviceTelemetrySource,
    private val executor: PrivilegedExecutor,
    private val otaManager: OtaUpdateManager,
    private val safetyGuard: SafetyWhitelistGuard,
    private val smartKillEngine: SmartKillEngine,
    private val memoryCleanerEngine: MemoryCleanerEngine,
    private val policyEngine: BackgroundPolicyEngine,
    private val automationEngine: AutomationRuleEngine,
    private val voltageGuardEngine: VoltageGuardEngine,
    private val autoDrainGuardEngine: AutoDrainGuardEngine = AutoDrainGuardEngine(smartKillEngine),
    private val stabilityTracker: com.pixelguard.core.system.StabilityTracker = com.pixelguard.core.system.StabilityTracker(),
    private val onVoltageAlertNotification: (title: String?, body: String?, dismiss: Boolean) -> Unit = { _, _, _ -> },
    private val onAutoDrainNotification: (title: String, body: String) -> Unit = { _, _ -> },
    private val onScheduleAutoDrainConfirmProbe: () -> Unit = {}
) {
    val deviceProfile: DeviceProfile = telemetrySource.readDeviceProfile()
    val shizukuState: StateFlow<ShizukuConnectionState> = executor.connectionState
    val preferences: Flow<PixelGuardPreferences> = prefsRepo.preferences
    val stabilitySnapshot: StateFlow<com.pixelguard.core.system.StabilitySnapshot> = stabilityTracker.snapshot
    val autoDrainGuardState: StateFlow<AutoDrainGuardState> = autoDrainGuardEngine.state

    private val scanMutex = Mutex()
    private val actionMutex = Mutex()
    private val otaDownloadMutex = Mutex()

    private val _batteryTelemetry = MutableStateFlow(telemetrySource.readBatteryTelemetry())
    val batteryTelemetry: StateFlow<BatteryTelemetry> = _batteryTelemetry.asStateFlow()

    private val _hyperOsPowerState = MutableStateFlow(
        com.pixelguard.core.model.HyperOsPowerState(
            hyperOsVersionName = deviceProfile.hyperOsVersionName,
            hyperOsMajorVersion = deviceProfile.hyperOsMajorVersion
        )
    )
    val hyperOsPowerState: StateFlow<com.pixelguard.core.model.HyperOsPowerState> = _hyperOsPowerState.asStateFlow()

    private val _voltageGuardOutcome = MutableStateFlow(VoltageGuardOutcome())
    val voltageGuardOutcome: StateFlow<VoltageGuardOutcome> = _voltageGuardOutcome.asStateFlow()

    private val _memoryTelemetry = MutableStateFlow(telemetrySource.readMemoryTelemetry())
    val memoryTelemetry: StateFlow<MemoryTelemetry> = _memoryTelemetry.asStateFlow()

    private val _lastMemoryCleanReport = MutableStateFlow<MemoryCleanReport?>(null)
    val lastMemoryCleanReport: StateFlow<MemoryCleanReport?> = _lastMemoryCleanReport.asStateFlow()

    private val _otaCheckStatus = MutableStateFlow<OtaCheckStatus>(OtaCheckStatus.Idle)
    val otaCheckStatus: StateFlow<OtaCheckStatus> = _otaCheckStatus.asStateFlow()

    private val _otaDownloadState = MutableStateFlow<OtaDownloadState>(OtaDownloadState.Idle)
    val otaDownloadState: StateFlow<OtaDownloadState> = _otaDownloadState.asStateFlow()

    private val _managedApps = MutableStateFlow<List<ManagedAppInfo>>(emptyList())
    val managedApps: StateFlow<List<ManagedAppInfo>> = _managedApps.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    val rules: Flow<List<AutomationRule>> = db.automationRuleDao()
        .observeAll()
        .map { list -> list.map { it.toDomain() } }

    val auditLogs: Flow<List<AuditLogEntry>> = db.actionAuditDao()
        .observeRecent(60)
        .map { list -> list.map { it.toDomain() } }

    val powerHistory: Flow<List<PowerSamplePoint>> = db.powerSnapshotDao()
        .observeRecent(120)
        .map { list -> list.reversed().map { it.toSamplePoint() } }

    fun resetStabilityStats() = stabilityTracker.resetStats()

    fun recordUiHandledError(source: String, throwable: Throwable) =
        stabilityTracker.recordHandledError(source, throwable)

    suspend fun initializeDefaults() = withContext(Dispatchers.IO) {
        val defaultEntities = AutomationRuleEngine.defaultRules()
            .map { AutomationRuleEntity.fromDomain(it) }
        db.automationRuleDao().insertDefaults(defaultEntities)
        ensureBatterySessionInitialized(_batteryTelemetry.value)
    }

    private suspend fun ensureBatterySessionInitialized(battery: BatteryTelemetry) {
        runCatching {
            val prefs = prefsRepo.current()
            if (prefs.batterySessionStartMs <= 0L || prefs.batterySessionStartLevel !in 0..100) {
                prefsRepo.updateBatterySession(
                    startMs = System.currentTimeMillis(),
                    startLevel = battery.levelPercent
                )
            }
        }
    }

    fun refreshShizuku() = executor.refreshConnectionState()

    fun requestShizukuPermission() = executor.requestPermission()

    fun refreshBatteryOnly(): BatteryTelemetry {
        val reading = telemetrySource.readBatteryTelemetry()
        _batteryTelemetry.value = reading
        return reading
    }

    suspend fun refreshHyperOsPowerState(): com.pixelguard.core.model.HyperOsPowerState = withContext(Dispatchers.IO) {
        val prev = _hyperOsPowerState.value
        if (!executor.connectionState.value.isReady) {
            return@withContext prev
        }
        val fetched = runCatching { executor.readHyperOsPowerState() }.getOrNull() ?: return@withContext prev
        val merged = fetched.copy(
            hyperOsVersionName = fetched.hyperOsVersionName.ifBlank { deviceProfile.hyperOsVersionName },
            hyperOsMajorVersion = if (fetched.hyperOsMajorVersion > 0) fetched.hyperOsMajorVersion else deviceProfile.hyperOsMajorVersion,
            settingsWriteBlocked = prev.settingsWriteBlocked
        )
        _hyperOsPowerState.value = merged
        merged
    }

    suspend fun refreshMemoryOnly(): MemoryTelemetry = withContext(Dispatchers.IO) {
        val procMem = if (executor.connectionState.value.isReady) {
            executor.readProcMemInfo().takeIf { it.isNotBlank() }
        } else {
            null
        }
        val reading = telemetrySource.readMemoryTelemetry(procMem)
        _memoryTelemetry.value = reading
        reading
    }

    suspend fun refreshFullScan(
        recordSnapshot: Boolean = true,
        skipIfBusy: Boolean = false
    ): List<ManagedAppInfo> = withContext(Dispatchers.IO) {
        if (skipIfBusy) {
            if (!scanMutex.tryLock()) {
                stabilityTracker.recordScanResult(success = true, skippedBusy = true)
                return@withContext _managedApps.value
            }
        } else {
            scanMutex.lock()
        }
        try {
            _isScanning.value = true
            val battery = refreshBatteryOnly()
            ensureBatterySessionInitialized(battery)
            refreshMemoryOnly()
            refreshHyperOsPowerState()
            val installed = telemetrySource.getInstalledApps(includeSystem = false)
            val policies = runCatching { db.appPolicyDao().getAll() }
                .getOrDefault(emptyList())
                .associateBy { it.packageName }
            val runtimeMap = if (executor.connectionState.value.isReady) {
                executor.scanRuntimeTelemetry()
            } else {
                emptyMap()
            }
            val topForeground = if (executor.connectionState.value.isReady) {
                executor.getTopResumedPackage()
            } else {
                null
            }

            val merged = installed.map { meta ->
                val policy = policies[meta.packageName]
                val runtime = runtimeMap[meta.packageName]
                val whitelist = safetyGuard.resolveWhitelistLevel(
                    meta.packageName,
                    policy?.userWhitelistOverride
                )
                val bucket = policy?.targetBucket
                    ?.let { runCatching { StandbyBucket.valueOf(it) }.getOrNull() }
                    ?: StandbyBucket.WORKING_SET

                val procState = when {
                    !executor.connectionState.value.isReady -> ProcessState.UNKNOWN
                    runtime == null -> ProcessState.STOPPED
                    else -> runtime.processState
                }

                val note = buildString {
                    when {
                        meta.packageName == topForeground -> append("目前前景使用中")
                        policy?.isDeepLocked == true && procState == ProcessState.STOPPED ->
                            append("已深度強停並鎖定背景與 WakeLock")
                        runtime?.hasPartialWakeLock == true -> append("持有 Partial WakeLock")
                        (runtime?.runningServicesCount ?: 0) > 0 ->
                            append("${runtime?.runningServicesCount} 個活躍背景服務")
                        procState == ProcessState.CACHED_FROZEN ->
                            append("系統快取凍結中")
                        procState == ProcessState.STOPPED -> append("目前未執行")
                        else -> append("待 Shizuku 掃描背景狀態")
                    }
                }

                ManagedAppInfo(
                    packageName = meta.packageName,
                    appName = meta.appName,
                    category = meta.category,
                    isSystemApp = meta.isSystemApp,
                    processState = procState,
                    isFrozenByOs = runtime?.isFrozen == true,
                    hasActiveWakeLock = runtime?.hasPartialWakeLock == true,
                    alarmWakeupCount = runtime?.alarmWakeups ?: 0,
                    backgroundRestricted = policy?.bgRestricted == true,
                    wakeLockRestricted = policy?.wakeLockRestricted == true,
                    isDeepLocked = policy?.isDeepLocked == true,
                    standbyBucket = bucket,
                    whitelistLevel = whitelist,
                    isForeground = meta.packageName == topForeground,
                    statusNote = note
                )
            }.sortedWith(
                compareByDescending<ManagedAppInfo> { it.drainScore }
                    .thenBy { it.appName.lowercase() }
            )

            _managedApps.value = merged

            if (recordSnapshot) {
                runCatching {
                    val activeBgApps = merged.filter {
                        it.processState == ProcessState.RUNNING_BACKGROUND && !it.isProtected
                    }
                    val topDrainer = activeBgApps.maxByOrNull { it.drainScore }
                        ?: merged.firstOrNull { !it.isProtected && it.drainScore > 0 }
                    val dischargeMa = if (battery.isCharging) 0 else kotlin.math.abs(battery.currentNowMa)
                    db.powerSnapshotDao().insert(
                        PowerSnapshotEntity(
                            timestampMs = battery.timestampMs,
                            batteryLevel = battery.levelPercent,
                            dischargeMa = dischargeMa,
                            temperatureC = battery.temperatureC,
                            activeBgCount = activeBgApps.size,
                            voltageMv = battery.voltageMv,
                            topDrainerPkg = topDrainer?.packageName.orEmpty(),
                            topDrainerName = topDrainer?.appName.orEmpty(),
                            topDrainerScore = topDrainer?.drainScore ?: 0
                        )
                    )
                    val cutoff = System.currentTimeMillis() - 48L * 60 * 60 * 1000
                    db.powerSnapshotDao().pruneOlderThan(cutoff)
                }
            }

            stabilityTracker.recordScanResult(success = true, skippedBusy = false)
            merged
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            stabilityTracker.recordScanResult(
                success = false,
                errorMessage = "${t.javaClass.simpleName}: ${t.message.orEmpty()}"
            )
            _managedApps.value
        } finally {
            _isScanning.value = false
            scanMutex.unlock()
        }
    }

    suspend fun runOneTapKill(
        mode: KillMode,
        source: AuditSource = AuditSource.MANUAL
    ): Pair<KillReport?, String> = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            if (!executor.connectionState.value.isReady) {
                return@withLock null to "Shizuku 尚未連線，無法執行強制停止"
            }
            val apps = _managedApps.value.ifEmpty { refreshFullScan(recordSnapshot = false) }
            val report = smartKillEngine.executeKill(apps, mode)
            val summary = if (report.stoppedPackages.isEmpty()) {
                "目前沒有需要清理的背景進程（保留 ${report.skippedFrozenCount} 個凍結快取）"
            } else if (mode == KillMode.DEEP && report.lockedPackages.isNotEmpty()) {
                "深度強停並鎖定完成：已終止並鎖定 ${report.lockedPackages.size} 個 App（封鎖背景 + WakeLock + Restricted）"
            } else {
                "智慧清理完成：終止 ${report.stoppedPackages.size} 個活躍背景" +
                    if (report.skippedFrozenCount > 0) "，保留 ${report.skippedFrozenCount} 個系統凍結" else ""
            }

            recordAudit(
                source = source,
                summary = summary,
                commandPreview = if (report.stoppedPackages.isNotEmpty()) {
                    val fn = if (report.lockedPackages.isNotEmpty()) "forceStopAndLock" else "forceStopPackage"
                    "$fn(${report.stoppedPackages.take(3).joinToString()})"
                } else {
                    "no-op"
                },
                success = report.failedPackages.isEmpty()
            )
            refreshFullScan(recordSnapshot = true)
            report to summary
        }
    }

    suspend fun forceStopSingle(app: ManagedAppInfo): String = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            val (ok, msg) = smartKillEngine.forceStopSingle(app, lock = false)
            recordAudit(
                source = AuditSource.MANUAL,
                summary = msg,
                commandPreview = "am force-stop ${app.packageName}",
                success = ok
            )
            if (ok) refreshFullScan(recordSnapshot = false)
            msg
        }
    }

    suspend fun forceStopAndLockSingle(app: ManagedAppInfo): String = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            val (ok, msg) = smartKillEngine.forceStopSingle(app, lock = true)
            recordAudit(
                source = AuditSource.MANUAL,
                summary = msg,
                commandPreview = "forceStopAndLock(${app.packageName}) [bg=ignore, wl=ignore, restricted]",
                success = ok
            )
            if (ok) refreshFullScan(recordSnapshot = false)
            msg
        }
    }

    suspend fun unlockSingleApp(app: ManagedAppInfo): String = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            if (!executor.connectionState.value.isReady) {
                return@withLock "Shizuku 尚未連線，無法解除鎖定"
            }
            val (ok, detail) = policyEngine.unlockPackage(app.packageName)
            if (ok) {
                autoDrainGuardEngine.markUserUnlocked(app.packageName)
            }
            val msg = if (ok) "已解除 ${app.appName} 鎖定並還原原始權限（60 分鐘內不會自動重鎖）" else detail
            recordAudit(AuditSource.RESTORE, msg, detail, ok)
            if (ok) refreshFullScan(recordSnapshot = false)
            msg
        }
    }

    suspend fun unlockPackageByName(packageName: String, appName: String): String = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            if (!executor.connectionState.value.isReady) {
                return@withLock "Shizuku 尚未連線，無法解除鎖定"
            }
            val (ok, detail) = policyEngine.unlockPackage(packageName)
            if (ok) {
                autoDrainGuardEngine.markUserUnlocked(packageName)
            }
            val msg = if (ok) "已解除 $appName 鎖定（60 分鐘內暫停自動重鎖）" else detail
            recordAudit(AuditSource.RESTORE, msg, detail, ok)
            if (ok) refreshFullScan(recordSnapshot = false)
            msg
        }
    }

    suspend fun unlockAndWhitelistPackage(packageName: String, appName: String): String = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            if (executor.connectionState.value.isReady) {
                runCatching { policyEngine.unlockPackage(packageName) }
            }
            autoDrainGuardEngine.markUserUnlocked(packageName)
            val existing = _managedApps.value.firstOrNull { it.packageName == packageName }
            val currentLevel = existing?.whitelistLevel ?: com.pixelguard.core.model.WhitelistLevel.NONE
            val (ok, wlMsg) = if (currentLevel == com.pixelguard.core.model.WhitelistLevel.L2_USER ||
                currentLevel == com.pixelguard.core.model.WhitelistLevel.L0_SYSTEM_LOCKED
            ) {
                true to "已在白名單保護中"
            } else {
                policyEngine.toggleUserWhitelist(packageName, com.pixelguard.core.model.WhitelistLevel.NONE)
            }
            val msg = if (ok) "已解除 $appName 鎖定並加入白名單（永久免自動鎖定）" else wlMsg
            recordAudit(AuditSource.WHITELIST, msg, packageName, ok)
            refreshFullScan(recordSnapshot = false)
            msg
        }
    }

    suspend fun unlockAllLockedApps(): String = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            if (!executor.connectionState.value.isReady) {
                return@withLock "Shizuku 尚未連線，無法解除鎖定"
            }
            val lockedPkgs = _managedApps.value.filter { it.isDeepLocked }.map { it.packageName }
            val count = policyEngine.unlockAllLocked()
            if (lockedPkgs.isNotEmpty()) {
                autoDrainGuardEngine.markUserUnlockedAll(lockedPkgs)
            }
            val msg = if (count > 0) {
                "已解除 $count 個鎖定 App 並還原其原始背景權限"
            } else {
                "目前沒有處於鎖定狀態的 App"
            }
            recordAudit(AuditSource.RESTORE, msg, "unlockAllLocked($count)", true)
            refreshFullScan(recordSnapshot = false)
            msg
        }
    }

    suspend fun setAppBackgroundRestricted(app: ManagedAppInfo, restricted: Boolean): String =
        withContext(Dispatchers.IO) {
            actionMutex.withLock {
                val (ok, detail) = policyEngine.setBackgroundRestriction(app.packageName, restricted)
                val msg = if (ok) {
                    "${app.appName} 背景喚醒已設為「${if (restricted) "禁止" else "允許"}」"
                } else {
                    detail
                }
                recordAudit(AuditSource.POLICY, msg, detail, ok)
                refreshFullScan(recordSnapshot = false)
                msg
            }
        }

    suspend fun setAppWakeLockRestricted(app: ManagedAppInfo, restricted: Boolean): String =
        withContext(Dispatchers.IO) {
            actionMutex.withLock {
                val (ok, detail) = policyEngine.setWakeLockRestriction(app.packageName, restricted)
                val msg = if (ok) {
                    "${app.appName} WakeLock 已設為「${if (restricted) "限制" else "允許"}」"
                } else {
                    detail
                }
                recordAudit(AuditSource.POLICY, msg, detail, ok)
                refreshFullScan(recordSnapshot = false)
                msg
            }
        }

    suspend fun setAppStandbyBucket(app: ManagedAppInfo, bucket: StandbyBucket): String =
        withContext(Dispatchers.IO) {
            actionMutex.withLock {
                val (ok, detail) = policyEngine.setStandbyBucket(app.packageName, bucket)
                val msg = if (ok) {
                    "${app.appName} 待機分組已切換為 ${bucket.labelEn} (${bucket.labelZh})"
                } else {
                    detail
                }
                recordAudit(AuditSource.POLICY, msg, detail, ok)
                refreshFullScan(recordSnapshot = false)
                msg
            }
        }

    suspend fun toggleWhitelist(app: ManagedAppInfo): String = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            val (ok, msg) = policyEngine.toggleUserWhitelist(app.packageName, app.whitelistLevel)
            recordAudit(AuditSource.WHITELIST, "${app.appName}：$msg", app.packageName, ok)
            refreshFullScan(recordSnapshot = false)
            msg
        }
    }

    suspend fun applyRecommendedPolicies(): String = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            if (!executor.connectionState.value.isReady) {
                return@withLock "Shizuku 尚未連線，無法套用背景限制"
            }
            val apps = _managedApps.value.ifEmpty { refreshFullScan(recordSnapshot = false) }
            val count = policyEngine.applyRecommendedRestrictions(apps)
            val msg = if (count > 0) {
                "已為 $count 個高耗電社群/電商/影音 App 套用治本背景限制與待機降級"
            } else {
                "目前高耗電 App 皆已套用推薦限制"
            }
            recordAudit(AuditSource.POLICY, msg, "batch applyRecommendedRestrictions($count)", true)
            refreshFullScan(recordSnapshot = false)
            msg
        }
    }

    suspend fun restoreAllDefaultPolicies(): String = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            if (!executor.connectionState.value.isReady) {
                return@withLock "Shizuku 尚未連線，無法執行還原"
            }
            val lockedPkgs = _managedApps.value.filter { it.isDeepLocked }.map { it.packageName }
            val restored = policyEngine.restoreAllDefaults()
            if (lockedPkgs.isNotEmpty()) {
                autoDrainGuardEngine.markUserUnlockedAll(lockedPkgs)
            }
            val msg = if (restored > 0) {
                "已從原始快照完整還原 $restored 個 App 的系統預設權限"
            } else {
                "目前所有 App 皆已是系統預設狀態"
            }
            recordAudit(AuditSource.RESTORE, msg, "restoreAllDefaults($restored)", true)
            refreshFullScan(recordSnapshot = false)
            msg
        }
    }

    suspend fun setKillMode(mode: KillMode) = prefsRepo.setKillMode(mode)
    suspend fun setSystemPowerSaverLinkage(enabled: Boolean) = prefsRepo.setSystemPowerSaverLinkage(enabled)
    suspend fun set60HzLinkage(enabled: Boolean) = prefsRepo.set60HzLinkage(enabled)

    suspend fun toggleRuleEnabled(rule: AutomationRule) = withContext(Dispatchers.IO) {
        val updated = rule.copy(enabled = !rule.enabled, isActiveNow = if (!rule.enabled) rule.isActiveNow else false)
        db.automationRuleDao().upsert(AutomationRuleEntity.fromDomain(updated))
        recordAudit(
            AuditSource.RULE,
            "${if (updated.enabled) "啟用" else "停用"}規則：${rule.name}",
            rule.id,
            true
        )
        evaluateAutomationRules()
    }

    suspend fun upsertRule(rule: AutomationRule) = withContext(Dispatchers.IO) {
        db.automationRuleDao().upsert(AutomationRuleEntity.fromDomain(rule))
        recordAudit(AuditSource.RULE, "儲存規則：${rule.name}", rule.describeTrigger(), true)
        evaluateAutomationRules()
    }

    suspend fun deleteRule(ruleId: String) = withContext(Dispatchers.IO) {
        db.automationRuleDao().deleteById(ruleId)
        recordAudit(AuditSource.RULE, "刪除自訂規則", ruleId, true)
        evaluateAutomationRules()
    }

    suspend fun testRunRule(rule: AutomationRule): String = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            if (!executor.connectionState.value.isReady) {
                return@withLock "Shizuku 尚未連線，無法試跑規則"
            }
            val prefs = prefsRepo.current()
            val apps = _managedApps.value.ifEmpty { refreshFullScan(recordSnapshot = false) }
            val summary = automationEngine.executeRule(
                rule = rule,
                apps = apps,
                allowSystemPowerSaverLinkage = prefs.allowSystemPowerSaverLinkage,
                allow60HzLinkage = prefs.allow60HzLinkage,
                onSaveOriginalRefreshRate = { prefsRepo.saveOriginalRefreshRate(it) }
            )
            recordAudit(AuditSource.RULE, "手動試跑：$summary", rule.id, true)
            refreshFullScan(recordSnapshot = true)
            summary
        }
    }

    /**
     * Fast path invoked when dynamic ACTION_POWER_CONNECTED / ACTION_POWER_DISCONNECTED arrives.
     * Immediately applies the plug/unplug edge (ahead of sticky ACTION_BATTERY_CHANGED lag),
     * re-evaluates automation rules so "充電放行模式" transitions back instantaneously, then
     * refreshes live current/voltage once the fuel gauge settles.
     */
    suspend fun onPowerConnectionChanged(isCharging: Boolean) = withContext(Dispatchers.IO) {
        val immediate = telemetrySource.readBatteryTelemetry().copy(isCharging = isCharging)
        _batteryTelemetry.value = immediate
        runCatching {
            val now = System.currentTimeMillis()
            val prefs = prefsRepo.current()
            if (isCharging) {
                val prevDuration = if (prefs.batterySessionStartMs > 0L) {
                    (now - prefs.batterySessionStartMs).coerceAtLeast(0L)
                } else {
                    null
                }
                prefsRepo.updateBatterySession(
                    startMs = now,
                    startLevel = immediate.levelPercent,
                    lastDischargeDurationMs = prevDuration
                )
            } else {
                // Cable unplugged -> start fresh battery-powered runtime counter
                prefsRepo.updateBatterySession(
                    startMs = now,
                    startLevel = immediate.levelPercent
                )
            }
        }
        evaluateAutomationRules(chargingOverride = isCharging)
        delay(500L)
        refreshBatteryOnly()
        refreshHyperOsPowerState()
    }

    suspend fun lockTopBackgroundDrainers(): String = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            if (!executor.connectionState.value.isReady) {
                return@withLock "Shizuku 尚未連線，無法鎖定背景優化"
            }
            val apps = _managedApps.value.ifEmpty { refreshFullScan(recordSnapshot = false) }
            val candidates = apps
                .filter { !it.isProtected && !it.isDeepLocked && (it.processState == ProcessState.RUNNING_BACKGROUND || it.drainScore >= 35) }
                .sortedByDescending { it.drainScore }
            if (candidates.isEmpty()) {
                return@withLock "目前沒有需要額外鎖定的高耗電背景程式"
            }
            var locked = 0
            for (app in candidates) {
                val (ok, _) = smartKillEngine.forceStopSingle(app, lock = true)
                if (ok) locked++
            }
            val msg = "已完成背景優化：強制停止並鎖定 $locked 個高耗電背景程式"
            recordAudit(AuditSource.POLICY, msg, "lockTopBackgroundDrainers($locked)", locked > 0)
            refreshFullScan(recordSnapshot = true)
            msg
        }
    }

    suspend fun setHyperOsPowerMode(
        mode: com.pixelguard.core.model.HyperOsPowerMode
    ): String = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            if (!executor.connectionState.value.isReady) {
                return@withLock "Shizuku 尚未連線，無法切換電源檔位"
            }
            val result = executor.setHyperOsPowerMode(mode)
            if (result.success) {
                _hyperOsPowerState.value = _hyperOsPowerState.value.copy(
                    powerMode = mode,
                    settingsWriteBlocked = false
                )
                refreshBatteryOnly()
                refreshHyperOsPowerState()
                val msg = "已切換系統電源檔位為「${mode.labelZh}」"
                recordAudit(AuditSource.POLICY, msg, "setHyperOsPowerMode(${mode.wireValue})", true)
                msg
            } else {
                val blocked = result.rawOutput.contains("SECURITY_SETTINGS_REQUIRED", ignoreCase = true)
                if (blocked) {
                    _hyperOsPowerState.value = _hyperOsPowerState.value.copy(settingsWriteBlocked = true)
                }
                val msg = result.errorMessage?.takeIf { it.isNotBlank() }
                    ?: "無法切換系統電源檔位（請確認已開啟「USB 偵錯（安全設定）」）"
                recordAudit(AuditSource.POLICY, msg, result.rawOutput, false)
                msg
            }
        }
    }

    suspend fun evaluateVoltageGuard(): VoltageGuardOutcome = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            val prefs = prefsRepo.current()
            val battery = refreshBatteryOnly()
            evaluateVoltageGuardLocked(battery, prefs, _managedApps.value)
        }
    }

    private suspend fun evaluateVoltageGuardLocked(
        battery: BatteryTelemetry,
        prefs: PixelGuardPreferences,
        apps: List<ManagedAppInfo>
    ): VoltageGuardOutcome {
        val outcome = voltageGuardEngine.evaluate(
            telemetry = battery,
            config = VoltageGuardConfig(
                enabled = prefs.voltageGuardEnabled,
                voltageAlertMv = prefs.voltageAlertThresholdMv,
                thermalCapC = prefs.chargingThermalCapC,
                notifyUnplug = prefs.voltageNotifyUnplug,
                autoMitigateLoad = prefs.voltageAutoMitigateLoad
            ),
            apps = apps,
            shizukuReady = executor.connectionState.value.isReady,
            isHyperOs = deviceProfile.isHyperOsFamily
        )
        _voltageGuardOutcome.value = outcome
        if (outcome.shouldDismissNotification) {
            onVoltageAlertNotification(null, null, true)
        } else if (outcome.shouldNotify) {
            onVoltageAlertNotification(outcome.notificationTitle, outcome.notificationBody, false)
        }
        outcome.summaryMessage?.let { msg ->
            recordAudit(
                AuditSource.RULE,
                msg,
                "voltageGuard(${battery.perCellVoltageMv}mV, ${battery.temperatureC}C)",
                true
            )
        }
        if (outcome.mitigatedCount > 0) {
            refreshFullScan(recordSnapshot = false)
        }
        return outcome
    }

    suspend fun evaluateAutoDrainGuard(
        bypassDebounce: Boolean = false
    ): AutoDrainGuardOutcome = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            val prefs = prefsRepo.current()
            val battery = refreshBatteryOnly()
            val apps = _managedApps.value.ifEmpty { refreshFullScan(recordSnapshot = false) }
            evaluateAutoDrainGuardLocked(
                battery = battery,
                prefs = prefs,
                apps = apps,
                bypassDebounce = bypassDebounce
            )
        }
    }

    suspend fun runAutoDrainScanNow(): String = withContext(Dispatchers.IO) {
        if (!executor.connectionState.value.isReady) {
            return@withContext "Shizuku 尚未連線，無法掃描並自動鎖定"
        }
        val apps = refreshFullScan(recordSnapshot = true)
        actionMutex.withLock {
            val prefs = prefsRepo.current()
            if (!prefs.autoDrainGuardEnabled) {
                return@withLock "請先開啟「自動追蹤並鎖定高耗電」開關"
            }
            val battery = _batteryTelemetry.value
            val outcome = evaluateAutoDrainGuardLocked(
                battery = battery,
                prefs = prefs,
                apps = apps,
                bypassDebounce = true
            )
            when {
                outcome.isPausedByCharging -> "目前充電中已暫停自動鎖定（可關閉「充電時暫停」立即生效）"
                outcome.newlyLocked.isNotEmpty() -> {
                    val names = outcome.newlyLocked.take(3).joinToString("、") { it.appName }
                    "已完成追蹤判定：自動強停並鎖定 $names（共 ${outcome.newlyLocked.size} 個高耗電 App）"
                }
                outcome.watchingApps.isNotEmpty() -> {
                    val top = outcome.watchingApps.first()
                    "追蹤到 ${outcome.watchingApps.size} 個高耗電背景（${top.appName} ${top.consecutiveStrikes}/${top.requiredStrikes} 次），將於下次確認達標後自動鎖定"
                }
                else -> "掃描完成：目前沒有超過門檻（${prefs.autoDrainScoreThreshold}+ 分）的高耗電背景程式"
            }
        }
    }

    private suspend fun evaluateAutoDrainGuardLocked(
        battery: BatteryTelemetry,
        prefs: PixelGuardPreferences,
        apps: List<ManagedAppInfo>,
        bypassDebounce: Boolean = false
    ): AutoDrainGuardOutcome {
        val outcome = autoDrainGuardEngine.evaluate(
            apps = apps,
            battery = battery,
            config = AutoDrainGuardConfig(
                enabled = prefs.autoDrainGuardEnabled,
                drainScoreThreshold = prefs.autoDrainScoreThreshold,
                requiredStrikes = prefs.autoDrainRequiredStrikes,
                pauseWhileCharging = prefs.autoDrainPauseWhileCharging,
                notifyOnAutoLock = prefs.autoDrainNotifyOnLock
            ),
            shizukuReady = executor.connectionState.value.isReady,
            bypassDebounce = bypassDebounce
        )
        if (outcome.shouldNotify && !outcome.notificationTitle.isNullOrBlank() && !outcome.notificationBody.isNullOrBlank()) {
            onAutoDrainNotification(outcome.notificationTitle, outcome.notificationBody)
        }
        if (outcome.shouldScheduleConfirmProbe) {
            onScheduleAutoDrainConfirmProbe()
        }
        outcome.summaryMessage?.let { msg ->
            recordAudit(
                source = AuditSource.RULE,
                summary = msg,
                commandPreview = "autoDrainLock(${outcome.newlyLocked.take(3).joinToString { it.packageName }})",
                success = true
            )
        }
        if (outcome.newlyLocked.isNotEmpty()) {
            refreshFullScan(recordSnapshot = true)
        }
        return outcome
    }

    suspend fun evaluateAutomationRules(
        chargingOverride: Boolean? = null
    ): List<String> = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            val prefs = prefsRepo.current()
            val rawBattery = refreshBatteryOnly()
            val battery = if (chargingOverride != null) {
                rawBattery.copy(isCharging = chargingOverride).also { _batteryTelemetry.value = it }
            } else {
                rawBattery
            }
            val rules = db.automationRuleDao().getAll().map { it.toDomain() }

            if (!executor.connectionState.value.isReady) {
                // Even if Shizuku is offline, keep charging-bypass profile state accurate so UI never stays stuck
                val chargingRuleEnabled = rules.any { it.triggerType == TriggerType.CHARGING_STATE && it.enabled }
                if (!battery.isCharging) {
                    val activeChargingRules = rules.filter { it.triggerType == TriggerType.CHARGING_STATE && it.isActiveNow }
                    activeChargingRules.forEach {
                        db.automationRuleDao().upsert(AutomationRuleEntity.fromDomain(it.copy(isActiveNow = false)))
                    }
                    if (prefs.activeProfileName == "充電放行模式") {
                        prefsRepo.setActiveProfileName("均衡省電")
                    }
                } else if (chargingRuleEnabled && prefs.activeProfileName != "充電放行模式") {
                    prefsRepo.setActiveProfileName("充電放行模式")
                }
                evaluateVoltageGuardLocked(battery, prefs, _managedApps.value)
                evaluateAutoDrainGuardLocked(battery, prefs, _managedApps.value)
                return@withLock emptyList()
            }

            if (rules.none { it.enabled }) {
                val activeRules = rules.filter { it.isActiveNow }
                activeRules.forEach {
                    db.automationRuleDao().upsert(AutomationRuleEntity.fromDomain(it.copy(isActiveNow = false)))
                }
                if (prefs.activeProfileName != "均衡省電") {
                    prefsRepo.setActiveProfileName("均衡省電")
                }
                val currentApps = _managedApps.value.ifEmpty { refreshFullScan(recordSnapshot = false) }
                evaluateVoltageGuardLocked(battery, prefs, currentApps)
                evaluateAutoDrainGuardLocked(battery, prefs, currentApps)
                return@withLock emptyList()
            }

            val apps = _managedApps.value.ifEmpty { refreshFullScan(recordSnapshot = false) }
            val cal = Calendar.getInstance()
            val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

            val outcome = automationEngine.evaluateAndApply(
                rules = rules,
                telemetry = battery,
                apps = apps,
                currentMinuteOfDay = minuteOfDay,
                nowMs = System.currentTimeMillis(),
                allowSystemPowerSaverLinkage = prefs.allowSystemPowerSaverLinkage,
                allow60HzLinkage = prefs.allow60HzLinkage,
                savedRefreshRateHz = prefs.savedPeakRefreshRate.takeIf { it > 0f },
                onSaveOriginalRefreshRate = { prefsRepo.saveOriginalRefreshRate(it) }
            )

            outcome.triggeredRules.forEach { db.automationRuleDao().upsert(AutomationRuleEntity.fromDomain(it)) }
            outcome.deactivatedRules.forEach { db.automationRuleDao().upsert(AutomationRuleEntity.fromDomain(it)) }
            if (prefs.activeProfileName != outcome.activeProfileName) {
                prefsRepo.setActiveProfileName(outcome.activeProfileName)
            }

            outcome.summaryMessages.forEach { msg ->
                recordAudit(AuditSource.RULE, msg, outcome.activeProfileName, true)
            }
            val voltageOutcome = evaluateVoltageGuardLocked(battery, prefs, apps)
            val refreshedApps = if (outcome.triggeredRules.isNotEmpty() || outcome.deactivatedRules.isNotEmpty() || voltageOutcome.mitigatedCount > 0) {
                refreshFullScan(recordSnapshot = true)
            } else {
                apps
            }
            evaluateAutoDrainGuardLocked(battery, prefs, refreshedApps)
            val allMessages = buildList {
                addAll(outcome.summaryMessages)
                voltageOutcome.summaryMessage?.let { add(it) }
            }
            allMessages
        }
    }

    suspend fun runMemoryClean(
        mode: MemoryCleanMode,
        source: AuditSource = AuditSource.MANUAL
    ): Pair<MemoryCleanReport?, String> = withContext(Dispatchers.IO) {
        actionMutex.withLock {
            if (!executor.connectionState.value.isReady) {
                return@withLock null to "Shizuku 尚未連線，無法執行記憶體釋放"
            }
            val apps = _managedApps.value.ifEmpty { refreshFullScan(recordSnapshot = false) }
            val report = memoryCleanerEngine.cleanMemory(
                apps = apps,
                mode = mode,
                readCurrentMemory = { refreshMemoryOnly() }
            )
            _lastMemoryCleanReport.value = report

            val reclaimedText = if (report.reclaimedMb > 0L) {
                "釋放約 ${report.reclaimedMb} MB"
            } else {
                "已完成快取回收"
            }
            val extraText = buildList {
                if (report.trimmedCount > 0) add("壓縮 ${report.trimmedCount} 個快取")
                if (report.forceStoppedCount > 0) add("強停 ${report.forceStoppedCount} 個背景")
            }.joinToString("、")
            val summary = "${mode.labelZh}完成：$reclaimedText（可用 ${formatGb(report.availableBeforeMb)} → ${formatGb(report.availableAfterMb)}）" +
                if (extraText.isNotEmpty()) "，$extraText" else ""

            recordAudit(
                source = source,
                summary = summary,
                commandPreview = if (mode == MemoryCleanMode.DEEP) {
                    "send-trim-memory + force-stop(${report.forceStoppedCount}) + am kill-all"
                } else {
                    "send-trim-memory(${report.trimmedCount}) + am kill-all"
                },
                success = report.killedBackgroundCache || report.trimmedCount > 0
            )
            if (mode == MemoryCleanMode.DEEP) {
                refreshFullScan(recordSnapshot = false)
            }
            report to summary
        }
    }

    private fun formatGb(mb: Long): String = java.lang.String.format(java.util.Locale.US, "%.2f GB", mb / 1024f)

    suspend fun checkForOtaUpdateIfAutoEnabled() = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.current()
        if (!prefs.autoCheckOtaEnabled) return@withContext
        checkForOtaUpdate(silent = true)
    }

    suspend fun checkForOtaUpdate(silent: Boolean = false): OtaCheckStatus = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.current()
        if (!silent) {
            _otaCheckStatus.value = OtaCheckStatus.Checking
        }
        val status = otaManager.checkForUpdate(prefs.otaFeedUrl)
        // On silent background checks, avoid showing transient offline error cards
        if (silent && status is OtaCheckStatus.Error) {
            return@withContext status
        }
        _otaCheckStatus.value = status
        if (status is OtaCheckStatus.UpdateAvailable && _otaDownloadState.value is OtaDownloadState.Failed) {
            _otaDownloadState.value = OtaDownloadState.Idle
        }
        if (!silent) {
            val summary = when (status) {
                is OtaCheckStatus.UpdateAvailable -> "發現新版本 v${status.release.versionName}"
                is OtaCheckStatus.UpToDate -> "目前已是最新版本 (v${status.currentVersion})"
                is OtaCheckStatus.Error -> status.message
                else -> "OTA 檢查完成"
            }
            recordAudit(AuditSource.SYSTEM, "OTA 檢查：$summary", prefs.otaFeedUrl, status !is OtaCheckStatus.Error)
        }
        status
    }

    suspend fun downloadAndInstallOta(release: OtaReleaseInfo): String = withContext(Dispatchers.IO) {
        if (!otaDownloadMutex.tryLock()) {
            return@withContext "更新檔正在下載中，請稍候..."
        }
        try {
            val state = otaManager.downloadAndVerifyApk(release) { progress ->
                _otaDownloadState.value = progress
            }
            when (state) {
                is OtaDownloadState.ReadyToInstall -> {
                    recordAudit(
                        AuditSource.SYSTEM,
                        "OTA 更新檔 v${release.versionName} 下載並校驗完成",
                        release.apkFileName,
                        true
                    )
                    val (_, installMsg) = withContext(Dispatchers.Main) {
                        otaManager.launchApkInstaller(state.filePath)
                    }
                    installMsg
                }
                is OtaDownloadState.Failed -> {
                    recordAudit(AuditSource.SYSTEM, "OTA 下載失敗：${state.message}", release.apkUrl, false)
                    state.message
                }
                else -> "下載已結束"
            }
        } finally {
            otaDownloadMutex.unlock()
        }
    }

    fun installDownloadedOta(filePath: String): String {
        val (_, msg) = otaManager.launchApkInstaller(filePath)
        return msg
    }

    suspend fun setOtaFeedUrl(url: String) = prefsRepo.setOtaFeedUrl(url)
    suspend fun setAutoCheckOtaEnabled(enabled: Boolean) = prefsRepo.setAutoCheckOtaEnabled(enabled)
    suspend fun setThemeMode(mode: com.pixelguard.core.model.ThemeMode) = prefsRepo.setThemeMode(mode)
    suspend fun setDarkStyle(style: com.pixelguard.core.model.DarkStyle) = prefsRepo.setDarkStyle(style)
    suspend fun setDynamicColorEnabled(enabled: Boolean) = prefsRepo.setDynamicColorEnabled(enabled)
    suspend fun setAppLanguage(language: com.pixelguard.core.model.AppLanguage) = prefsRepo.setAppLanguage(language)
    suspend fun setVoltageGuardEnabled(enabled: Boolean) {
        prefsRepo.setVoltageGuardEnabled(enabled)
        evaluateVoltageGuard()
    }
    suspend fun setVoltageAlertThresholdMv(mv: Int) {
        prefsRepo.setVoltageAlertThresholdMv(mv)
        evaluateVoltageGuard()
    }
    suspend fun setChargingThermalCapC(tempC: Float) {
        prefsRepo.setChargingThermalCapC(tempC)
        evaluateVoltageGuard()
    }
    suspend fun setVoltageNotifyUnplug(enabled: Boolean) = prefsRepo.setVoltageNotifyUnplug(enabled)
    suspend fun setVoltageAutoMitigateLoad(enabled: Boolean) = prefsRepo.setVoltageAutoMitigateLoad(enabled)

    suspend fun setAutoDrainGuardEnabled(enabled: Boolean) {
        prefsRepo.setAutoDrainGuardEnabled(enabled)
        evaluateAutoDrainGuard(bypassDebounce = false)
    }

    suspend fun setAutoDrainScoreThreshold(threshold: Int) {
        prefsRepo.setAutoDrainScoreThreshold(threshold)
        evaluateAutoDrainGuard(bypassDebounce = false)
    }

    suspend fun setAutoDrainRequiredStrikes(strikes: Int) {
        prefsRepo.setAutoDrainRequiredStrikes(strikes)
        evaluateAutoDrainGuard(bypassDebounce = false)
    }

    suspend fun setAutoDrainPauseWhileCharging(pause: Boolean) {
        prefsRepo.setAutoDrainPauseWhileCharging(pause)
        evaluateAutoDrainGuard(bypassDebounce = false)
    }

    suspend fun setAutoDrainNotifyOnLock(notify: Boolean) = prefsRepo.setAutoDrainNotifyOnLock(notify)

    fun clearAutoDrainHistory() = autoDrainGuardEngine.clearHistory()

    suspend fun clearAuditLogs() = withContext(Dispatchers.IO) {
        runCatching { db.actionAuditDao().clearAll() }
    }

    fun getCapabilityChecks(): List<CapabilityCheck> {
        val ready = executor.connectionState.value.isReady
        val sdk = deviceProfile.sdkInt
        val bgOpDesc = when {
            sdk >= 28 -> "RUN_ANY_IN_BACKGROUND 與 WAKE_LOCK 管控"
            sdk >= 24 -> "RUN_IN_BACKGROUND（Android 7–8）與 WAKE_LOCK 管控"
            else -> "WAKE_LOCK AppOps 管控（背景鎖需 Android 7+）"
        }
        val standbyDesc = if (sdk >= 28) {
            "App Standby Buckets 五級待機調度"
        } else {
            "App Standby Buckets（需 Android 9+，本機自動略過）"
        }
        val hyperOsDesc = if (deviceProfile.isHyperOsFamily) {
            "免 Root 電芯/協商電壓監控、HyperOS 3–4 電源檔位與充電高溫減載"
        } else {
            "免 Root 電芯/協商電壓監控、高壓拔線提醒與充電高溫減載"
        }
        return listOf(
            CapabilityCheck("FORCE_STOP_PACKAGES", "IActivityManager 雙軌強制停止 + am fallback", ready),
            CapabilityCheck("KILL_BG & TRIM_MEMORY", "am kill-all + send-trim-memory 釋放記憶體", ready),
            CapabilityCheck("UPDATE_APP_OPS_STATS", bgOpDesc, ready),
            CapabilityCheck("CHANGE_APP_IDLE_STATE", standbyDesc, ready && sdk >= 28),
            CapabilityCheck("WRITE_SECURE_SETTINGS", "低電量聯動系統省電模式與 60Hz 更新率", ready),
            CapabilityCheck("VOLTAGE & CHARGING GUARD", hyperOsDesc, true),
            CapabilityCheck("BATTERY & MEMORY API", "Android 5.0+ 即時電流、電壓、溫度、RAM 與 zRAM 遙測", true)
        )
    }

    private suspend fun recordAudit(
        source: AuditSource,
        summary: String,
        commandPreview: String,
        success: Boolean
    ) {
        runCatching {
            db.actionAuditDao().insert(
                ActionAuditEntity(
                    timestampMs = System.currentTimeMillis(),
                    source = source.name,
                    summary = summary,
                    commandPreview = commandPreview,
                    success = success
                )
            )
            db.actionAuditDao().pruneKeepingLatest(300)
        }
    }
}
