package com.pixelguard.ui.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import com.pixelguard.core.model.AppLanguage
import com.pixelguard.core.model.DarkStyle
import com.pixelguard.core.model.MemoryCleanMode
import com.pixelguard.core.model.ProcessState
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.core.model.ThemeMode
import com.pixelguard.core.model.ThermalSeverity
import com.pixelguard.core.model.TriggerType
import com.pixelguard.core.model.WhitelistLevel
import com.pixelguard.ui.AppListFilter
import java.util.Locale

data class AppStrings(
    val language: AppLanguage,
    // Navigation & TopBar
    val tabOverview: String,
    val tabApps: String,
    val tabRules: String,
    val tabSettings: String,
    val shizukuReadyChip: String,
    val shizukuOfflineChip: String,
    val refreshScanDesc: String,
    val otaBannerTitle: (String) -> String,
    val otaBannerSubtitle: String,
    val otaBannerButton: String,
    val readOnlyBannerPrefix: String,
    val rebindServiceBtn: String,
    val grantShizukuBtn: String,
    val openShizukuBtn: String,
    val openDevSettingsBtn: String,
    val reconnectGuideBtn: String,

    // Dashboard
    val telemetryTitle: (String) -> String,
    val stateCharging: String,
    val statePowerSave: String,
    val stateDischarging: String,
    val metricActiveBg: String,
    val metricFrozen: String,
    val killEngineTitle: String,
    val killModeSmartChip: String,
    val killModeDeepChip: String,
    val killSmartDesc: (Int, Int, String) -> String,
    val killDeepDesc: (Int) -> String,
    val executingText: String,
    val killSmartButton: (Int) -> String,
    val killDeepButton: (Int) -> String,
    val lockedCountLabel: (Int) -> String,
    val unlockAllBtn: String,
    val memoryCardTitle: String,
    val memModeStandardChip: String,
    val memModeDeepChip: String,
    val memReadingText: String,
    val memUsedFormat: (String, String, Int) -> String,
    val memAvailFormat: (String) -> String,
    val memCachedLabel: (Long) -> String,
    val memHighPressure: String,
    val memStandardDesc: String,
    val memDeepDesc: String,
    val memLastReclaimed: (Long, String, String) -> String,
    val memLastTrimmed: (String, Int) -> String,
    val memCleanStandardBtn: String,
    val memCleanDeepBtn: String,
    val trendCardTitle: String,
    val trendLatestMa: (Int) -> String,
    val trendCollecting: String,
    val trendEmptyHint: String,
    val topDrainersTitle: String,
    val manageAllBtn: String,
    val noDrainersReady: (String) -> String,
    val noDrainersNeedShizuku: String,
    val actionForceStop: String,
    val actionForceStopAndLock: String,
    val wakeupBadge: (Int) -> String,

    // Apps Control
    val restoreDialogTitle: String,
    val restoreDialogBody: String,
    val restoreConfirmBtn: String,
    val cancelBtn: String,
    val searchAppPlaceholder: String,
    val restoreDefaultsDesc: String,
    val batchHighDrainLabel: String,
    val applyOneTapBtn: String,
    val bgRestrictedTag: String,
    val bgAllowedTag: String,
    val bgRestrictTitle: String,
    val bgRestrictSub: String,
    val wakeLockTitle: String,
    val wakeLockSub: String,
    val standbyBucketTitle: String,
    val l0SystemLockedBtn: String,
    val removeWhitelistBtn: String,
    val addWhitelistBtn: String,
    val unlockBtn: String,
    val alreadyStoppedBtn: String,
    val forceStopOnlyBtn: String,
    val pillLocked: String,
    val pillActiveBg: String,
    val pillFrozen: String,

    // Rules
    val rulesHeaderTitle: String,
    val rulesHeaderSubtitle: String,
    val addBtn: String,
    val ruleActiveBadge: String,
    val ruleTriggerPrefix: String,
    val deleteRuleDesc: String,
    val testRunBtn: String,
    val addRuleDialogTitle: String,
    val ruleNameLabel: String,
    val ruleNamePlaceholder: String,
    val triggerConditionLabel: String,
    val batteryThresholdLabel: (Int) -> String,
    val thermalThresholdLabel: (String) -> String,
    val ruleKillSmartChip: String,
    val ruleKillDeepChip: String,
    val ruleCheckRestrictBucket: String,
    val ruleCheckRestrictBgOps: String,
    val ruleCheckPowerSaver: String,
    val saveBtn: String,

    // Settings & Appearance & Language
    val appearanceCardTitle: String,
    val themeModeSectionTitle: String,
    val darkStyleSectionTitle: String,
    val darkStyleHint: String,
    val dynamicColorTitle: String,
    val dynamicColorSub: String,
    val languageSectionTitle: String,
    val languageFollowSystem: String,
    val themeSavedToast: (String) -> String,
    val darkStyleSavedToast: (String) -> String,
    val languageSavedToast: (String) -> String,

    // OTA Card
    val otaCardTitle: String,
    val otaAutoCheckTitle: String,
    val otaAutoCheckSub: String,
    val otaSourcePrefix: String,
    val otaCheckingText: String,
    val otaUpToDateText: (String, String) -> String,
    val otaFoundNewVersion: (String) -> String,
    val otaVerifyingSha: String,
    val otaReadyInstallBtn: (String) -> String,
    val otaRetryDownloadBtn: String,
    val otaDownloadAndInstallBtn: (String) -> String,
    val otaSourceFieldLabel: String,
    val otaSaveSourceBtn: String,
    val otaCheckNowBtn: String,
    val otaHideSourceBtn: String,
    val otaEditSourceBtn: String,

    // Diagnostics & System Linkage & Logs
    val shizukuCardTitle: String,
    val shizukuOfflineBadge: String,
    val shizukuGrantNowBtn: String,
    val shizukuLaunchBtn: String,
    val wirelessDebugBtn: String,
    val recheckBtn: String,
    val detectedDevicePrefix: String,
    val compatProfileLine: (String) -> String,
    val capAvailable: String,
    val capPending: String,
    val systemLinkageTitle: String,
    val linkagePowerSaverTitle: String,
    val linkagePowerSaverHyperOs: String,
    val linkagePowerSaverGeneric: String,
    val linkage60HzTitle: String,
    val linkage60HzHyperOs: String,
    val linkage60HzGeneric: String,
    val auditLogTitle: String,
    val clearLogsBtn: String,
    val noAuditLogs: String,

    // Enum Labels
    val themeModeLabel: (ThemeMode) -> String,
    val darkStyleLabel: (DarkStyle) -> String,
    val appFilterLabel: (AppListFilter) -> String,
    val standbyBucketLabel: (StandbyBucket) -> String,
    val thermalSeverityLabel: (ThermalSeverity) -> String,
    val triggerTypeLabel: (TriggerType) -> String,
    val whitelistLevelLabel: (WhitelistLevel) -> String,
    val processStateLabel: (ProcessState) -> String,
    val memoryCleanModeLabel: (MemoryCleanMode) -> String
)

