package com.pixelguard.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixelguard.core.ota.OtaCheckStatus
import com.pixelguard.core.shizuku.ShizukuBridge
import com.pixelguard.ui.screens.AppsControlScreen
import com.pixelguard.ui.screens.DashboardScreen
import com.pixelguard.ui.screens.DiagnosticsScreen
import com.pixelguard.ui.screens.RulesScreen

private data class NavTab(val label: String, val icon: ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PixelGuardRootScreen(
    viewModel: PixelGuardViewModel,
    requestedTab: Int = 0,
    requestedTabNonce: Int = 0
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val s = com.pixelguard.ui.i18n.LocalAppStrings.current
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(requestedTab) }

    LaunchedEffect(requestedTab, requestedTabNonce) {
        if (requestedTabNonce > 0 && requestedTab in 0..3) {
            selectedTab = requestedTab
        }
    }

    val tabs = remember(s) {
        listOf(
            NavTab(s.tabOverview, Icons.Rounded.Dashboard),
            NavTab(s.tabApps, Icons.Rounded.Shield),
            NavTab(s.tabRules, Icons.Rounded.Bolt),
            NavTab(s.tabSettings, Icons.Rounded.Terminal)
        )
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "PixelGuard",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                actions = {
                    AssistChip(
                        onClick = { selectedTab = 3 },
                        label = {
                            Text(
                                text = if (state.shizuku.isReady) s.shizukuReadyChip else s.shizukuOfflineChip,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (state.shizuku.isReady) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = if (state.shizuku.isReady) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                            labelColor = if (state.shizuku.isReady) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            },
                            leadingIconContentColor = if (state.shizuku.isReady) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            }
                        )
                    )
                    IconButton(onClick = { viewModel.refreshNow() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = s.refreshScanDesc)
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { idx, tab ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val otaAvailable = state.otaStatus as? OtaCheckStatus.UpdateAvailable
            if (otaAvailable != null && selectedTab != 3) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s.otaBannerTitle(otaAvailable.release.versionName),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = s.otaBannerSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        FilledTonalButton(onClick = { selectedTab = 3 }) {
                            Text(s.otaBannerButton)
                        }
                    }
                }
            }

            if (!state.shizuku.isReady) {
                ShizukuStatusBanner(
                    statusMessage = state.shizuku.statusMessage,
                    isBinderAlive = state.shizuku.isBinderAlive,
                    isPermissionGranted = state.shizuku.isPermissionGranted,
                    isInstalled = state.shizuku.isInstalled,
                    onRequestPermission = { viewModel.requestShizukuPermission() },
                    onOpenShizuku = { openShizukuOrDevSettings(context, state.shizuku.isInstalled) },
                    onOpenGuide = { selectedTab = 3 }
                )
            }

            when (selectedTab) {
                0 -> DashboardScreen(
                    state = state,
                    onSetKillMode = viewModel::setKillMode,
                    onOneTapKill = viewModel::executeOneTapKill,
                    onUnlockAllLocked = viewModel::unlockAllLockedApps,
                    onSetMemoryCleanMode = viewModel::setMemoryCleanMode,
                    onCleanMemory = viewModel::executeMemoryClean,
                    onSetHyperOsPowerMode = viewModel::setHyperOsPowerMode,
                    onSetVoltageGuardEnabled = viewModel::setVoltageGuardEnabled,
                    onSetVoltageThresholdMv = viewModel::setVoltageAlertThresholdMv,
                    onSetThermalCapC = viewModel::setChargingThermalCapC,
                    onSetNotifyUnplug = viewModel::setVoltageNotifyUnplug,
                    onSetAutoMitigate = viewModel::setVoltageAutoMitigateLoad,
                    onOpenBatteryProtection = { openHyperOsBatteryProtection(context, state.device.isHyperOsFamily) },
                    onOpenDeveloperOptions = { openDeveloperOptions(context) },
                    onForceStopSingle = viewModel::forceStopSingle,
                    onForceStopAndLockSingle = viewModel::forceStopAndLockSingle,
                    onNavigateToApps = { selectedTab = 1 }
                )
                1 -> AppsControlScreen(
                    state = state,
                    onSearchChange = viewModel::updateSearchQuery,
                    onFilterChange = viewModel::setAppFilter,
                    onToggleBgRestrict = viewModel::setAppBackgroundRestricted,
                    onToggleWakeLockRestrict = viewModel::setAppWakeLockRestricted,
                    onSetBucket = viewModel::setAppStandbyBucket,
                    onToggleWhitelist = viewModel::toggleWhitelist,
                    onForceStopSingle = viewModel::forceStopSingle,
                    onForceStopAndLockSingle = viewModel::forceStopAndLockSingle,
                    onUnlockSingle = viewModel::unlockSingleApp,
                    onApplyRecommended = viewModel::applyRecommendedPolicies,
                    onRestoreAllDefaults = viewModel::restoreAllDefaults
                )
                2 -> RulesScreen(
                    state = state,
                    onToggleRule = viewModel::toggleRuleEnabled,
                    onTestRunRule = viewModel::testRunRule,
                    onAddCustomRule = viewModel::addCustomRule,
                    onDeleteRule = viewModel::deleteCustomRule
                )
                3 -> DiagnosticsScreen(
                    state = state,
                    onRequestPermission = viewModel::requestShizukuPermission,
                    onRefresh = viewModel::refreshNow,
                    onOpenShizuku = { openShizukuOrDevSettings(context, state.shizuku.isInstalled) },
                    onOpenDeveloperOptions = { openDeveloperOptions(context) },
                    onTogglePowerSaverLinkage = viewModel::setSystemPowerSaverLinkage,
                    onToggle60HzLinkage = viewModel::set60HzLinkage,
                    onSetThemeMode = viewModel::setThemeMode,
                    onSetDarkStyle = viewModel::setDarkStyle,
                    onToggleDynamicColor = viewModel::setDynamicColorEnabled,
                    onSetAppLanguage = viewModel::setAppLanguage,
                    onToggleAutoCheckOta = viewModel::setAutoCheckOta,
                    onSaveOtaFeedUrl = viewModel::saveOtaFeedUrl,
                    onCheckOtaNow = viewModel::checkForOtaUpdate,
                    onDownloadOta = viewModel::downloadAndInstallOta,
                    onInstallOtaFile = viewModel::installDownloadedOta,
                    onClearLogs = viewModel::clearAuditLogs
                )
            }
        }
    }
}

