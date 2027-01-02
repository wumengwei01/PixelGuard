package com.pixelguard.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.pixelguard.core.data.PixelGuardPreferences
import com.pixelguard.core.domain.PixelGuardRepository
import com.pixelguard.core.model.AuditLogEntry
import com.pixelguard.core.model.AuditSource
import com.pixelguard.core.model.AutomationRule
import com.pixelguard.core.model.BatteryTelemetry
import com.pixelguard.core.model.CapabilityCheck
import com.pixelguard.core.model.DeviceProfile
import com.pixelguard.core.model.KillMode
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.MemoryCleanMode
import com.pixelguard.core.model.MemoryCleanReport
import com.pixelguard.core.model.MemoryTelemetry
import com.pixelguard.core.model.PowerSamplePoint
import com.pixelguard.core.model.ShizukuConnectionState
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.core.model.TriggerType
import com.pixelguard.core.ota.OtaCheckStatus
import com.pixelguard.core.ota.OtaDownloadState
import com.pixelguard.core.ota.OtaReleaseInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class AppListFilter(val labelZh: String) {
    ALL("全部"),
    RUNNING("活躍背景"),
    LOCKED("已鎖定"),
    RESTRICTED("已鎖定喚醒"),
    WHITELIST("白名單保護")
}

data class PixelGuardUiState(
    val device: DeviceProfile = DeviceProfile(),
    val shizuku: ShizukuConnectionState = ShizukuConnectionState(),
    val battery: BatteryTelemetry = BatteryTelemetry(),
    val hyperOsPower: com.pixelguard.core.model.HyperOsPowerState = com.pixelguard.core.model.HyperOsPowerState(),
    val voltageGuard: com.pixelguard.core.domain.VoltageGuardOutcome = com.pixelguard.core.domain.VoltageGuardOutcome(),
    val stability: com.pixelguard.core.system.StabilitySnapshot = com.pixelguard.core.system.StabilitySnapshot(),
    val autoDrainGuard: com.pixelguard.core.domain.AutoDrainGuardState = com.pixelguard.core.domain.AutoDrainGuardState(),
    val powerAnalytics: com.pixelguard.core.model.PowerAnalyticsSummary = com.pixelguard.core.model.PowerAnalyticsSummary(),
    val memory: MemoryTelemetry = MemoryTelemetry(),
    val memoryCleanMode: MemoryCleanMode = MemoryCleanMode.STANDARD,
    val lastMemoryClean: MemoryCleanReport? = null,
    val otaStatus: OtaCheckStatus = OtaCheckStatus.Idle,
    val otaDownload: OtaDownloadState = OtaDownloadState.Idle,
    val preferences: PixelGuardPreferences = PixelGuardPreferences(),
    val apps: List<ManagedAppInfo> = emptyList(),
    val rules: List<AutomationRule> = emptyList(),
    val auditLogs: List<AuditLogEntry> = emptyList(),
    val powerHistory: List<PowerSamplePoint> = emptyList(),
    val capabilities: List<CapabilityCheck> = emptyList(),
    val isScanning: Boolean = false,
    val isBusyAction: Boolean = false,
    val searchQuery: String = "",
    val appFilter: AppListFilter = AppListFilter.ALL
)

