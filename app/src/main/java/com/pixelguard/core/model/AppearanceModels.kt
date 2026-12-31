package com.pixelguard.core.model

import java.util.Locale

/**
 * Top-level appearance mode supporting Follow System, Light, and Dark.
 */
enum class ThemeMode {
    FOLLOW_SYSTEM,
    LIGHT,
    DARK
}

/**
 * Three selectable dark surface palettes applied whenever dark theme is active
 * (either forced via [ThemeMode.DARK] or inherited via [ThemeMode.FOLLOW_SYSTEM]).
 */
enum class DarkStyle {
    CHARCOAL,
    AMOLED_BLACK,
    MIDNIGHT_BLUE
}

/**
 * In-app language preference with instant zero-restart switching.
 */
enum class AppLanguage(val nativeLabel: String) {
    SYSTEM("System"),
    ZH_TW("繁體中文"),
    ZH_CN("简体中文"),
    EN("English"),
    JA("日本語");

    fun resolveEffective(systemLocale: Locale = Locale.getDefault()): AppLanguage {
        if (this != SYSTEM) return this
        val lang = systemLocale.language.lowercase(Locale.ROOT)
        val country = systemLocale.country.uppercase(Locale.ROOT)
        val script = runCatching { systemLocale.script }.getOrDefault("")
        return when (lang) {
            "ja" -> JA
            "zh" -> when {
                script.equals("Hans", ignoreCase = true) -> ZH_CN
                script.equals("Hant", ignoreCase = true) -> ZH_TW
                country == "CN" || country == "SG" -> ZH_CN
                else -> ZH_TW
            }
            else -> EN
        }
    }
}