@Composable
private fun ShizukuStatusBanner(
    statusMessage: String,
    isBinderAlive: Boolean,
    isPermissionGranted: Boolean,
    isInstalled: Boolean,
    onRequestPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenGuide: () -> Unit
) {
    val s = com.pixelguard.ui.i18n.LocalAppStrings.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "${s.readOnlyBannerPrefix}$statusMessage",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isBinderAlive) {
                    FilledTonalButton(onClick = onRequestPermission) {
                        Text(if (isPermissionGranted) s.rebindServiceBtn else s.grantShizukuBtn)
                    }
                } else {
                    FilledTonalButton(onClick = onOpenShizuku) {
                        Text(if (isInstalled) s.openShizukuBtn else s.openDevSettingsBtn)
                    }
                }
                TextButton(onClick = onOpenGuide) {
                    Text(s.reconnectGuideBtn)
                }
            }
        }
    }
}

private fun openShizukuOrDevSettings(context: Context, isInstalled: Boolean) {
    if (isInstalled) {
        val launch = context.packageManager.getLaunchIntentForPackage(ShizukuBridge.SHIZUKU_MANAGER_PACKAGE)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(launch) }
            return
        }
    }
    openDeveloperOptions(context)
}

private fun openDeveloperOptions(context: Context) {
    val devIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(devIntent) }.onFailure {
        val fallback = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(fallback) }
    }
}

private fun openHyperOsBatteryProtection(context: Context, isHyperOs: Boolean) {
    val candidates = buildList {
        if (isHyperOs) {
            // HyperOS 3 / OS 4 native Battery Protection & Battery Settings entries
            add(
                Intent().setClassName(
                    "com.miui.securitycenter",
                    "com.miui.powercenter.PowerSettings"
                )
            )
            add(
                Intent().setClassName(
                    "com.miui.securitycenter",
                    "com.miui.powercenter.PowerMainActivity"
                )
            )
        }
        add(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP_MR1) {
            add(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        }
        add(Intent(Settings.ACTION_SETTINGS))
    }
    for (intent in candidates) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) {
            return
        }
    }
}
