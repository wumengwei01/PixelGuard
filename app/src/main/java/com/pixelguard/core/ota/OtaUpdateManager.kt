package com.pixelguard.core.ota

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import com.pixelguard.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Handles online OTA release checking, streamed HTTPS APK download with progress callbacks,
 * ZIP/APK header & SHA-256 integrity verification, writable storage fallback, and Android 5.0+
 * FileProvider package installation handoff.
 */
class OtaUpdateManager(private val context: Context) {

    companion object {
        private const val CONNECT_TIMEOUT_MS = 12_000
        private const val READ_TIMEOUT_MS = 25_000
        private const val MAX_REDIRECTS = 6
        private const val MAX_MANIFEST_BYTES = 2 * 1024 * 1024 // 2 MB cap against malformed responses

        /**
         * Verifies standard ZIP/APK magic bytes (`PK\x03\x04`) so captive-portal HTML pages
         * or corrupted responses are rejected before PackageInstaller handoff.
         */
        fun hasValidApkZipHeader(firstBytes: ByteArray): Boolean {
            return firstBytes.size >= 4 &&
                firstBytes[0] == 0x50.toByte() &&
                firstBytes[1] == 0x4B.toByte() &&
                firstBytes[2] == 0x03.toByte() &&
                firstBytes[3] == 0x04.toByte()
        }

        fun isAllowedHttpUrl(url: String): Boolean {
            val lower = url.trim().lowercase()
            return lower.startsWith("https://") || lower.startsWith("http://")
        }
    }