class PixelGuardViewModel(
    private val repository: PixelGuardRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _appFilter = MutableStateFlow(AppListFilter.ALL)
    private val _memoryCleanMode = MutableStateFlow(MemoryCleanMode.STANDARD)
    private val _isBusyAction = MutableStateFlow(false)

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private var foregroundPollingJob: Job? = null

    private val coreFlows = combine(
        repository.shizukuState,
        repository.batteryTelemetry,
        repository.preferences,
        repository.managedApps,
        repository.isScanning
    ) { shizuku, battery, prefs, apps, scanning ->
        CoreSnapshot(shizuku, battery, prefs, apps, scanning)
    }

    private val secondaryFlows = combine(
        repository.rules,
        repository.auditLogs,
        repository.powerHistory,
        _searchQuery,
        _appFilter
    ) { rules, logs, history, query, filter ->
        SecondarySnapshot(rules, logs, history, query, filter)
    }

    private val memoryAndOtaFlows = combine(
        repository.memoryTelemetry,
        _memoryCleanMode,
        repository.lastMemoryCleanReport,
        repository.otaCheckStatus,
        repository.otaDownloadState
    ) { mem, mode, report, otaStatus, otaDownload ->
        MemoryAndOtaSnapshot(mem, mode, report, otaStatus, otaDownload)
    }

    private val voltageAndStabilityFlows = combine(
        repository.hyperOsPowerState,
        repository.voltageGuardOutcome,
        repository.stabilitySnapshot,
        repository.autoDrainGuardState,
        _isBusyAction
    ) { hyperOs, vGuard, stability, autoDrain, busy ->
        VoltageAndStabilitySnapshot(hyperOs, vGuard, stability, autoDrain, busy)
    }

    val uiState: StateFlow<PixelGuardUiState> = combine(
        coreFlows,
        secondaryFlows,
        memoryAndOtaFlows,
        voltageAndStabilityFlows
    ) { core, sec, aux, vs ->
        val analytics = com.pixelguard.core.model.PowerAnalyticsSummary.compute(
            history = sec.history,
            currentBattery = core.battery,
            sessionStartMs = core.prefs.batterySessionStartMs,
            sessionStartLevel = core.prefs.batterySessionStartLevel,
            lastDischargeDurationMs = core.prefs.lastDischargeDurationMs
        )
        PixelGuardUiState(
            device = repository.deviceProfile,
            shizuku = core.shizuku,
            battery = core.battery,
            hyperOsPower = vs.hyperOs,
            voltageGuard = vs.vGuard,
            stability = vs.stability,
            autoDrainGuard = vs.autoDrain,
            powerAnalytics = analytics,
            memory = aux.telemetry,
            memoryCleanMode = aux.mode,
            lastMemoryClean = aux.lastReport,
            otaStatus = aux.otaStatus,
            otaDownload = aux.otaDownload,
            preferences = core.prefs,
            apps = core.apps,
            rules = sec.rules,
            auditLogs = sec.logs,
            powerHistory = sec.history,
            capabilities = repository.getCapabilityChecks(),
            isScanning = core.scanning,
            isBusyAction = vs.busy,
            searchQuery = sec.query,
            appFilter = sec.filter
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PixelGuardUiState(
            device = repository.deviceProfile,
            capabilities = repository.getCapabilityChecks()
        )
    )

    init {
        viewModelScope.launch {
            runSafe {
                repository.initializeDefaults()
                repository.refreshShizuku()
                repository.refreshFullScan(recordSnapshot = true)
                repository.evaluateAutomationRules()
                repository.checkForOtaUpdateIfAutoEnabled()
            }
        }
        viewModelScope.launch {
            var wasReady = false
            repository.shizukuState.collect { st ->
                if (st.isReady && !wasReady) {
                    wasReady = true
                    runSafe {
                        repository.refreshFullScan(recordSnapshot = true)
                        repository.evaluateAutomationRules()
                    }
                } else if (!st.isReady) {
                    wasReady = false
                }
            }
        }
    }

    fun startForegroundTelemetry() {
        if (foregroundPollingJob?.isActive == true) return
        foregroundPollingJob = viewModelScope.launch {
            var tick = 0
            var lastIsCharging: Boolean? = null
            while (isActive) {
                runSafe {
                    repository.refreshShizuku()
                    val bat = repository.refreshBatteryOnly()
                    repository.refreshMemoryOnly()

                    val chargingFlipped = lastIsCharging != null && bat.isCharging != lastIsCharging
                    lastIsCharging = bat.isCharging
                    val prefs = uiState.value.preferences
                    val staleChargingProfile =
                        !bat.isCharging && prefs.activeProfileName == "充電放行模式"

                    if (tick % 5 == 0) {
                        repository.refreshFullScan(
                            recordSnapshot = tick % 10 == 0,
                            skipIfBusy = true
                        )
                        if (prefs.autoDrainGuardEnabled) {
                            repository.evaluateAutoDrainGuard()
                        }
                    }
                    if (chargingFlipped || staleChargingProfile || tick == 0 || tick % 20 == 0) {
                        repository.evaluateAutomationRules()
                    } else if (bat.isCharging && prefs.voltageGuardEnabled &&
                        (tick % 5 == 0 || bat.perCellVoltageMv >= prefs.voltageAlertThresholdMv ||
                            bat.temperatureC >= prefs.chargingThermalCapC)
                    ) {
                        repository.evaluateVoltageGuard()
                    }
                }
                tick++
                delay(3_000L)
            }
        }
    }

    fun stopForegroundTelemetry() {
        foregroundPollingJob?.cancel()
        foregroundPollingJob = null
    }

    fun refreshNow() {
        viewModelScope.launch {
            runSafe {
                repository.refreshShizuku()
                repository.refreshFullScan(recordSnapshot = true)
                repository.evaluateAutomationRules()
            }
        }
    }

    fun requestShizukuPermission() {
        runCatching { repository.requestShizukuPermission() }
    }

    fun setKillMode(mode: KillMode) {
        viewModelScope.launch { runSafe { repository.setKillMode(mode) } }
    }

    fun setMemoryCleanMode(mode: MemoryCleanMode) {
        _memoryCleanMode.value = mode
    }

    fun executeOneTapKill() {
        val mode = uiState.value.preferences.killMode
        runBusyAction {
            val (_, msg) = repository.runOneTapKill(mode, AuditSource.MANUAL)
            _snackbarEvents.tryEmit(msg)
        }
    }

    fun executeMemoryClean() {
        val mode = _memoryCleanMode.value
        runBusyAction {
            val (_, msg) = repository.runMemoryClean(mode, AuditSource.MANUAL)
            _snackbarEvents.tryEmit(msg)
        }
    }

    fun forceStopSingle(app: ManagedAppInfo) {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.forceStopSingle(app))
        }
    }

    fun forceStopAndLockSingle(app: ManagedAppInfo) {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.forceStopAndLockSingle(app))
        }
    }

    fun unlockSingleApp(app: ManagedAppInfo) {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.unlockSingleApp(app))
        }
    }

    fun unlockAllLockedApps() {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.unlockAllLockedApps())
        }
    }

    fun setAppBackgroundRestricted(app: ManagedAppInfo, restricted: Boolean) {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.setAppBackgroundRestricted(app, restricted))
        }
    }

    fun setAppWakeLockRestricted(app: ManagedAppInfo, restricted: Boolean) {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.setAppWakeLockRestricted(app, restricted))
        }
    }

    fun setAppStandbyBucket(app: ManagedAppInfo, bucket: StandbyBucket) {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.setAppStandbyBucket(app, bucket))
        }
    }

    fun toggleWhitelist(app: ManagedAppInfo) {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.toggleWhitelist(app))
        }
    }

    fun applyRecommendedPolicies() {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.applyRecommendedPolicies())
        }
    }

    fun restoreAllDefaults() {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.restoreAllDefaultPolicies())
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setAppFilter(filter: AppListFilter) {
        _appFilter.value = filter
    }

    fun toggleRuleEnabled(rule: AutomationRule) {
        viewModelScope.launch {
            runSafe { repository.toggleRuleEnabled(rule) }
        }
    }

    fun testRunRule(rule: AutomationRule) {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.testRunRule(rule))
        }
    }

    fun addCustomRule(
        name: String,
        triggerType: TriggerType,
        batteryThreshold: Int,
        thermalThreshold: Float,
        killMode: KillMode,
        restrictBucket: Boolean,
        restrictBgOps: Boolean,
        enablePowerSaver: Boolean
    ) {
        viewModelScope.launch {
            runSafe {
                val rule = AutomationRule(
                    id = "custom_${System.currentTimeMillis()}",
                    name = name.ifBlank { "自訂省電規則" },
                    enabled = true,
                    triggerType = triggerType,
                    batteryThresholdPercent = batteryThreshold,
                    thermalThresholdC = thermalThreshold,
                    killMode = killMode,
                    applyRestrictedBucket = restrictBucket,
                    restrictBackgroundOps = restrictBgOps,
                    enableSystemPowerSaver = enablePowerSaver
                )
                repository.upsertRule(rule)
                _snackbarEvents.tryEmit("已新增規則「${rule.name}」")
            }
        }
    }

    fun deleteCustomRule(ruleId: String) {
        viewModelScope.launch {
            runSafe {
                repository.deleteRule(ruleId)
                _snackbarEvents.tryEmit("已刪除規則")
            }
        }
    }

    fun setSystemPowerSaverLinkage(enabled: Boolean) {
        viewModelScope.launch { runSafe { repository.setSystemPowerSaverLinkage(enabled) } }
    }

    fun set60HzLinkage(enabled: Boolean) {
        viewModelScope.launch { runSafe { repository.set60HzLinkage(enabled) } }
    }

    fun setAutoCheckOta(enabled: Boolean) {
        viewModelScope.launch {
            runSafe {
                repository.setAutoCheckOtaEnabled(enabled)
                _snackbarEvents.tryEmit(if (enabled) "已開啟背景 OTA 推送更新檢查" else "已關閉背景 OTA 自動檢查")
            }
        }
    }

    fun saveOtaFeedUrl(url: String) {
        viewModelScope.launch {
            runSafe {
                repository.setOtaFeedUrl(url)
                _snackbarEvents.tryEmit("已更新 OTA 來源設定")
            }
        }
    }

    fun checkForOtaUpdate() {
        viewModelScope.launch {
            runSafe {
                val status = repository.checkForOtaUpdate(silent = false)
                when (status) {
                    is OtaCheckStatus.UpdateAvailable ->
                        _snackbarEvents.tryEmit("發現新版本 v${status.release.versionName}！")
                    is OtaCheckStatus.UpToDate ->
                        _snackbarEvents.tryEmit("目前已是最新版本 v${status.currentVersion}")
                    is OtaCheckStatus.Error ->
                        _snackbarEvents.tryEmit(status.message)
                    else -> Unit
                }
            }
        }
    }

    fun downloadAndInstallOta(release: OtaReleaseInfo) {
        viewModelScope.launch {
            runSafe {
                val msg = repository.downloadAndInstallOta(release)
                _snackbarEvents.tryEmit(msg)
            }
        }
    }

    fun installDownloadedOta(filePath: String) {
        runCatching {
            val msg = repository.installDownloadedOta(filePath)
            _snackbarEvents.tryEmit(msg)
        }
    }

    fun setThemeMode(mode: com.pixelguard.core.model.ThemeMode) {
        viewModelScope.launch {
            runSafe {
                repository.setThemeMode(mode)
                val s = com.pixelguard.ui.i18n.stringsFor(uiState.value.preferences.appLanguage)
                _snackbarEvents.tryEmit(s.themeSavedToast(s.themeModeLabel(mode)))
            }
        }
    }

    fun setDarkStyle(style: com.pixelguard.core.model.DarkStyle) {
        viewModelScope.launch {
            runSafe {
                repository.setDarkStyle(style)
                val s = com.pixelguard.ui.i18n.stringsFor(uiState.value.preferences.appLanguage)
                _snackbarEvents.tryEmit(s.darkStyleSavedToast(s.darkStyleLabel(style)))
            }
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runSafe { repository.setDynamicColorEnabled(enabled) }
        }
    }

    fun setAppLanguage(language: com.pixelguard.core.model.AppLanguage) {
        viewModelScope.launch {
            runSafe {
                repository.setAppLanguage(language)
                val s = com.pixelguard.ui.i18n.stringsFor(language)
                val label = if (language == com.pixelguard.core.model.AppLanguage.SYSTEM) {
                    s.languageFollowSystem
                } else {
                    language.nativeLabel
                }
                _snackbarEvents.tryEmit(s.languageSavedToast(label))
            }
        }
    }

    fun setHyperOsPowerMode(mode: com.pixelguard.core.model.HyperOsPowerMode) {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.setHyperOsPowerMode(mode))
        }
    }

    fun setVoltageGuardEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runSafe { repository.setVoltageGuardEnabled(enabled) }
        }
    }

    fun setVoltageAlertThresholdMv(mv: Int) {
        viewModelScope.launch {
            runSafe {
                repository.setVoltageAlertThresholdMv(mv)
                val vStr = java.lang.String.format(java.util.Locale.US, "%.2f V", mv / 1000f)
                _snackbarEvents.tryEmit("充電高壓警戒已設為 $vStr")
            }
        }
    }

    fun setChargingThermalCapC(tempC: Float) {
        viewModelScope.launch {
            runSafe {
                repository.setChargingThermalCapC(tempC)
                val tStr = java.lang.String.format(java.util.Locale.US, "%.0f°C", tempC)
                _snackbarEvents.tryEmit("充電高溫減載門檻已設為 $tStr")
            }
        }
    }

    fun setVoltageNotifyUnplug(enabled: Boolean) {
        viewModelScope.launch {
            runSafe { repository.setVoltageNotifyUnplug(enabled) }
        }
    }

    fun setVoltageAutoMitigateLoad(enabled: Boolean) {
        viewModelScope.launch {
            runSafe { repository.setVoltageAutoMitigateLoad(enabled) }
        }
    }

    fun lockTopBackgroundDrainers() {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.lockTopBackgroundDrainers())
        }
    }

    fun setAutoDrainGuardEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runSafe {
                repository.setAutoDrainGuardEnabled(enabled)
                _snackbarEvents.tryEmit(
                    if (enabled) "已開啟自動追蹤並鎖定高耗電背景" else "已關閉自動追蹤鎖定"
                )
            }
        }
    }

    fun setAutoDrainScoreThreshold(threshold: Int) {
        viewModelScope.launch {
            runSafe {
                repository.setAutoDrainScoreThreshold(threshold)
                _snackbarEvents.tryEmit("自動鎖定耗電門檻已設為 $threshold+ 分")
            }
        }
    }

    fun setAutoDrainRequiredStrikes(strikes: Int) {
        viewModelScope.launch {
            runSafe {
                repository.setAutoDrainRequiredStrikes(strikes)
                _snackbarEvents.tryEmit("連續確認次數已設為 $strikes 次")
            }
        }
    }

    fun setAutoDrainPauseWhileCharging(pause: Boolean) {
        viewModelScope.launch {
            runSafe { repository.setAutoDrainPauseWhileCharging(pause) }
        }
    }

    fun setAutoDrainNotifyOnLock(notify: Boolean) {
        viewModelScope.launch {
            runSafe { repository.setAutoDrainNotifyOnLock(notify) }
        }
    }

    fun runAutoDrainScanNow() {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.runAutoDrainScanNow())
        }
    }

    fun unlockPackageByName(packageName: String, appName: String) {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.unlockPackageByName(packageName, appName))
        }
    }

    fun unlockAndWhitelistPackage(packageName: String, appName: String) {
        runBusyAction {
            _snackbarEvents.tryEmit(repository.unlockAndWhitelistPackage(packageName, appName))
        }
    }

    fun clearAutoDrainHistory() {
        repository.clearAutoDrainHistory()
        _snackbarEvents.tryEmit("已清除自動鎖定歷史紀錄")
    }

    fun resetStabilityStats() {
        repository.resetStabilityStats()
        _snackbarEvents.tryEmit("已重設系統穩定性統計")
    }

    fun notifyMessage(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    fun clearAuditLogs() {
        viewModelScope.launch {
            runSafe {
                repository.clearAuditLogs()
                val s = com.pixelguard.ui.i18n.stringsFor(uiState.value.preferences.appLanguage)
                _snackbarEvents.tryEmit(s.clearLogsBtn)
            }
        }
    }

    private fun runBusyAction(block: suspend () -> Unit) {
        if (_isBusyAction.value) return
        viewModelScope.launch {
            _isBusyAction.value = true
            try {
                block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                repository.recordUiHandledError("ViewModelAction", t)
                _snackbarEvents.tryEmit("操作發生異常：${t.message ?: t.javaClass.simpleName}")
            } finally {
                _isBusyAction.value = false
            }
        }
    }

    private suspend inline fun runSafe(block: suspend () -> Unit) {
        try {
            block()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            repository.recordUiHandledError("TelemetryLoop", t)
        }
    }

    private data class CoreSnapshot(
        val shizuku: ShizukuConnectionState,
        val battery: BatteryTelemetry,
        val prefs: PixelGuardPreferences,
        val apps: List<ManagedAppInfo>,
        val scanning: Boolean
    )

    private data class SecondarySnapshot(
        val rules: List<AutomationRule>,
        val logs: List<AuditLogEntry>,
        val history: List<PowerSamplePoint>,
        val query: String,
        val filter: AppListFilter
    )

    private data class MemoryAndOtaSnapshot(
        val telemetry: MemoryTelemetry,
        val mode: MemoryCleanMode,
        val lastReport: MemoryCleanReport?,
        val otaStatus: OtaCheckStatus,
        val otaDownload: OtaDownloadState
    )

    private data class VoltageAndStabilitySnapshot(
        val hyperOs: com.pixelguard.core.model.HyperOsPowerState,
        val vGuard: com.pixelguard.core.domain.VoltageGuardOutcome,
        val stability: com.pixelguard.core.system.StabilitySnapshot,
        val autoDrain: com.pixelguard.core.domain.AutoDrainGuardState,
        val busy: Boolean
    )

    class Factory(private val repository: PixelGuardRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PixelGuardViewModel(repository) as T
        }
    }
}