val LocalAppStrings = staticCompositionLocalOf<AppStrings> { stringsFor(AppLanguage.ZH_TW) }

fun stringsFor(selected: AppLanguage, systemLocale: Locale = Locale.getDefault()): AppStrings {
    return when (selected.resolveEffective(systemLocale)) {
        AppLanguage.ZH_TW, AppLanguage.SYSTEM -> ZH_TW_STRINGS
        AppLanguage.ZH_CN -> ZH_CN_STRINGS
        AppLanguage.EN -> EN_STRINGS
        AppLanguage.JA -> JA_STRINGS
    }
}

private val ZH_TW_STRINGS = AppStrings(
    language = AppLanguage.ZH_TW,
    tabOverview = "總覽",
    tabApps = "管控",
    tabRules = "自動化",
    tabSettings = "設定",
    shizukuReadyChip = "Shizuku 就緒",
    shizukuOfflineChip = "Shizuku 未連線",
    refreshScanDesc = "重新掃描",
    otaBannerTitle = { v -> "OTA 發現新版本 v$v" },
    otaBannerSubtitle = "支援線上下載、SHA-256 校驗與一鍵安裝",
    otaBannerButton = "前往更新",
    readOnlyBannerPrefix = "唯讀監控模式：",
    rebindServiceBtn = "重新綁定服務",
    grantShizukuBtn = "授權 Shizuku",
    openShizukuBtn = "開啟 Shizuku",
    openDevSettingsBtn = "前往開發人員設定",
    reconnectGuideBtn = "重連引導",

    telemetryTitle = { chip -> "電池與 $chip 遙測" },
    stateCharging = "充電中",
    statePowerSave = "系統省電中",
    stateDischarging = "放電中",
    metricActiveBg = "活躍背景",
    metricFrozen = "系統凍結",
    killEngineTitle = "一鍵強制停止引擎",
    killModeSmartChip = "智慧",
    killModeDeepChip = "深度並鎖定",
    killSmartDesc = { cand, frozen, chip ->
        "優先終止 $cand 個正在背景活躍的非白名單 App，保留 $frozen 個系統凍結快取，避免 $chip 冷啟動反而更耗電。"
    },
    killDeepDesc = { cand ->
        "深度強停並鎖定：將對 $cand 個非白名單進程先封鎖背景執行與 WakeLock、降級為 Restricted，再強制停止，徹底防止自動重啟。"
    },
    executingText = "執行中...",
    killSmartButton = { c -> "智慧終止活躍背景 ($c)" },
    killDeepButton = { c -> "深度強制停止並鎖定 ($c)" },
    lockedCountLabel = { c -> "目前已鎖定 $c 個 App（禁止背景重啟）" },
    unlockAllBtn = "全部解鎖",
    memoryCardTitle = "記憶體監控與清理",
    memModeStandardChip = "標準",
    memModeDeepChip = "深度",
    memReadingText = "讀取記憶體狀態中...",
    memUsedFormat = { used, total, pct -> "已用 $used / $total GB（$pct%）" },
    memAvailFormat = { avail -> "可用 $avail GB" },
    memCachedLabel = { mb -> "系統快取 $mb MB" },
    memHighPressure = "記憶體壓力偏高",
    memStandardDesc = "標準釋放：向背景發送 TrimMemory 釋放圖檔快取並執行 am kill-all 回收背景快取，保留通知與白名單。",
    memDeepDesc = "深度釋放：先強制停止全部非白名單背景與快取進程，再執行 am kill-all 徹底釋放被佔用的 RAM。",
    memLastReclaimed = { mb, before, after -> "上次清理釋放 +$mb MB（可用 $before → $after GB）" },
    memLastTrimmed = { mode, count -> "上次執行「$mode」已完成背景快取回收（壓縮 $count 項）" },
    memCleanStandardBtn = "一鍵釋放記憶體",
    memCleanDeepBtn = "深度清理記憶體",
    trendCardTitle = "即時放電電流趨勢 (mA)",
    trendLatestMa = { ma -> "最新 $ma mA" },
    trendCollecting = "採樣累積中",
    trendEmptyHint = "保持開啟或執行清理後，將自動繪製耗電變化曲線",
    topDrainersTitle = "高耗電活躍背景",
    manageAllBtn = "管理全部",
    noDrainersReady = { model -> "目前沒有高耗電活躍背景進程，$model 待機狀態良好！" },
    noDrainersNeedShizuku = "授權 Shizuku 後即可偵測正在背景活躍與持有 WakeLock 的應用程式。",
    actionForceStop = "強停",
    actionForceStopAndLock = "強停並鎖定",
    wakeupBadge = { c -> "喚醒 $c 次" },

    restoreDialogTitle = "還原所有系統預設權限？",
    restoreDialogBody = "PixelGuard 將依據修改前保存的原始快照，恢復所有被調整過的 AppOps 背景限制與 Standby Bucket 待機分組。",
    restoreConfirmBtn = "確認還原",
    cancelBtn = "取消",
    searchAppPlaceholder = "搜尋 App 名稱或套件名...",
    restoreDefaultsDesc = "還原預設",
    batchHighDrainLabel = "批次封鎖高耗電社群/電商喚醒",
    applyOneTapBtn = "一鍵套用",
    bgRestrictedTag = "已禁背景",
    bgAllowedTag = "允許背景",
    bgRestrictTitle = "禁止背景執行 (RUN_ANY_IN_BACKGROUND)",
    bgRestrictSub = "從根源阻斷非前景自啟與排程喚醒",
    wakeLockTitle = "限制喚醒鎖 (WAKE_LOCK 進階)",
    wakeLockSub = "僅建議對異常耗電 App 啟用",
    standbyBucketTitle = "App Standby Bucket 待機分組",
    l0SystemLockedBtn = "L0 系統鎖死",
    removeWhitelistBtn = "移出白名單",
    addWhitelistBtn = "加入白名單",
    unlockBtn = "解除鎖定",
    alreadyStoppedBtn = "已停止",
    forceStopOnlyBtn = "僅強停",
    pillLocked = "已鎖定",
    pillActiveBg = "活躍背景",
    pillFrozen = "系統凍結",

    rulesHeaderTitle = "自動化情境省電規則",
    rulesHeaderSubtitle = "事件驅動與低頻排程，離開情境自動還原系統設定",
    addBtn = "新增",
    ruleActiveBadge = "生效中",
    ruleTriggerPrefix = "觸發：",
    deleteRuleDesc = "刪除規則",
    testRunBtn = "立即試跑",
    addRuleDialogTitle = "新增自動化省電規則",
    ruleNameLabel = "規則名稱",
    ruleNamePlaceholder = "例如：外出續航優先",
    triggerConditionLabel = "觸發條件",
    batteryThresholdLabel = { p -> "電量門檻：≤ $p%" },
    thermalThresholdLabel = { t -> "溫度門檻：≥ $t°C" },
    ruleKillSmartChip = "智慧清理",
    ruleKillDeepChip = "深度停止",
    ruleCheckRestrictBucket = "待機分組降級至 Restricted",
    ruleCheckRestrictBgOps = "封鎖背景喚醒 (AppOps)",
    ruleCheckPowerSaver = "聯動系統省電模式",
    saveBtn = "儲存",

    appearanceCardTitle = "外觀主題與語言",
    themeModeSectionTitle = "主題模式",
    darkStyleSectionTitle = "深色風格（3 種深色主題）",
    darkStyleHint = "於「深色模式」或「跟隨系統」進入深色時套用；AMOLED 純黑最省 OLED 電力",
    dynamicColorTitle = "Material You 動態配色",
    dynamicColorSub = "Android 12+ 跟隨桌布強調色（保留所選深色背景）",
    languageSectionTitle = "介面語言",
    languageFollowSystem = "跟隨系統",
    themeSavedToast = { t -> "主題模式已切換為「$t」" },
    darkStyleSavedToast = { d -> "深色風格已切換為「$d」" },
    languageSavedToast = { l -> "介面語言已切換為「$l」" },

    otaCardTitle = "OTA 線上推送更新",
    otaAutoCheckTitle = "背景自動推送新版本通知",
    otaAutoCheckSub = "每 6 小時於連網時低耗電檢查更新",
    otaSourcePrefix = "更新來源：",
    otaCheckingText = "正在連線檢查線上新版本...",
    otaUpToDateText = { v, src -> "目前已是最新版本 v$v（來源：$src）" },
    otaFoundNewVersion = { v -> "發現新版本 v$v" },
    otaVerifyingSha = "正在執行 SHA-256 完整性校驗...",
    otaReadyInstallBtn = { v -> "校驗通過 · 立即安裝 v$v" },
    otaRetryDownloadBtn = "重新下載更新",
    otaDownloadAndInstallBtn = { v -> "立即下載並安裝 v$v" },
    otaSourceFieldLabel = "GitHub owner/repo 或 latest.json 網址",
    otaSaveSourceBtn = "儲存來源",
    otaCheckNowBtn = "立即檢查更新",
    otaHideSourceBtn = "收合來源",
    otaEditSourceBtn = "設定更新來源",

    shizukuCardTitle = "Shizuku 雙軌特權通道",
    shizukuOfflineBadge = "未連線",
    shizukuGrantNowBtn = "立即授權",
    shizukuLaunchBtn = "啟動 Shizuku",
    wirelessDebugBtn = "開發人員設定",
    recheckBtn = "重檢",
    detectedDevicePrefix = "偵測裝置：",
    compatProfileLine = { oem -> "相容設定檔：$oem · L0 系統核心白名單已自動啟用" },
    capAvailable = "可用",
    capPending = "待連線",
    systemLinkageTitle = "系統級省電聯動設定",
    linkagePowerSaverTitle = "允許聯動系統省電模式",
    linkagePowerSaverHyperOs = "同步控制 low_power 與 HyperOS POWER_SAVE_MODE_OPEN",
    linkagePowerSaverGeneric = "低電量規則可透過 settings put global low_power 自動開關",
    linkage60HzTitle = "允許低電量鎖定 60Hz 更新率",
    linkage60HzHyperOs = "相容 HyperOS user_refresh_rate 與 peak_refresh_rate，離開低電量自動還原",
    linkage60HzGeneric = "離開低電量或充電時自動還原原本流暢顯示更新率設定",
    auditLogTitle = "操作稽核日誌",
    clearLogsBtn = "清除紀錄",
    noAuditLogs = "尚無執行紀錄",

    themeModeLabel = {
        when (it) {
            ThemeMode.FOLLOW_SYSTEM -> "跟隨系統"
            ThemeMode.LIGHT -> "淺色"
            ThemeMode.DARK -> "深色"
        }
    },
    darkStyleLabel = {
        when (it) {
            DarkStyle.CHARCOAL -> "標準深灰"
            DarkStyle.AMOLED_BLACK -> "AMOLED 純黑"
            DarkStyle.MIDNIGHT_BLUE -> "午夜深藍"
        }
    },
    appFilterLabel = {
        when (it) {
            AppListFilter.ALL -> "全部"
            AppListFilter.RUNNING -> "活躍背景"
            AppListFilter.LOCKED -> "已鎖定"
            AppListFilter.RESTRICTED -> "已鎖定喚醒"
            AppListFilter.WHITELIST -> "白名單保護"
        }
    },
    standbyBucketLabel = { it.labelZh },
    thermalSeverityLabel = { it.labelZh },
    triggerTypeLabel = { it.labelZh },
    whitelistLevelLabel = { it.labelZh },
    processStateLabel = { it.labelZh },
    memoryCleanModeLabel = { it.labelZh }
)

