package com.pixelguard.core.domain

import com.pixelguard.core.model.WhitelistLevel

/**
 * Three-tier safety whitelist guardrail preventing accidental termination of Pixel critical components,
 * Shizuku itself, active keyboard, dialer, alarms, messaging apps, banking apps, or foreground UI.
 */
class SafetyWhitelistGuard(
    private val selfPackageName: String,
    private val dynamicSystemCritical: Set<String> = emptySet()
) {
    companion object {
        val L0_HARDCODED_SYSTEM: Set<String> = setOf(
            // Core AOSP & Google Pixel
            "android",
            "com.android.systemui",
            "com.android.phone",
            "com.android.providers.telephony",
            "com.android.server.telecom",
            "com.android.settings",
            "com.android.nfc",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.google.android.apps.nexuslauncher",
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.google.android.ims",
            "com.google.android.dialer",
            "com.google.android.inputmethod.latin",
            "com.google.android.pixel.setupwizard",
            "moe.shizuku.privileged.api",
            // Xiaomi / POCO / Redmi (HyperOS & MIUI)
            "com.miui.securitycenter",
            "com.miui.securitycore",
            "com.miui.powerkeeper",
            "com.miui.packageinstaller",
            "com.miui.home",
            "com.mi.android.globallauncher",
            "com.xiaomi.xmsf",
            "com.xiaomi.xmsfkeeper",
            "com.miui.notification",
            "com.miui.core",
            "com.miui.daemon",
            "com.xiaomi.finddevice",
            // Samsung One UI
            "com.sec.android.app.launcher",
            "com.samsung.android.honeyboard",
            "com.samsung.android.dialer",
            "com.samsung.android.incallui",
            "com.samsung.android.lool",
            "com.samsung.android.packageinstaller"
        )

        val L1_RECOMMENDED_EXACT: Set<String> = setOf(
            "jp.naver.line.android",
            "com.whatsapp",
            "org.telegram.messenger",
            "org.thoughtcrime.securesms",
            "com.google.android.deskclock",
            "com.android.deskclock",
            "com.miui.clock",
            "com.sec.android.app.clockpackage",
            "com.google.android.calendar",
            "com.google.android.apps.walletnfcrel",
            "com.google.android.apps.authenticator2",
            "com.azure.authenticator",
            "com.google.android.apps.wear.companion",
            "com.google.android.apps.messaging",
            "com.garmin.android.apps.connectmobile",
            "com.samsung.android.app.watchmanager",
            "com.xiaomi.wearable"
        )

        private val L1_KEYWORDS = listOf(
            "bank", "wallet", "authenticator", "otp", "fido",
            "deskclock", "alarm", "wear", "inputmethod", "ime",
            "cathaybk", "ctbc", "esunbank", "richart", "fubon", "jkos", "easywallet"
        )
    }

    fun isSystemLocked(packageName: String): Boolean {
        return packageName == selfPackageName ||
            packageName in L0_HARDCODED_SYSTEM ||
            packageName in dynamicSystemCritical ||
            packageName.startsWith("com.android.bluetooth") ||
            packageName.startsWith("com.google.android.bluetooth")
    }

    fun isRecommendedProtected(packageName: String): Boolean {
        if (packageName in L1_RECOMMENDED_EXACT) return true
        val lower = packageName.lowercase()
        return L1_KEYWORDS.any { lower.contains(it) }
    }

    /**
     * Resolves the effective whitelist level for a package.
     *
     * @param userOverride "WHITELISTED", "UNPROTECTED", or null for automatic defaults.
     */
    fun resolveWhitelistLevel(packageName: String, userOverride: String?): WhitelistLevel {
        if (isSystemLocked(packageName)) {
            return WhitelistLevel.L0_SYSTEM_LOCKED
        }
        return when (userOverride) {
            "WHITELISTED" -> WhitelistLevel.L2_USER
            "UNPROTECTED" -> WhitelistLevel.NONE
            else -> if (isRecommendedProtected(packageName)) {
                WhitelistLevel.L1_RECOMMENDED
            } else {
                WhitelistLevel.NONE
            }
        }
    }

    fun canForceStop(
        packageName: String,
        whitelistLevel: WhitelistLevel,
        topForegroundPackage: String?
    ): Boolean {
        if (isSystemLocked(packageName)) return false
        if (whitelistLevel != WhitelistLevel.NONE) return false
        if (topForegroundPackage != null && packageName == topForegroundPackage) return false
        return true
    }
}
