package com.pixelguard.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.ProcessState
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.core.model.WhitelistLevel
import com.pixelguard.ui.AppListFilter
import com.pixelguard.ui.PixelGuardUiState

@Composable
fun AppsControlScreen(
    state: PixelGuardUiState,
    onSearchChange: (String) -> Unit,
    onFilterChange: (AppListFilter) -> Unit,
    onToggleBgRestrict: (ManagedAppInfo, Boolean) -> Unit,
    onToggleWakeLockRestrict: (ManagedAppInfo, Boolean) -> Unit,
    onSetBucket: (ManagedAppInfo, StandbyBucket) -> Unit,
    onToggleWhitelist: (ManagedAppInfo) -> Unit,
    onForceStopSingle: (ManagedAppInfo) -> Unit,
    onForceStopAndLockSingle: (ManagedAppInfo) -> Unit,
    onUnlockSingle: (ManagedAppInfo) -> Unit,
    onApplyRecommended: () -> Unit,
    onRestoreAllDefaults: () -> Unit
) {
    val s = com.pixelguard.ui.i18n.LocalAppStrings.current
    var expandedPkg by remember { mutableStateOf<String?>(null) }
    var showRestoreDialog by remember { mutableStateOf(false) }

    val filteredApps = remember(state.apps, state.searchQuery, state.appFilter) {
        val q = state.searchQuery.trim().lowercase()
        state.apps.filter { app ->
            if (q.isNotEmpty() &&
                !app.appName.lowercase().contains(q) &&
                !app.packageName.lowercase().contains(q)
            ) {
                return@filter false
            }
            when (state.appFilter) {
                AppListFilter.ALL -> true
                AppListFilter.RUNNING -> app.processState == ProcessState.RUNNING_BACKGROUND
                AppListFilter.LOCKED -> app.isDeepLocked
                AppListFilter.RESTRICTED -> app.backgroundRestricted ||
                    app.standbyBucket == StandbyBucket.RARE ||
                    app.standbyBucket == StandbyBucket.RESTRICTED
                AppListFilter.WHITELIST -> app.whitelistLevel != WhitelistLevel.NONE
            }
        }
    }

    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            title = { Text(s.restoreDialogTitle) },
            text = { Text(s.restoreDialogBody) },
            confirmButton = {
                Button(onClick = {
                    showRestoreDialog = false
                    onRestoreAllDefaults()
                }) { Text(s.restoreConfirmBtn) }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDialog = false }) { Text(s.cancelBtn) }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Search + Restore Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                placeholder = { Text(s.searchAppPlaceholder) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) }
            )
            FilledTonalButton(
                onClick = { showRestoreDialog = true },
                enabled = state.shizuku.isReady && !state.isBusyAction,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Icon(Icons.Rounded.Restore, contentDescription = s.restoreDefaultsDesc)
            }
        }

        // Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppListFilter.entries.forEach { f ->
                com.pixelguard.ui.components.PixelOptionChip(
                    selected = state.appFilter == f,
                    onClick = { onFilterChange(f) },
                    label = s.appFilterLabel(f)
                )
            }
        }

        // Batch Recommended Preset Bar
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.secondaryContainer
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = s.batchHighDrainLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onApplyRecommended,
                    enabled = state.shizuku.isReady && !state.isBusyAction,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(s.applyOneTapBtn)
                }
            }
        }

        // App Cards List
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filteredApps, key = { it.packageName }) { app ->
                AppControlCard(
                    app = app,
                    expanded = expandedPkg == app.packageName,
                    shizukuReady = state.shizuku.isReady && !state.isBusyAction,
                    onToggleExpand = {
                        expandedPkg = if (expandedPkg == app.packageName) null else app.packageName
                    },
                    onToggleBgRestrict = { onToggleBgRestrict(app, !app.backgroundRestricted) },
                    onToggleWakeLockRestrict = { onToggleWakeLockRestrict(app, !app.wakeLockRestricted) },
                    onSetBucket = { bucket -> onSetBucket(app, bucket) },
                    onToggleWhitelist = { onToggleWhitelist(app) },
                    onForceStop = { onForceStopSingle(app) },
                    onForceStopAndLock = { onForceStopAndLockSingle(app) },
                    onUnlock = { onUnlockSingle(app) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppControlCard(
    app: ManagedAppInfo,
    expanded: Boolean,
    shizukuReady: Boolean,
    onToggleExpand: () -> Unit,
    onToggleBgRestrict: () -> Unit,
    onToggleWakeLockRestrict: () -> Unit,
    onSetBucket: (StandbyBucket) -> Unit,
    onToggleWhitelist: () -> Unit,
    onForceStop: () -> Unit,
    onForceStopAndLock: () -> Unit,
    onUnlock: () -> Unit
) {
    val s = com.pixelguard.ui.i18n.LocalAppStrings.current
    val isLocked = app.whitelistLevel == WhitelistLevel.L0_SYSTEM_LOCKED

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = app.appName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        StatusPill(app = app)
                    }
                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = app.standbyBucket.labelEn,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (app.backgroundRestricted) s.bgRestrictedTag else s.bgAllowedTag,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (app.backgroundRestricted) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider()

                    Text(
                        text = "${app.category} · ${app.statusNote}" +
                            if (app.alarmWakeupCount > 0) " · ${s.wakeupBadge(app.alarmWakeupCount)}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.bgRestrictTitle, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text(s.bgRestrictSub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = app.backgroundRestricted,
                            onCheckedChange = { onToggleBgRestrict() },
                            enabled = shizukuReady && !isLocked
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.wakeLockTitle, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text(s.wakeLockSub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = app.wakeLockRestricted,
                            onCheckedChange = { onToggleWakeLockRestrict() },
                            enabled = shizukuReady && !isLocked
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = s.standbyBucketTitle,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StandbyBucket.entries.forEach { bucket ->
                                com.pixelguard.ui.components.PixelOptionChip(
                                    selected = app.standbyBucket == bucket,
                                    onClick = { onSetBucket(bucket) },
                                    enabled = shizukuReady && !isLocked,
                                    label = s.standbyBucketLabel(bucket),
                                    showCheckIcon = false
                                )
                            }
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onToggleWhitelist,
                            enabled = !isLocked
                        ) {
                            Text(
                                when {
                                    isLocked -> s.l0SystemLockedBtn
                                    app.whitelistLevel != WhitelistLevel.NONE -> s.removeWhitelistBtn
                                    else -> s.addWhitelistBtn
                                }
                            )
                        }

                        if (app.isDeepLocked) {
                            FilledTonalButton(
                                onClick = onUnlock,
                                enabled = shizukuReady && !isLocked
                            ) {
                                Text(s.unlockBtn)
                            }
                        } else {
                            Button(
                                onClick = onForceStopAndLock,
                                enabled = shizukuReady && !app.isProtected
                            ) {
                                Text(s.actionForceStopAndLock)
                            }
                        }

                        OutlinedButton(
                            onClick = onForceStop,
                            enabled = shizukuReady && !app.isProtected && app.processState != ProcessState.STOPPED
                        ) {
                            Text(if (app.processState == ProcessState.STOPPED) s.alreadyStoppedBtn else s.forceStopOnlyBtn)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(app: ManagedAppInfo) {
    val s = com.pixelguard.ui.i18n.LocalAppStrings.current
    val (label, bg, fg) = when {
        app.whitelistLevel != WhitelistLevel.NONE -> Triple(
            s.whitelistLevelLabel(app.whitelistLevel),
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        app.isDeepLocked -> Triple(
            s.pillLocked,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        app.processState == ProcessState.RUNNING_BACKGROUND -> Triple(
            s.pillActiveBg,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        app.processState == ProcessState.CACHED_FROZEN -> Triple(
            s.pillFrozen,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        else -> Triple(
            s.processStateLabel(app.processState),
            MaterialTheme.colorScheme.surface,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    Surface(shape = CircleShape, color = bg) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Medium
        )
    }
}