private val ZH_CN_STRINGS = ZH_TW_STRINGS.copy(
    language = AppLanguage.ZH_CN,
    tabOverview = "概览",
    tabApps = "管控",
    tabRules = "自动化",
    tabSettings = "设置",
    shizukuReadyChip = "Shizuku 就绪",
    shizukuOfflineChip = "Shizuku 未连接",
    refreshScanDesc = "重新扫描",
    otaBannerTitle = { v -> "OTA 发现新版本 v$v" },
    otaBannerSubtitle = "支持在线下载、SHA-256 校验与一键安装",
    otaBannerButton = "前往更新",
    readOnlyBannerPrefix = "只读监控模式：",
    rebindServiceBtn = "重新绑定服务",
    grantShizukuBtn = "授权 Shizuku",
    openShizukuBtn = "打开 Shizuku",
    openDevSettingsBtn = "前往开发者设置",
    reconnectGuideBtn = "重连引导",

    telemetryTitle = { chip -> "电池与 $chip 遥测" },
    stateCharging = "充电中",
    statePowerSave = "系统省电中",
    stateDischarging = "放电中",
    metricActiveBg = "活跃后台",
    metricFrozen = "系统冻结",
    killEngineTitle = "一键强制停止引擎",
    killModeSmartChip = "智能",
    killModeDeepChip = "深度并锁定",
    killSmartDesc = { cand, frozen, chip ->
        "优先终止 $cand 个正在后台活跃的非白名单应用，保留 $frozen 个系统冻结缓存，避免 $chip 冷启动反而更耗电。"
    },
    killDeepDesc = { cand ->
        "深度强停并锁定：将对 $cand 个非白名单进程先封锁后台运行与 WakeLock、降级为 Restricted，再强制停止，彻底防止自动重启。"
    },
    executingText = "执行中...",
    killSmartButton = { c -> "智能终止活跃后台 ($c)" },
    killDeepButton = { c -> "深度强制停止并锁定 ($c)" },
    lockedCountLabel = { c -> "当前已锁定 $c 个应用（禁止后台重启）" },
    unlockAllBtn = "全部解锁",
    memoryCardTitle = "内存监控与清理",
    memModeStandardChip = "标准",
    memModeDeepChip = "深度",
    memReadingText = "读取内存状态中...",
    memUsedFormat = { used, total, pct -> "已用 $used / $total GB（$pct%）" },
    memAvailFormat = { avail -> "可用 $avail GB" },
    memCachedLabel = { mb -> "系统缓存 $mb MB" },
    memHighPressure = "内存压力偏高",
    memStandardDesc = "标准释放：向后台发送 TrimMemory 释放图片缓存并执行 am kill-all 回收后台缓存，保留通知与白名单。",
    memDeepDesc = "深度释放：先强制停止全部非白名单后台与缓存进程，再执行 am kill-all 彻底释放被占用的内存。",
    memLastReclaimed = { mb, before, after -> "上次清理释放 +$mb MB（可用 $before → $after GB）" },
    memLastTrimmed = { mode, count -> "上次执行「$mode」已完成后台缓存回收（压缩 $count 项）" },
    memCleanStandardBtn = "一键释放内存",
    memCleanDeepBtn = "深度清理内存",
    trendCardTitle = "实时放电电流趋势 (mA)",
    trendLatestMa = { ma -> "最新 $ma mA" },
    trendCollecting = "采样累积中",
    trendEmptyHint = "保持打开或执行清理后，将自动绘制耗电变化曲线",
    topDrainersTitle = "高耗电活跃后台",
    manageAllBtn = "管理全部",
    noDrainersReady = { model -> "当前没有高耗电活跃后台进程，$model 待机状态良好！" },
    noDrainersNeedShizuku = "授权 Shizuku 后即可检测正在后台活跃与持有 WakeLock 的应用。",
    actionForceStop = "强停",
    actionForceStopAndLock = "强停并锁定",
    wakeupBadge = { c -> "唤醒 $c 次" },

    restoreDialogTitle = "还原所有系统默认权限？",
    restoreDialogBody = "PixelGuard 将依据修改前保存的原始快照，恢复所有被调整过的 AppOps 后台限制与 Standby Bucket 待机分组。",
    restoreConfirmBtn = "确认还原",
    cancelBtn = "取消",
    searchAppPlaceholder = "搜索应用名称或包名...",
    restoreDefaultsDesc = "还原默认",
    batchHighDrainLabel = "批量封锁高耗电社交/电商唤醒",
    applyOneTapBtn = "一键应用",
    bgRestrictedTag = "已禁后台",
    bgAllowedTag = "允许后台",
    bgRestrictTitle = "禁止后台运行 (RUN_ANY_IN_BACKGROUND)",
    bgRestrictSub = "从根源阻断非前台自启与定时唤醒",
    wakeLockTitle = "限制唤醒锁 (WAKE_LOCK 进阶)",
    wakeLockSub = "仅建议对异常耗电应用启用",
    standbyBucketTitle = "App Standby Bucket 待机分组",
    l0SystemLockedBtn = "L0 系统锁定",
    removeWhitelistBtn = "移出白名单",
    addWhitelistBtn = "加入白名单",
    unlockBtn = "解除锁定",
    alreadyStoppedBtn = "已停止",
    forceStopOnlyBtn = "仅强停",
    pillLocked = "已锁定",
    pillActiveBg = "活跃后台",
    pillFrozen = "系统冻结",

    rulesHeaderTitle = "自动化情景省电规则",
    rulesHeaderSubtitle = "事件驱动与低频调度，离开情景自动还原系统设置",
    addBtn = "新增",
    ruleActiveBadge = "生效中",
    ruleTriggerPrefix = "触发：",
    deleteRuleDesc = "删除规则",
    testRunBtn = "立即试跑",
    addRuleDialogTitle = "新增自动化省电规则",
    ruleNameLabel = "规则名称",
    ruleNamePlaceholder = "例如：外出续航优先",
    triggerConditionLabel = "触发条件",
    batteryThresholdLabel = { p -> "电量阈值：≤ $p%" },
    thermalThresholdLabel = { t -> "温度阈值：≥ $t°C" },
    ruleKillSmartChip = "智能清理",
    ruleKillDeepChip = "深度停止",
    ruleCheckRestrictBucket = "待机分组降级至 Restricted",
    ruleCheckRestrictBgOps = "封锁后台唤醒 (AppOps)",
    ruleCheckPowerSaver = "联动系统省电模式",
    saveBtn = "保存",

    appearanceCardTitle = "外观主题与语言",
    themeModeSectionTitle = "主题模式",
    darkStyleSectionTitle = "深色风格（3 种深色主题）",
    darkStyleHint = "在「深色模式」或「跟随系统」进入深色时生效；AMOLED 纯黑最省 OLED 电量",
    dynamicColorTitle = "Material You 动态配色",
    dynamicColorSub = "Android 12+ 跟随壁纸强调色（保留所选深色背景）",
    languageSectionTitle = "界面语言",
    languageFollowSystem = "跟随系统",
    themeSavedToast = { t -> "主题模式已切换为「$t」" },
    darkStyleSavedToast = { d -> "深色风格已切换为「$d」" },
    languageSavedToast = { l -> "界面语言已切换为「$l」" },

    otaCardTitle = "OTA 在线推送更新",
    otaAutoCheckTitle = "后台自动推送新版本通知",
    otaAutoCheckSub = "每 6 小时联网时低功耗检查更新",
    otaSourcePrefix = "更新源：",
    otaCheckingText = "正在连接检查在线新版本...",
    otaUpToDateText = { v, src -> "当前已是最新版本 v$v（来源：$src）" },
    otaFoundNewVersion = { v -> "发现新版本 v$v" },
    otaVerifyingSha = "正在执行 SHA-256 完整性校验...",
    otaReadyInstallBtn = { v -> "校验通过 · 立即安装 v$v" },
    otaRetryDownloadBtn = "重新下载更新",
    otaDownloadAndInstallBtn = { v -> "立即下载并安装 v$v" },
    otaSourceFieldLabel = "GitHub owner/repo 或 latest.json 网址",
    otaSaveSourceBtn = "保存更新源",
    otaCheckNowBtn = "立即检查更新",
    otaHideSourceBtn = "收起设置",
    otaEditSourceBtn = "设置更新源",

    shizukuCardTitle = "Shizuku 双轨特权通道",
    shizukuOfflineBadge = "未连接",
    shizukuGrantNowBtn = "立即授权",
    shizukuLaunchBtn = "启动 Shizuku",
    wirelessDebugBtn = "开发者设置",
    recheckBtn = "重检",
    detectedDevicePrefix = "检测设备：",
    compatProfileLine = { oem -> "兼容配置：$oem · L0 系统核心白名单已自动启用" },
    capAvailable = "可用",
    capPending = "待连接",
    systemLinkageTitle = "系统级省电联动设置",
    linkagePowerSaverTitle = "允许联动系统省电模式",
    linkagePowerSaverHyperOs = "同步控制 low_power 与 HyperOS POWER_SAVE_MODE_OPEN",
    linkagePowerSaverGeneric = "低电量规则可通过 settings put global low_power 自动开关",
    linkage60HzTitle = "允许低电量锁定 60Hz 刷新率",
    linkage60HzHyperOs = "兼容 HyperOS user_refresh_rate 与 peak_refresh_rate，离开低电量自动还原",
    linkage60HzGeneric = "离开低电量或充电时自动还原原本高刷设置",
    auditLogTitle = "操作审计日志",
    clearLogsBtn = "清除记录",
    noAuditLogs = "暂无执行记录",

    themeModeLabel = {
        when (it) {
            ThemeMode.FOLLOW_SYSTEM -> "跟随系统"
            ThemeMode.LIGHT -> "浅色"
            ThemeMode.DARK -> "深色"
        }
    },
    darkStyleLabel = {
        when (it) {
            DarkStyle.CHARCOAL -> "标准深灰"
            DarkStyle.AMOLED_BLACK -> "AMOLED 纯黑"
            DarkStyle.MIDNIGHT_BLUE -> "午夜深蓝"
        }
    },
    appFilterLabel = {
        when (it) {
            AppListFilter.ALL -> "全部"
            AppListFilter.RUNNING -> "活跃后台"
            AppListFilter.LOCKED -> "已锁定"
            AppListFilter.RESTRICTED -> "已禁唤醒"
            AppListFilter.WHITELIST -> "白名单保护"
        }
    },
    standbyBucketLabel = {
        when (it) {
            StandbyBucket.ACTIVE -> "活跃"
            StandbyBucket.WORKING_SET -> "常用"
            StandbyBucket.FREQUENT -> "常规"
            StandbyBucket.RARE -> "极少"
            StandbyBucket.RESTRICTED -> "受限"
        }
    },
    thermalSeverityLabel = {
        when (it) {
            ThermalSeverity.NONE -> "温度正常"
            ThermalSeverity.LIGHT -> "轻微升温"
            ThermalSeverity.MODERATE -> "温控警戒"
            ThermalSeverity.SEVERE -> "高温降频"
            ThermalSeverity.CRITICAL -> "过热危急"
        }
    },
    triggerTypeLabel = {
        when (it) {
            TriggerType.BATTERY_LOW -> "低电量触发"
            TriggerType.NIGHT_SCHEDULE -> "夜间定时"
            TriggerType.CHARGING_STATE -> "充电状态"
            TriggerType.TENSOR_THERMAL -> "机身温控"
        }
    },
    whitelistLevelLabel = {
        when (it) {
            WhitelistLevel.L0_SYSTEM_LOCKED -> "L0 系统核心"
            WhitelistLevel.L1_RECOMMENDED -> "L1 预保护"
            WhitelistLevel.L2_USER -> "L2 自定义"
            WhitelistLevel.NONE -> "可管控"
        }
    },
    processStateLabel = {
        when (it) {
            ProcessState.RUNNING_BACKGROUND -> "后台活跃"
            ProcessState.CACHED_FROZEN -> "系统冻结"
            ProcessState.STOPPED -> "已停止"
            ProcessState.UNKNOWN -> "未知"
        }
    },
    memoryCleanModeLabel = {
        when (it) {
            MemoryCleanMode.STANDARD -> "标准释放"
            MemoryCleanMode.DEEP -> "深度释放"
        }
    }
)

