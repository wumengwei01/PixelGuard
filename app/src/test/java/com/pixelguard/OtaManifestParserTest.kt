package com.pixelguard

import com.pixelguard.core.ota.OtaDownloadState
import com.pixelguard.core.ota.OtaManifestParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OtaManifestParserTest {

    @Test
    fun normalizeFeedUrlHandlesGitHubShorthandFullUrlDriveAndDirectJson() {
        assertEquals(
            listOf(
                "https://raw.githubusercontent.com/wumengwei01/PixelGuard/ota/latest.json",
                "https://api.github.com/repos/wumengwei01/PixelGuard/releases/latest",
                "https://raw.githubusercontent.com/wumengwei01/PixelGuard/main/ota/latest.json"
            ),
            OtaManifestParser.resolveCandidateFeedUrls("wumengwei01/PixelGuard")
        )
        assertEquals(
            "https://raw.githubusercontent.com/wumengwei01/PixelGuard/ota/latest.json",
            OtaManifestParser.normalizeFeedUrl("https://github.com/wumengwei01/PixelGuard")
        )
        assertEquals(
            "https://drive.google.com/uc?export=download&id=1abcXYZ_99",
            OtaManifestParser.normalizeFeedUrl("https://drive.google.com/file/d/1abcXYZ_99/view?usp=drivesdk")
        )
        assertEquals(
            "https://example.com/ota/latest.json",
            OtaManifestParser.normalizeFeedUrl("https://example.com/ota/latest.json")
        )
    }

    @Test
    fun parsesGitHubReleaseJsonWithApkAssetSha256AndVersionCode() {
        val sampleHash = "a".repeat(64)
        val ghJson = """
            {
              "tag_name": "v1.0.6",
              "html_url": "https://github.com/wumengwei01/PixelGuard/releases/tag/v1.0.6",
              "published_at": "2026-12-31T14:00:00Z",
              "body": "新功能與修補\nversionCode: 7\nSHA-256: $sampleHash",
              "assets": [
                {
                  "name": "latest.json",
                  "size": 320,
                  "browser_download_url": "https://github.com/wumengwei01/PixelGuard/releases/download/v1.0.6/latest.json"
                },
                {
                  "name": "PixelGuard-v1.0.6.apk",
                  "size": 2950000,
                  "browser_download_url": "https://github.com/wumengwei01/PixelGuard/releases/download/v1.0.6/PixelGuard-v1.0.6.apk"
                }
              ]
            }
        """.trimIndent()

        val release = OtaManifestParser.parseManifest(ghJson)
        assertNotNull(release)
        assertEquals("1.0.6", release!!.versionName)
        assertEquals(7, release.versionCode)
        assertEquals("PixelGuard-v1.0.6.apk", release.apkFileName)
        assertEquals(sampleHash, release.sha256)
        assertEquals(2950000L, release.apkSizeBytes)
        assertTrue(OtaManifestParser.isNewerVersion(release, currentVersionCode = 6, currentVersionName = "1.0.5"))
        assertFalse(OtaManifestParser.isNewerVersion(release, currentVersionCode = 7, currentVersionName = "1.0.6"))
    }

    @Test
    fun parsesCustomLatestJsonAndComparesSemVerCleanly() {
        val customJson = """
            {
              "versionCode": 8,
              "versionName": "1.1.0",
              "apkUrl": "https://example.com/PixelGuard-v1.1.0.apk",
              "apkSizeBytes": 3000000,
              "sha256": "${"b".repeat(64)}",
              "changelog": "效能最佳化"
            }
        """.trimIndent()

        val release = OtaManifestParser.parseManifest(customJson)
        assertNotNull(release)
        assertEquals("1.1.0", release!!.versionName)
        assertEquals(8, release.versionCode)
        assertEquals("效能最佳化", release.changelog)
        assertTrue(OtaManifestParser.compareSemVer("1.1.0", "1.0.9") > 0)
        assertEquals(0, OtaManifestParser.compareSemVer("v1.0.5", "1.0.5-debug"))
    }

    @Test
    fun downloadProgressLabelFormatsSafelyWithPercentAndMb() {
        val start = OtaDownloadState.Downloading(0, 0L, 1_572_864L)
        assertEquals("下載中 0%（0.0 / 1.5 MB）", start.formatProgressLabel())

        val mid = OtaDownloadState.Downloading(53, 838_860L, 1_572_864L)
        assertEquals("下載中 53%（0.8 / 1.5 MB）", mid.formatProgressLabel())

        val unknownTotal = OtaDownloadState.Downloading(10, 524_288L, 0L)
        assertEquals("下載中 10%（0.5 MB）", unknownTotal.formatProgressLabel())
    }
}
