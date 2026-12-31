package com.pixelguard.core.ota

data class OtaReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long = 0L,
    val sha256: String? = null,
    val changelog: String = "",
    val publishedAt: String = "",
    val releasePageUrl: String = ""
)

sealed interface OtaCheckStatus {
    data object Idle : OtaCheckStatus
    data object Checking : OtaCheckStatus
    data class UpToDate(val currentVersion: String, val checkedAtMs: Long) : OtaCheckStatus
    data class UpdateAvailable(val release: OtaReleaseInfo) : OtaCheckStatus
    data class Error(val message: String) : OtaCheckStatus
}

sealed interface OtaDownloadState {
    data object Idle : OtaDownloadState
    data class Downloading(
        val percent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : OtaDownloadState
    data object Verifying : OtaDownloadState
    data class ReadyToInstall(val filePath: String, val release: OtaReleaseInfo) : OtaDownloadState
    data class Failed(val message: String) : OtaDownloadState
}