private val EN_STRINGS = AppStrings(
    language = AppLanguage.EN,
    tabOverview = "Overview",
    tabApps = "Apps",
    tabRules = "Rules",
    tabSettings = "Settings",
    shizukuReadyChip = "Shizuku Ready",
    shizukuOfflineChip = "Shizuku Offline",
    refreshScanDesc = "Refresh scan",
    otaBannerTitle = { v -> "Update available: v$v" },
    otaBannerSubtitle = "Online download, SHA-256 verification & one-tap install",
    otaBannerButton = "Update",
    readOnlyBannerPrefix = "Monitor-only mode: ",
    rebindServiceBtn = "Rebind Service",
    grantShizukuBtn = "Authorize Shizuku",
    openShizukuBtn = "Open Shizuku",
    openDevSettingsBtn = "Developer Options",
    reconnectGuideBtn = "Guide",

    telemetryTitle = { chip -> "Battery & $chip Telemetry" },
    stateCharging = "Charging",
    statePowerSave = "Battery Saver",
    stateDischarging = "Discharging",
    metricActiveBg = "Active BG",
    metricFrozen = "OS Frozen",
    killEngineTitle = "One-Tap Force-Stop Engine",
    killModeSmartChip = "Smart",
    killModeDeepChip = "Deep & Lock",
    killSmartDesc = { cand, frozen, chip ->
        "Stops $cand active background non-whitelisted apps while preserving $frozen OS-frozen caches to avoid $chip cold-start spikes."
    },
    killDeepDesc = { cand ->
        "Deep Force-Stop & Lock: blocks background execution & WakeLock, demotes to Restricted bucket, then force-stops $cand apps to prevent auto-restart."
    },
    executingText = "Running...",
    killSmartButton = { c -> "Smart Stop Active BG ($c)" },
    killDeepButton = { c -> "Deep Force-Stop & Lock ($c)" },
    lockedCountLabel = { c -> "$c locked app(s) (background restart blocked)" },
    unlockAllBtn = "Unlock All",
    memoryCardTitle = "RAM Monitor & Cleaner",
    memModeStandardChip = "Standard",
    memModeDeepChip = "Deep",
    memReadingText = "Reading memory info...",
    memUsedFormat = { used, total, pct -> "Used $used / $total GB ($pct%)" },
    memAvailFormat = { avail -> "Free $avail GB" },
    memCachedLabel = { mb -> "Cached $mb MB" },
    memHighPressure = "High memory pressure",
    memStandardDesc = "Standard: sends TrimMemory COMPLETE to flush caches and runs am kill-all while keeping notifications & whitelisted apps.",
    memDeepDesc = "Deep: force-stops all non-whitelisted background & cached processes, then runs am kill-all to reclaim maximum RAM.",
    memLastReclaimed = { mb, before, after -> "Last clean freed +$mb MB (Free $before → $after GB)" },
    memLastTrimmed = { mode, count -> "Last $mode reclaimed cache ($count trimmed)" },
    memCleanStandardBtn = "Clean Memory",
    memCleanDeepBtn = "Deep Clean Memory",
    trendCardTitle = "Live Discharge Current (mA)",
    trendLatestMa = { ma -> "Latest $ma mA" },
    trendCollecting = "Collecting...",
    trendEmptyHint = "Keep open or run a clean to chart battery drain trend",
    topDrainersTitle = "Active Background Drainers",
    manageAllBtn = "Manage All",
    noDrainersReady = { model -> "No active background drainers right now. $model standby looks great!" },
    noDrainersNeedShizuku = "Authorize Shizuku to inspect active background processes and WakeLocks.",
    actionForceStop = "Stop",
    actionForceStopAndLock = "Stop & Lock",
    wakeupBadge = { c -> "$c wakeups" },

    restoreDialogTitle = "Restore all default permissions?",
    restoreDialogBody = "PixelGuard will restore every modified AppOps background restriction and Standby Bucket from the original snapshots.",
    restoreConfirmBtn = "Restore",
    cancelBtn = "Cancel",
    searchAppPlaceholder = "Search app or package name...",
    restoreDefaultsDesc = "Restore defaults",
    batchHighDrainLabel = "Batch restrict high-drain social & shopping apps",
    applyOneTapBtn = "Apply",
    bgRestrictedTag = "BG Blocked",
    bgAllowedTag = "BG Allowed",
    bgRestrictTitle = "Block Background (RUN_ANY_IN_BACKGROUND)",
    bgRestrictSub = "Prevents non-foreground auto-start and scheduled wakeups",
    wakeLockTitle = "Restrict WakeLock (Advanced)",
    wakeLockSub = "Recommended only for abnormally draining apps",
    standbyBucketTitle = "App Standby Bucket",
    l0SystemLockedBtn = "L0 System Core",
    removeWhitelistBtn = "Remove Whitelist",
    addWhitelistBtn = "Add Whitelist",
    unlockBtn = "Unlock",
    alreadyStoppedBtn = "Stopped",
    forceStopOnlyBtn = "Force Stop",
    pillLocked = "Locked",
    pillActiveBg = "Active BG",
    pillFrozen = "OS Frozen",

    rulesHeaderTitle = "Automation Power Rules",
    rulesHeaderSubtitle = "Event-driven & low-frequency schedules with automatic exit restore",
    addBtn = "Add",
    ruleActiveBadge = "Active",
    ruleTriggerPrefix = "Trigger: ",
    deleteRuleDesc = "Delete rule",
    testRunBtn = "Test Run",
    addRuleDialogTitle = "New Automation Rule",
    ruleNameLabel = "Rule Name",
    ruleNamePlaceholder = "e.g., Commute Battery Saver",
    triggerConditionLabel = "Trigger Condition",
    batteryThresholdLabel = { p -> "Battery threshold: ≤ $p%" },
    thermalThresholdLabel = { t -> "Thermal threshold: ≥ $t°C" },
    ruleKillSmartChip = "Smart Stop",
    ruleKillDeepChip = "Deep Stop",
    ruleCheckRestrictBucket = "Demote Standby Bucket to Restricted",
    ruleCheckRestrictBgOps = "Block background wakeups (AppOps)",
    ruleCheckPowerSaver = "Link system Battery Saver",
    saveBtn = "Save",

    appearanceCardTitle = "Appearance & Language",
    themeModeSectionTitle = "Theme Mode",
    darkStyleSectionTitle = "Dark Theme Style (3 Palettes)",
    darkStyleHint = "Applied in Dark mode or when Follow System enters dark mode; AMOLED Pure Black saves OLED power",
    dynamicColorTitle = "Material You Dynamic Color",
    dynamicColorSub = "Android 12+ wallpaper accents (preserves selected dark surface)",
    languageSectionTitle = "Language",
    languageFollowSystem = "Follow System",
    themeSavedToast = { t -> "Theme mode set to $t" },
    darkStyleSavedToast = { d -> "Dark style set to $d" },
    languageSavedToast = { l -> "Language set to $l" },

    otaCardTitle = "OTA Online Updates",
    otaAutoCheckTitle = "Automatic Update Push Notifications",
    otaAutoCheckSub = "Low-power background check every 6 hours when online",
    otaSourcePrefix = "Feed: ",
    otaCheckingText = "Checking for updates...",
    otaUpToDateText = { v, src -> "Up to date: v$v (Source: $src)" },
    otaFoundNewVersion = { v -> "New version v$v available" },
    otaVerifyingSha = "Verifying SHA-256 integrity...",
    otaReadyInstallBtn = { v -> "Verified · Install v$v Now" },
    otaRetryDownloadBtn = "Retry Download",
    otaDownloadAndInstallBtn = { v -> "Download & Install v$v" },
    otaSourceFieldLabel = "GitHub owner/repo or latest.json URL",
    otaSaveSourceBtn = "Save Source",
    otaCheckNowBtn = "Check Now",
    otaHideSourceBtn = "Hide Source",
    otaEditSourceBtn = "Edit Source",

    shizukuCardTitle = "Shizuku Dual-Track Engine",
    shizukuOfflineBadge = "Offline",
    shizukuGrantNowBtn = "Authorize",
    shizukuLaunchBtn = "Open Shizuku",
    wirelessDebugBtn = "Dev Options",
    recheckBtn = "Recheck",
    detectedDevicePrefix = "Device: ",
    compatProfileLine = { oem -> "Profile: $oem · L0 System Whitelist active" },
    capAvailable = "Ready",
    capPending = "Offline",
    systemLinkageTitle = "System Power Linkages",
    linkagePowerSaverTitle = "Link System Battery Saver",
    linkagePowerSaverHyperOs = "Syncs low_power and HyperOS POWER_SAVE_MODE_OPEN",
    linkagePowerSaverGeneric = "Automatically toggles global low_power on low battery",
    linkage60HzTitle = "Lock 60Hz Refresh Rate on Low Battery",
    linkage60HzHyperOs = "Supports HyperOS user_refresh_rate & peak_refresh_rate with auto restore",
    linkage60HzGeneric = "Automatically restores original high refresh rate on exit",
    auditLogTitle = "Action Audit Log",
    clearLogsBtn = "Clear",
    noAuditLogs = "No audit entries yet",

    themeModeLabel = {
        when (it) {
            ThemeMode.FOLLOW_SYSTEM -> "Follow System"
            ThemeMode.LIGHT -> "Light"
            ThemeMode.DARK -> "Dark"
        }
    },
    darkStyleLabel = {
        when (it) {
            DarkStyle.CHARCOAL -> "Charcoal Dark"
            DarkStyle.AMOLED_BLACK -> "AMOLED Black"
            DarkStyle.MIDNIGHT_BLUE -> "Midnight Blue"
        }
    },
    appFilterLabel = {
        when (it) {
            AppListFilter.ALL -> "All"
            AppListFilter.RUNNING -> "Active BG"
            AppListFilter.LOCKED -> "Locked"
            AppListFilter.RESTRICTED -> "Restricted"
            AppListFilter.WHITELIST -> "Whitelist"
        }
    },
    standbyBucketLabel = { it.labelEn },
    thermalSeverityLabel = {
        when (it) {
            ThermalSeverity.NONE -> "Normal"
            ThermalSeverity.LIGHT -> "Warm"
            ThermalSeverity.MODERATE -> "Moderate"
            ThermalSeverity.SEVERE -> "Hot"
            ThermalSeverity.CRITICAL -> "Critical"
        }
    },
    triggerTypeLabel = {
        when (it) {
            TriggerType.BATTERY_LOW -> "Low Battery"
            TriggerType.NIGHT_SCHEDULE -> "Night Schedule"
            TriggerType.CHARGING_STATE -> "Charging"
            TriggerType.TENSOR_THERMAL -> "Thermal"
        }
    },
    whitelistLevelLabel = {
        when (it) {
            WhitelistLevel.L0_SYSTEM_LOCKED -> "L0 Core"
            WhitelistLevel.L1_RECOMMENDED -> "L1 Protected"
            WhitelistLevel.L2_USER -> "L2 User"
            WhitelistLevel.NONE -> "Managed"
        }
    },
    processStateLabel = {
        when (it) {
            ProcessState.RUNNING_BACKGROUND -> "Active BG"
            ProcessState.CACHED_FROZEN -> "OS Frozen"
            ProcessState.STOPPED -> "Stopped"
            ProcessState.UNKNOWN -> "Unknown"
        }
    },
    memoryCleanModeLabel = {
        when (it) {
            MemoryCleanMode.STANDARD -> "Standard Clean"
            MemoryCleanMode.DEEP -> "Deep Clean"
        }
    }
)