    suspend fun checkForUpdate(feedUrlInput: String): OtaCheckStatus = withContext(Dispatchers.IO) {
        val candidates = OtaManifestParser.resolveCandidateFeedUrls(feedUrlInput)
        var lastError: Throwable? = null
        var sawUnparseableResponse = false

        for (url in candidates) {
            currentCoroutineContext().ensureActive()
            try {
                val rawBody = fetchTextWithRedirects(url)
                val release = OtaManifestParser.parseManifest(rawBody)
                if (release != null) {
                    val hasUpdate = OtaManifestParser.isNewerVersion(
                        remote = release,
                        currentVersionCode = BuildConfig.VERSION_CODE,
                        currentVersionName = BuildConfig.VERSION_NAME
                    )
                    return@withContext if (hasUpdate) {
                        OtaCheckStatus.UpdateAvailable(release)
                    } else {
                        OtaCheckStatus.UpToDate(
                            currentVersion = BuildConfig.VERSION_NAME,
                            checkedAtMs = System.currentTimeMillis()
                        )
                    }
                } else {
                    sawUnparseableResponse = true
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                lastError = t
            }
        }

        val msg = when {
            sawUnparseableResponse && lastError == null ->
                "無法解析更新清單格式（確認 Release 或 ota/latest.json 包含有效 APK 下載連結）"
            lastError?.message?.contains("404") == true ->
                "找不到更新發布頁（HTTP 404，請確認儲存庫已發布 OTA 清單或 Release）"
            lastError?.message?.contains("403") == true ->
                "更新伺服器暫時限流（HTTP 403），請稍後再試"
            lastError != null ->
                "檢查更新失敗：${lastError.message ?: lastError.javaClass.simpleName}"
            else ->
                "無法解析更新清單格式"
        }
        OtaCheckStatus.Error(msg)
    }

    suspend fun downloadAndVerifyApk(
        release: OtaReleaseInfo,
        onState: (OtaDownloadState) -> Unit
    ): OtaDownloadState = withContext(Dispatchers.IO) {
        val otaDir = resolveWritableOtaDirectory()
        // Prune older temporary APKs before downloading
        runCatching {
            otaDir.listFiles()?.forEach { old ->
                if (old.isFile && (old.name.endsWith(".apk") || old.name.endsWith(".part"))) {
                    old.delete()
                }
            }
        }

        val safeName = release.apkFileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .ifBlank { "PixelGuard-update.apk" }
        val targetFile = File(otaDir, safeName)
        val tmpFile = File(otaDir, "$safeName.part")

        var conn: HttpURLConnection? = null
        try {
            onState(OtaDownloadState.Downloading(0, 0L, release.apkSizeBytes))
            conn = openConnectionFollowingRedirects(release.apkUrl)
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = OtaDownloadState.Failed("下載 APK 失敗（HTTP $code）")
                onState(err)
                return@withContext err
            }

            val serverLength = readContentLengthCompat(conn)
            val totalBytes = serverLength.takeIf { it > 0L } ?: release.apkSizeBytes
            var downloaded = 0L
            var lastReportedPct = -1

            BufferedInputStream(conn.inputStream).use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        val pct = if (totalBytes > 0L) {
                            ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        } else {
                            0
                        }
                        if (pct != lastReportedPct) {
                            lastReportedPct = pct
                            onState(OtaDownloadState.Downloading(pct, downloaded, totalBytes))
                        }
                    }
                    output.flush()
                }
            }

            if (downloaded < 100_000L) {
                tmpFile.delete()
                val err = OtaDownloadState.Failed("下載檔案異常過小（可能非有效 APK 檔）")
                onState(err)
                return@withContext err
            }

            // Reject HTML captive-portal or corrupted non-ZIP files before SHA-256 / install
            val headerBytes = ByteArray(4)
            val headerRead = runCatching {
                FileInputStream(tmpFile).use { it.read(headerBytes) }
            }.getOrDefault(0)
            if (headerRead < 4 || !hasValidApkZipHeader(headerBytes)) {
                tmpFile.delete()
                val err = OtaDownloadState.Failed("下載內容非有效 APK 檔案（可能遇到 Wi-Fi 認證頁或檔案損毀）")
                onState(err)
                return@withContext err
            }

            // SHA-256 verification if provided in release metadata
            if (!release.sha256.isNullOrBlank()) {
                onState(OtaDownloadState.Verifying)
                val actualHash = computeSha256(tmpFile)
                if (!actualHash.equals(release.sha256, ignoreCase = true)) {
                    tmpFile.delete()
                    val err = OtaDownloadState.Failed("APK SHA-256 校驗不符，已中止安裝以確保安全")
                    onState(err)
                    return@withContext err
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }

            val ready = OtaDownloadState.ReadyToInstall(targetFile.absolutePath, release)
            onState(ready)
            ready
        } catch (ce: CancellationException) {
            tmpFile.delete()
            throw ce
        } catch (t: Throwable) {
            tmpFile.delete()
            val err = OtaDownloadState.Failed("下載失敗：${t.message ?: t.javaClass.simpleName}")
            onState(err)
            err
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /**
     * Hands the verified APK to Android's native PackageInstaller via FileProvider.
     * Supports Android 5.0 (API 21) through Android 16+ cleanly.
     */
    fun launchApkInstaller(apkFilePath: String): Pair<Boolean, String> {
        val file = File(apkFilePath)
        if (!file.exists()) {
            return false to "找不到已下載的更新安裝檔，請重新下載"
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(settingsIntent) }
            return false to "請先允許 PixelGuard「安裝未知應用程式」，授權後再點一次「立即安裝」"
        }

        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            // On Android 5.0-6.0 (API 21-23), explicitly grant URI permission to resolved installers
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                runCatching {
                    val resolved = context.packageManager.queryIntentActivities(
                        installIntent,
                        PackageManager.MATCH_DEFAULT_ONLY
                    )
                    for (ri in resolved) {
                        context.grantUriPermission(
                            ri.activityInfo.packageName,
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                }
            }

            runCatching {
                context.startActivity(installIntent)
            }.onFailure {
                @Suppress("DEPRECATION")
                val legacyIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                    data = uri
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(legacyIntent)
            }
            true to "已開啟系統更新安裝程式"
        } catch (t: Throwable) {
            false to "無法啟動安裝程式：${t.message ?: t.javaClass.simpleName}"
        }
    }

    private fun readContentLengthCompat(conn: HttpURLConnection): Long {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return conn.contentLengthLong
        }
        return conn.getHeaderField("Content-Length")?.toLongOrNull() ?: conn.contentLength.toLong()
    }

    private fun resolveWritableOtaDirectory(): File {
        val candidates = listOfNotNull(
            runCatching { context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) }.getOrNull()?.let { File(it, "ota") },
            File(context.filesDir, "ota"),
            File(context.cacheDir, "ota")
        )
        for (dir in candidates) {
            val ok = runCatching {
                (dir.exists() || dir.mkdirs()) && dir.canWrite()
            }.getOrDefault(false)
            if (ok) return dir
        }
        return File(context.cacheDir, "ota").apply { mkdirs() }
    }

    private fun fetchTextWithRedirects(url: String): String {
        val conn = openConnectionFollowingRedirects(url, acceptJson = true)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            val bytes = BufferedInputStream(conn.inputStream).use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val r = input.read(buf)
                    if (r <= 0) break
                    total += r
                    if (total > MAX_MANIFEST_BYTES) {
                        throw IllegalStateException("OTA 清單檔案過大")
                    }
                    out.write(buf, 0, r)
                }
                out.toByteArray()
            }
            return bytes.toString(Charsets.UTF_8)
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun openConnectionFollowingRedirects(
        startUrl: String,
        acceptJson: Boolean = false
    ): HttpURLConnection {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS) {
            if (!isAllowedHttpUrl(currentUrl)) {
                throw IllegalArgumentException("不支援的連線協定：$currentUrl")
            }
            val rawConn = URL(currentUrl).openConnection()
            val conn = rawConn as? HttpURLConnection
                ?: throw IllegalStateException("無法建立 HTTP 連線")
            conn.apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", "PixelGuard-OTA/${BuildConfig.VERSION_NAME}")
                if (acceptJson) {
                    setRequestProperty("Accept", "application/vnd.github+json, application/json")
                }
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("HTTP $code without Location")
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects")
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = fis.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
