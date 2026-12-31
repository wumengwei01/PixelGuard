package com.pixelguard.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixelguard.BuildConfig
import com.pixelguard.core.ota.OtaCheckStatus
import com.pixelguard.core.ota.OtaDownloadState
import com.pixelguard.core.ota.OtaReleaseInfo
import com.pixelguard.ui.PixelGuardUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    state: PixelGuardUiState,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onTogglePowerSaverLinkage: (Boolean) -> Unit,
    onToggle60HzLinkage: (Boolean) -> Unit,
    onToggleAutoCheckOta: (Boolean) -> Unit,
    onSaveOtaFeedUrl: (String) -> Unit,
    onCheckOtaNow: () -> Unit,
    onDownloadOta: (OtaReleaseInfo) -> Unit,
    onInstallOtaFile: (String) -> Unit,
    onClearLogs: () -> Unit
) {
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 0. OTA Online Push Update Card
        item {
            OtaUpdateCard(
                otaStatus = state.otaStatus,
                otaDownload = state.otaDownload,
                feedUrl = state.preferences.otaFeedUrl,
                autoCheckEnabled = state.preferences.autoCheckOtaEnabled,
                onToggleAutoCheck = onToggleAutoCheckOta,
                onSaveFeedUrl = onSaveOtaFeedUrl,
                onCheckNow = onCheckOtaNow,
                onDownload = onDownloadOta,
                onInstallFile = onInstallOtaFile
            )
        }

        // 1. Shizuku Dual-Track Diagnostics Card
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Shizuku 雙軌特權通道",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = CircleShape,
                            color = if (state.shizuku.isReady) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            }
                        ) {
                            Text(
                                text = if (state.shizuku.isReady) "UID ${state.shizuku.serverUid}" else "未連線",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (state.shizuku.isReady) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                }
                            )
                        }
                    }

                    Text(
                        text = state.shizuku.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!state.shizuku.isReady && state.shizuku.isBinderAlive) {
                            Button(onClick = onRequestPermission) { Text("立即授權") }
                        } else if (!state.shizuku.isReady) {
                            Button(onClick = onOpenShizuku) { Text("啟動 Shizuku") }
                        }
                        FilledTonalButton(onClick = onOpenDeveloperOptions) {
                            Text("無線偵錯設定")
                        }
                        OutlinedButton(onClick = onRefresh) { Text("重檢") }
                    }

                    if (!state.shizuku.isReady) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                when {
                                    state.device.sdkInt < 23 -> {
                                        Text(
                                            text = "Android 5.x 相容監控模式說明：",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text("• 已完整啟用電量、電流、機身溫度、RAM 監控與 OTA 線上更新", style = MaterialTheme.typography.bodySmall)
                                        Text("• Shizuku 免 Root 特權服務官方需 Android 6.0 (API 23) 以上方可使用", style = MaterialTheme.typography.bodySmall)
                                    }
                                    state.device.sdkInt < 30 -> {
                                        Text(
                                            text = "${state.device.oemFamily.labelZh}（Android 6–10）Shizuku 啟動步驟：",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text("1. 開啟「開發人員選項 → USB 偵錯」並以傳輸線連接電腦", style = MaterialTheme.typography.bodySmall)
                                        Text("2. 依照 Shizuku App 內指示執行 adb shell 指令啟動服務", style = MaterialTheme.typography.bodySmall)
                                        Text("3. 返回 PixelGuard 點擊「立即授權」即可運作（部分進階 Standby 需 Android 9+）", style = MaterialTheme.typography.bodySmall)
                                    }
                                    else -> {
                                        Text(
                                            text = "${state.device.oemFamily.labelZh} 免電腦無線偵錯啟動步驟：",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text("1. 開啟「開發人員選項 → 無線偵錯」", style = MaterialTheme.typography.bodySmall)
                                        if (state.device.isHyperOsFamily) {
                                            Text("2. HyperOS 請同步開啟「USB 偵錯（安全設定）」（需登入小米帳號）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                            Text("3. 開啟 Shizuku 點擊「透過無線偵錯啟動」，完成後返回授權", style = MaterialTheme.typography.bodySmall)
                                        } else {
                                            Text("2. 開啟 Shizuku App 點擊「透過無線偵錯啟動」", style = MaterialTheme.typography.bodySmall)
                                            Text("3. 返回 PixelGuard 點擊「立即授權」即可免 Root 運作", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Detected device & OEM summary strip
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "偵測裝置：${state.device.model}（${state.device.chipLabel} · ${state.device.androidVersionLabel}）",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "相容設定檔：${state.device.oemFamily.labelZh} · L0 系統核心白名單已自動啟用",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (state.device.isHyperOsFamily) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Xiaomi / POCO HyperOS 穩定運作建議",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = "• 開發人員選項開啟「USB 偵錯（安全設定）」以允許 AppOps 與更新率聯動",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = "• 於系統「省電策略」將 Shizuku 與 PixelGuard 設為「無限制」並開啟「自啟動」",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = "• 手機管家、POCO 桌面、小米推播框架已自動納入 L0 保護絕不誤殺",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }

                    state.capabilities.forEach { cap ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cap.code,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = cap.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = if (cap.available) "可用" else "待連線",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (cap.available) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. System Linkage Settings
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "系統級省電聯動設定",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("允許聯動系統省電模式", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                text = if (state.device.isHyperOsFamily) {
                                    "同步控制 low_power 與 HyperOS POWER_SAVE_MODE_OPEN"
                                } else {
                                    "低電量規則可透過 settings put global low_power 自動開關"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.preferences.allowSystemPowerSaverLinkage,
                            onCheckedChange = onTogglePowerSaverLinkage
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("允許低電量鎖定 60Hz 更新率", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                text = if (state.device.isHyperOsFamily) {
                                    "相容 HyperOS user_refresh_rate 與 peak_refresh_rate，離開低電量自動還原"
                                } else {
                                    "離開低電量或充電時自動還原原本流暢顯示更新率設定"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.preferences.allow60HzLinkage,
                            onCheckedChange = onToggle60HzLinkage
                        )
                    }
                }
            }
        }

        // 3. Audit Log Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "操作稽核日誌",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onClearLogs) {
                    Text("清除紀錄")
                }
            }
        }

        if (state.auditLogs.isEmpty()) {
            item {
                Text(
                    text = "尚無執行紀錄",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(state.auditLogs, key = { it.id }) { entry ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "[${entry.source.tag}]",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = timeFormat.format(Date(entry.timestampMs)),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = entry.summary,
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (entry.commandPreview.isNotBlank()) {
                            Text(
                                text = entry.commandPreview,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OtaUpdateCard(
    otaStatus: OtaCheckStatus,
    otaDownload: OtaDownloadState,
    feedUrl: String,
    autoCheckEnabled: Boolean,
    onToggleAutoCheck: (Boolean) -> Unit,
    onSaveFeedUrl: (String) -> Unit,
    onCheckNow: () -> Unit,
    onDownload: (OtaReleaseInfo) -> Unit,
    onInstallFile: (String) -> Unit
) {
    var editingUrl by remember { mutableStateOf(feedUrl) }
    var showFeedEditor by remember { mutableStateOf(false) }

    LaunchedEffect(feedUrl) {
        editingUrl = feedUrl
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "OTA 線上推送更新",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                ) {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "背景自動推送新版本通知",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "每 6 小時於連網時低耗電檢查 GitHub Releases",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
                Switch(
                    checked = autoCheckEnabled,
                    onCheckedChange = onToggleAutoCheck
                )
            }

            // Status panel
            when (otaStatus) {
                OtaCheckStatus.Idle -> {
                    Text(
                        text = "更新來源：$feedUrl",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                OtaCheckStatus.Checking -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "正在連線檢查線上新版本...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                is OtaCheckStatus.UpToDate -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                    ) {
                        Text(
                            text = "目前已是最新版本 v${otaStatus.currentVersion}（來源：$feedUrl）",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                is OtaCheckStatus.Error -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = otaStatus.message,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
                is OtaCheckStatus.UpdateAvailable -> {
                    val release = otaStatus.release
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "發現新版本 v${release.versionName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (release.apkSizeBytes > 0L) {
                                    Text(
                                        text = "%.1f MB".format(release.apkSizeBytes / (1024f * 1024f)),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (release.changelog.isNotBlank()) {
                                Text(
                                    text = release.changelog.take(360),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            when (otaDownload) {
                                is OtaDownloadState.Downloading -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        LinearProgressIndicator(
                                            progress = { (otaDownload.percent / 100f).coerceIn(0f, 1f) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(8.dp)
                                                .clip(CircleShape)
                                        )
                                        Text(
                                            text = "下載中 ${otaDownload.percent}%（%.1f MB）".format(
                                                otaDownload.downloadedBytes / (1024f * 1024f)
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                OtaDownloadState.Verifying -> {
                                    Text(
                                        text = "正在執行 SHA-256 完整性校驗...",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                is OtaDownloadState.ReadyToInstall -> {
                                    Button(
                                        onClick = { onInstallFile(otaDownload.filePath) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = CircleShape
                                    ) {
                                        Text("校驗通過 · 立即安裝 v${release.versionName}")
                                    }
                                }
                                is OtaDownloadState.Failed -> {
                                    Text(
                                        text = otaDownload.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Button(
                                        onClick = { onDownload(release) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = CircleShape
                                    ) {
                                        Text("重新下載更新")
                                    }
                                }
                                OtaDownloadState.Idle -> {
                                    Button(
                                        onClick = { onDownload(release) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = CircleShape
                                    ) {
                                        Text("立即下載並安裝 v${release.versionName}")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showFeedEditor) {
                OutlinedTextField(
                    value = editingUrl,
                    onValueChange = { editingUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("GitHub owner/repo 或 latest.json 網址") },
                    placeholder = { Text("wumengwei01/PixelGuard") }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { showFeedEditor = false }) { Text("取消") }
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = {
                        onSaveFeedUrl(editingUrl)
                        showFeedEditor = false
                    }) { Text("儲存來源") }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onCheckNow,
                    enabled = otaStatus !is OtaCheckStatus.Checking
                ) {
                    Text("立即檢查更新")
                }
                FilledTonalButton(onClick = { showFeedEditor = !showFeedEditor }) {
                    Text(if (showFeedEditor) "收合來源" else "設定更新來源")
                }
            }
        }
    }
}