private val JA_STRINGS = AppStrings(
    language = AppLanguage.JA,
    tabOverview = "概要",
    tabApps = "管理",
    tabRules = "自動化",
    tabSettings = "設定",
    shizukuReadyChip = "Shizuku 接続済",
    shizukuOfflineChip = "Shizuku 未接続",
    refreshScanDesc = "再スキャン",
    otaBannerTitle = { v -> "新バージョン v$v が利用可能" },
    otaBannerSubtitle = "オンラインダウンロード・SHA-256 検証・ワンタップ更新",
    otaBannerButton = "更新へ",
    readOnlyBannerPrefix = "監視のみモード：",
    rebindServiceBtn = "サービス再接続",
    grantShizukuBtn = "Shizuku を許可",
    openShizukuBtn = "Shizuku を開く",
    openDevSettingsBtn = "開発者向けオプション",
    reconnectGuideBtn = "ガイド",

    telemetryTitle = { chip -> "バッテリー＆$chip 計測" },
    stateCharging = "充電中",
    statePowerSave = "省電力モード",
    stateDischarging = "放電中",
    metricActiveBg = "稼働中BG",
    metricFrozen = "OS凍結済",
    killEngineTitle = "ワンタップ強制停止エンジン",
    killModeSmartChip = "スマート",
    killModeDeepChip = "ディープ＆ロック",
    killSmartDesc = { cand, frozen, chip ->
        "ホワイトリスト外の稼働中アプリ $cand 件を優先停止し、OS 凍結キャッシュ $frozen 件を保持して $chip の再起動負荷を抑えます。"
    },
    killDeepDesc = { cand ->
        "ディープ停止＆ロック：$cand 件のバックグラウンド実行・WakeLock を遮断し Restricted に降格してから強制停止します。"
    },
    executingText = "実行中...",
    killSmartButton = { c -> "稼働中バックグラウンドを停止 ($c)" },
    killDeepButton = { c -> "ディープ強制停止＆ロック ($c)" },
    lockedCountLabel = { c -> "$c 件をロック中（バックグラウンド再起動を遮断）" },
    unlockAllBtn = "すべて解除",
    memoryCardTitle = "メモリ監視＆解放",
    memModeStandardChip = "標準",
    memModeDeepChip = "ディープ",
    memReadingText = "メモリ情報を取得中...",
    memUsedFormat = { used, total, pct -> "使用 $used / $total GB（$pct%）" },
    memAvailFormat = { avail -> "空き $avail GB" },
    memCachedLabel = { mb -> "キャッシュ $mb MB" },
    memHighPressure = "メモリ負荷が高めです",
    memStandardDesc = "標準解放：TrimMemory と am kill-all で不要キャッシュを回収し、通知とホワイトリストを保持します。",
    memDeepDesc = "ディープ解放：ホワイトリスト外の全バックグラウンドを強制停止した上で am kill-all を実行します。",
    memLastReclaimed = { mb, before, after -> "前回 +$mb MB 解放（空き $before → $after GB）" },
    memLastTrimmed = { mode, count -> "前回の${mode}完了（$count 件のキャッシュ圧縮）" },
    memCleanStandardBtn = "ワンタップメモリ解放",
    memCleanDeepBtn = "ディープメモリ解放",
    trendCardTitle = "放電電流トレンド (mA)",
    trendLatestMa = { ma -> "最新 $ma mA" },
    trendCollecting = "計測中...",
    trendEmptyHint = "しばらく開いたままにするかクリーン後にグラフを表示します",
    topDrainersTitle = "高消費バックグラウンド",
    manageAllBtn = "すべて管理",
    noDrainersReady = { model -> "高消費の稼働中アプリはありません。$model の待機状態は良好です！" },
    noDrainersNeedShizuku = "Shizuku を許可すると稼働中プロセスと WakeLock を検出できます。",
    actionForceStop = "強制停止",
    actionForceStopAndLock = "停止＆ロック",
    wakeupBadge = { c -> "起動 $c 回" },

    restoreDialogTitle = "すべての初期権限を復元しますか？",
    restoreDialogBody = "変更前のスナップショットから AppOps バックグラウンド制限と Standby Bucket をすべて元に戻します。",
    restoreConfirmBtn = "復元する",
    cancelBtn = "キャンセル",
    searchAppPlaceholder = "アプリ名またはパッケージ名で検索...",
    restoreDefaultsDesc = "初期設定に復元",
    batchHighDrainLabel = "高消費 SNS / EC アプリを一括制限",
    applyOneTapBtn = "一括適用",
    bgRestrictedTag = "BG制限中",
    bgAllowedTag = "BG許可",
    bgRestrictTitle = "バックグラウンド実行を禁止 (RUN_ANY_IN_BACKGROUND)",
    bgRestrictSub = "非フォアグラウンド時の自動起動と定期ウェイクを遮断",
    wakeLockTitle = "WakeLock を制限（上級者向け）",
    wakeLockSub = "異常消費アプリのみ有効化を推奨",
    standbyBucketTitle = "App Standby Bucket 待機グループ",
    l0SystemLockedBtn = "L0 システム保護",
    removeWhitelistBtn = "保護を解除",
    addWhitelistBtn = "ホワイトリスト追加",
    unlockBtn = "ロック解除",
    alreadyStoppedBtn = "停止済",
    forceStopOnlyBtn = "停止のみ",
    pillLocked = "ロック中",
    pillActiveBg = "稼働中BG",
    pillFrozen = "OS凍結",

    rulesHeaderTitle = "省電力オートメーション",
    rulesHeaderSubtitle = "イベント駆動・低頻度チェックで条件終了時に自動復元",
    addBtn = "追加",
    ruleActiveBadge = "有効中",
    ruleTriggerPrefix = "条件：",
    deleteRuleDesc = "ルール削除",
    testRunBtn = "テスト実行",
    addRuleDialogTitle = "新規省電力ルール",
    ruleNameLabel = "ルール名",
    ruleNamePlaceholder = "例：外出時の省電力モード",
    triggerConditionLabel = "トリガー条件",
    batteryThresholdLabel = { p -> "バッテリー残量：≤ $p%" },
    thermalThresholdLabel = { t -> "温度しきい値：≥ $t°C" },
    ruleKillSmartChip = "スマート停止",
    ruleKillDeepChip = "ディープ停止",
    ruleCheckRestrictBucket = "Standby Bucket を Restricted に設定",
    ruleCheckRestrictBgOps = "バックグラウンド起動を制限 (AppOps)",
    ruleCheckPowerSaver = "システムの省電力モードを連動",
    saveBtn = "保存",

    appearanceCardTitle = "外観テーマと言語",
    themeModeSectionTitle = "テーマモード",
    darkStyleSectionTitle = "ダークスタイル（3 種類のダークテーマ）",
    darkStyleHint = "ダークモードまたは「システムに従う」のダーク時に適用。AMOLED ピュアブラックは有機EL省電力に最適です",
    dynamicColorTitle = "Material You ダイナミックカラー",
    dynamicColorSub = "Android 12+ で壁紙アクセントを反映（選択したダーク背景を保持）",
    languageSectionTitle = "表示言語",
    languageFollowSystem = "システムに従う",
    themeSavedToast = { t -> "テーマモードを「$t」に変更しました" },
    darkStyleSavedToast = { d -> "ダークスタイルを「$d」に変更しました" },
    languageSavedToast = { l -> "表示言語を「$l」に変更しました" },

    otaCardTitle = "OTA オンライン更新",
    otaAutoCheckTitle = "新バージョンの自動プッシュ通知",
    otaAutoCheckSub = "オンライン時に 6 時間ごとに低消費で更新確認",
    otaSourcePrefix = "更新元：",
    otaCheckingText = "オンライン更新を確認中...",
    otaUpToDateText = { v, src -> "最新バージョン v$v です（取得元：$src）" },
    otaFoundNewVersion = { v -> "新バージョン v$v が見つかりました" },
    otaVerifyingSha = "SHA-256 整合性を検証中...",
    otaReadyInstallBtn = { v -> "検証完了 · v$v を今すぐインストール" },
    otaRetryDownloadBtn = "再ダウンロード",
    otaDownloadAndInstallBtn = { v -> "v$v をダウンロードしてインストール" },
    otaSourceFieldLabel = "GitHub owner/repo または latest.json URL",
    otaSaveSourceBtn = "更新元を保存",
    otaCheckNowBtn = "今すぐ確認",
    otaHideSourceBtn = "閉じる",
    otaEditSourceBtn = "更新元を設定",

    shizukuCardTitle = "Shizuku デュアルトラック特権",
    shizukuOfflineBadge = "未接続",
    shizukuGrantNowBtn = "今すぐ許可",
    shizukuLaunchBtn = "Shizuku 起動",
    wirelessDebugBtn = "開発者設定",
    recheckBtn = "再確認",
    detectedDevicePrefix = "検出端末：",
    compatProfileLine = { oem -> "プロファイル：$oem · L0 システム保護有効" },
    capAvailable = "利用可",
    capPending = "未接続",
    systemLinkageTitle = "システム省電力連動",
    linkagePowerSaverTitle = "システム省電力モードを連動",
    linkagePowerSaverHyperOs = "low_power と HyperOS POWER_SAVE_MODE_OPEN を同期制御",
    linkagePowerSaverGeneric = "低残量時に settings put global low_power を自動切替",
    linkage60HzTitle = "低残量時に 60Hz リフレッシュレートへ固定",
    linkage60HzHyperOs = "HyperOS user_refresh_rate / peak_refresh_rate 対応・解除時に自動復元",
    linkage60HzGeneric = "充電開始・残量回復時に元のリフレッシュレートへ自動復元",
    auditLogTitle = "実行監査ログ",
    clearLogsBtn = "履歴消去",
    noAuditLogs = "実行履歴はまだありません",

    themeModeLabel = {
        when (it) {
            ThemeMode.FOLLOW_SYSTEM -> "システムに従う"
            ThemeMode.LIGHT -> "ライト"
            ThemeMode.DARK -> "ダーク"
        }
    },
    darkStyleLabel = {
        when (it) {
            DarkStyle.CHARCOAL -> "標準ダーク"
            DarkStyle.AMOLED_BLACK -> "AMOLED 純黒"
            DarkStyle.MIDNIGHT_BLUE -> "ミッドナイトブルー"
        }
    },
    appFilterLabel = {
        when (it) {
            AppListFilter.ALL -> "すべて"
            AppListFilter.RUNNING -> "稼働中"
            AppListFilter.LOCKED -> "ロック中"
            AppListFilter.RESTRICTED -> "制限中"
            AppListFilter.WHITELIST -> "保護対象"
        }
    },
    standbyBucketLabel = {
        when (it) {
            StandbyBucket.ACTIVE -> "アクティブ"
            StandbyBucket.WORKING_SET -> "常用"
            StandbyBucket.FREQUENT -> "標準"
            StandbyBucket.RARE -> "低頻度"
            StandbyBucket.RESTRICTED -> "制限"
        }
    },
    thermalSeverityLabel = {
        when (it) {
            ThermalSeverity.NONE -> "正常"
            ThermalSeverity.LIGHT -> "やや高温"
            ThermalSeverity.MODERATE -> "温度注意"
            ThermalSeverity.SEVERE -> "高温制御"
            ThermalSeverity.CRITICAL -> "過熱警告"
        }
    },
    triggerTypeLabel = {
        when (it) {
            TriggerType.BATTERY_LOW -> "低残量"
            TriggerType.NIGHT_SCHEDULE -> "夜間スケジュール"
            TriggerType.CHARGING_STATE -> "充電状態"
            TriggerType.TENSOR_THERMAL -> "温度保護"
        }
    },
    whitelistLevelLabel = {
        when (it) {
            WhitelistLevel.L0_SYSTEM_LOCKED -> "L0 中核"
            WhitelistLevel.L1_RECOMMENDED -> "L1 推奨保護"
            WhitelistLevel.L2_USER -> "L2 手動保護"
            WhitelistLevel.NONE -> "管理対象"
        }
    },
    processStateLabel = {
        when (it) {
            ProcessState.RUNNING_BACKGROUND -> "稼働中BG"
            ProcessState.CACHED_FROZEN -> "OS凍結"
            ProcessState.STOPPED -> "停止済"
            ProcessState.UNKNOWN -> "不明"
        }
    },
    memoryCleanModeLabel = {
        when (it) {
            MemoryCleanMode.STANDARD -> "標準解放"
            MemoryCleanMode.DEEP -> "ディープ解放"
        }
    }
)
