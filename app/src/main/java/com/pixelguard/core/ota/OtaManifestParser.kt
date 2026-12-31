package com.pixelguard.core.ota

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Pure-Kotlin OTA manifest parser supporting:
 *  1. GitHub Releases API (`owner/repo`, `https://github.com/owner/repo`, or `/releases/latest` JSON)
 *  2. Standard custom `latest.json` manifest (`versionCode`, `versionName`, `apkUrl`, `sha256`, `changelog`)
 *  3. Google Drive shared file links (auto-normalized to direct download URL)
 */
object OtaManifestParser {

    const val DEFAULT_GITHUB_REPO = "wumengwei01/PixelGuard"
    const val DEFAULT_OTA_FEED_URL = "https://raw.githubusercontent.com/$DEFAULT_GITHUB_REPO/ota/latest.json"

    private val json = Json { ignoreUnknownKeys = true }
    private val OWNER_REPO_REGEX = Regex("""^[a-zA-Z0-9_.-]+/[a-zA-Z0-9_.-]+$""")
    private val GITHUB_URL_REGEX = Regex("""^https?://github\.com/([a-zA-Z0-9_.-]+)/([a-zA-Z0-9_.-]+)(?:/.*)?$""")
    private val DRIVE_FILE_REGEX = Regex("""^https?://drive\.google\.com/file/d/([a-zA-Z0-9_-]+)""")
    private val SHA256_REGEX = Regex("""(?i)(?:sha-?256\s*[:=]\s*`?)([0-9a-f]{64})""")
    private val VERSION_CODE_REGEX = Regex("""(?i)versionCode\s*[:=]\s*(\d+)""")

    /**
     * Resolves ordered candidate manifest URLs for resilience:
     * For GitHub repositories, checks the CDN-backed `ota` branch `latest.json` first
     * (no 60 req/hr unauthenticated API rate limit on mobile networks), then falls back
     * to GitHub Releases API and `main/ota/latest.json`.
     */
    fun resolveCandidateFeedUrls(rawInput: String): List<String> {
        val trimmed = rawInput.trim()
        val repoSpec = when {
            trimmed.isEmpty() -> DEFAULT_GITHUB_REPO
            OWNER_REPO_REGEX.matches(trimmed) -> trimmed
            else -> {
                val ghMatch = GITHUB_URL_REGEX.find(trimmed)
                if (ghMatch != null) {
                    val owner = ghMatch.groupValues[1]
                    val repo = ghMatch.groupValues[2].removeSuffix(".git")
                    "$owner/$repo"
                } else {
                    null
                }
            }
        }
        if (repoSpec != null) {
            return listOf(
                "https://raw.githubusercontent.com/$repoSpec/ota/latest.json",
                "https://api.github.com/repos/$repoSpec/releases/latest",
                "https://raw.githubusercontent.com/$repoSpec/main/ota/latest.json"
            )
        }

        val driveMatch = DRIVE_FILE_REGEX.find(trimmed)
        if (driveMatch != null) {
            val fileId = driveMatch.groupValues[1]
            return listOf("https://drive.google.com/uc?export=download&id=$fileId")
        }

        return listOf(trimmed)
    }

    fun normalizeFeedUrl(rawInput: String): String =
        resolveCandidateFeedUrls(rawInput).first()

    fun parseManifest(rawJson: String): OtaReleaseInfo? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        return if (root.containsKey("apkUrl")) {
            parseCustomJson(root)
        } else if (root.containsKey("tag_name") && root.containsKey("assets")) {
            parseGitHubReleaseJson(root)
        } else {
            null
        }
    }

    private fun parseCustomJson(root: JsonObject): OtaReleaseInfo? {
        val apkUrl = root["apkUrl"]?.jsonPrimitive?.contentOrNull?.trim() ?: return null
        if (apkUrl.isEmpty()) return null
        val versionName = root["versionName"]?.jsonPrimitive?.contentOrNull?.trim()?.removePrefix("v")
            ?: return null
        val versionCode = root["versionCode"]?.jsonPrimitive?.intOrNull ?: 0
        val fileName = root["apkFileName"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "PixelGuard-v$versionName.apk"
        val sizeBytes = root["apkSizeBytes"]?.jsonPrimitive?.longOrNull ?: 0L
        val sha256 = root["sha256"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase()
            ?.takeIf { it.length == 64 }
        val changelog = root["changelog"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val publishedAt = root["publishedAt"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val releasePageUrl = root["releasePageUrl"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

        return OtaReleaseInfo(
            versionCode = versionCode,
            versionName = versionName,
            apkUrl = normalizeDirectDownloadUrl(apkUrl),
            apkFileName = fileName,
            apkSizeBytes = sizeBytes,
            sha256 = sha256,
            changelog = changelog,
            publishedAt = publishedAt,
            releasePageUrl = releasePageUrl
        )
    }

    private fun parseGitHubReleaseJson(root: JsonObject): OtaReleaseInfo? {
        val tagName = root["tag_name"]?.jsonPrimitive?.contentOrNull?.trim() ?: return null
        val versionName = tagName.removePrefix("v").removePrefix("V")
        val body = root["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val htmlUrl = root["html_url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val publishedAt = root["published_at"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

        val assets = root["assets"]?.jsonArray ?: return null
        val apkAsset = assets
            .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            .firstOrNull { asset ->
                val name = asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                name.endsWith(".apk", ignoreCase = true)
            } ?: return null

        val downloadUrl = apkAsset["browser_download_url"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: return null
        val fileName = apkAsset["name"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: "PixelGuard-v$versionName.apk"
        val sizeBytes = apkAsset["size"]?.jsonPrimitive?.longOrNull ?: 0L

        val sha256 = SHA256_REGEX.find(body)?.groupValues?.get(1)?.lowercase()
        val versionCode = VERSION_CODE_REGEX.find(body)?.groupValues?.get(1)?.toIntOrNull() ?: 0

        return OtaReleaseInfo(
            versionCode = versionCode,
            versionName = versionName,
            apkUrl = downloadUrl,
            apkFileName = fileName,
            apkSizeBytes = sizeBytes,
            sha256 = sha256,
            changelog = body,
            publishedAt = publishedAt,
            releasePageUrl = htmlUrl
        )
    }

    private fun normalizeDirectDownloadUrl(url: String): String {
        val driveMatch = DRIVE_FILE_REGEX.find(url)
        return if (driveMatch != null) {
            "https://drive.google.com/uc?export=download&id=${driveMatch.groupValues[1]}&confirm=t"
        } else {
            url
        }
    }

    fun isNewerVersion(
        remote: OtaReleaseInfo,
        currentVersionCode: Int,
        currentVersionName: String
    ): Boolean {
        if (remote.versionCode > 0 && currentVersionCode > 0) {
            if (remote.versionCode != currentVersionCode) {
                return remote.versionCode > currentVersionCode
            }
        }
        return compareSemVer(remote.versionName, currentVersionName) > 0
    }

    fun compareSemVer(a: String, b: String): Int {
        val cleanA = a.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        val cleanB = b.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        val partsA = cleanA.split('.').map { it.toIntOrNull() ?: 0 }
        val partsB = cleanB.split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
