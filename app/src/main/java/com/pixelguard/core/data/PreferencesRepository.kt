package com.pixelguard.core.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pixelguard.core.model.AppLanguage
import com.pixelguard.core.model.DarkStyle
import com.pixelguard.core.model.KillMode
import com.pixelguard.core.model.ThemeMode
import com.pixelguard.core.ota.OtaManifestParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.pixelGuardDataStore by preferencesDataStore(
    name = "pixelguard_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

data class PixelGuardPreferences(
    val killMode: KillMode = KillMode.SMART,
    val allowSystemPowerSaverLinkage: Boolean = true,
    val allow60HzLinkage: Boolean = false,
    val activeProfileName: String = "均衡省電",
    val savedPeakRefreshRate: Float = -1f,
    val otaFeedUrl: String = OtaManifestParser.DEFAULT_GITHUB_REPO,
    val autoCheckOtaEnabled: Boolean = true,
    val lastNotifiedOtaVersion: String = "",
    val themeMode: ThemeMode = ThemeMode.FOLLOW_SYSTEM,
    val darkStyle: DarkStyle = DarkStyle.CHARCOAL,
    val dynamicColorEnabled: Boolean = true,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val KILL_MODE = stringPreferencesKey("kill_mode")
        val ALLOW_POWER_SAVER = booleanPreferencesKey("allow_power_saver_linkage")
        val ALLOW_60HZ = booleanPreferencesKey("allow_60hz_linkage")
        val ACTIVE_PROFILE = stringPreferencesKey("active_profile_name")
        val SAVED_REFRESH_RATE = floatPreferencesKey("saved_peak_refresh_rate")
        val OTA_FEED_URL = stringPreferencesKey("ota_feed_url")
        val AUTO_CHECK_OTA = booleanPreferencesKey("auto_check_ota_enabled")
        val LAST_NOTIFIED_OTA = stringPreferencesKey("last_notified_ota_version")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DARK_STYLE = stringPreferencesKey("dark_style")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color_enabled")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
    }

    val preferences: Flow<PixelGuardPreferences> = context.pixelGuardDataStore.data
        .catch { err ->
            if (err is IOException) {
                emit(emptyPreferences())
            } else {
                throw err
            }
        }
        .map { prefs ->
        PixelGuardPreferences(
            killMode = prefs[Keys.KILL_MODE]
                ?.let { runCatching { KillMode.valueOf(it) }.getOrNull() }
                ?: KillMode.SMART,
            allowSystemPowerSaverLinkage = prefs[Keys.ALLOW_POWER_SAVER] ?: true,
            allow60HzLinkage = prefs[Keys.ALLOW_60HZ] ?: false,
            activeProfileName = prefs[Keys.ACTIVE_PROFILE] ?: "均衡省電",
            savedPeakRefreshRate = prefs[Keys.SAVED_REFRESH_RATE] ?: -1f,
            otaFeedUrl = prefs[Keys.OTA_FEED_URL]?.takeIf { it.isNotBlank() }
                ?: OtaManifestParser.DEFAULT_GITHUB_REPO,
            autoCheckOtaEnabled = prefs[Keys.AUTO_CHECK_OTA] ?: true,
            lastNotifiedOtaVersion = prefs[Keys.LAST_NOTIFIED_OTA] ?: "",
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.FOLLOW_SYSTEM,
            darkStyle = prefs[Keys.DARK_STYLE]
                ?.let { runCatching { DarkStyle.valueOf(it) }.getOrNull() }
                ?: DarkStyle.CHARCOAL,
            dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR] ?: true,
            appLanguage = prefs[Keys.APP_LANGUAGE]
                ?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: AppLanguage.SYSTEM
        )
    }

    suspend fun current(): PixelGuardPreferences = preferences.first()

    suspend fun setKillMode(mode: KillMode) {
        context.pixelGuardDataStore.edit { it[Keys.KILL_MODE] = mode.name }
    }

    suspend fun setSystemPowerSaverLinkage(enabled: Boolean) {
        context.pixelGuardDataStore.edit { it[Keys.ALLOW_POWER_SAVER] = enabled }
    }

    suspend fun set60HzLinkage(enabled: Boolean) {
        context.pixelGuardDataStore.edit { it[Keys.ALLOW_60HZ] = enabled }
    }

    suspend fun setActiveProfileName(name: String) {
        context.pixelGuardDataStore.edit { it[Keys.ACTIVE_PROFILE] = name }
    }

    suspend fun saveOriginalRefreshRate(hz: Float) {
        context.pixelGuardDataStore.edit { it[Keys.SAVED_REFRESH_RATE] = hz }
    }

    suspend fun setOtaFeedUrl(url: String) {
        context.pixelGuardDataStore.edit {
            it[Keys.OTA_FEED_URL] = url.trim().ifBlank { OtaManifestParser.DEFAULT_GITHUB_REPO }
        }
    }

    suspend fun setAutoCheckOtaEnabled(enabled: Boolean) {
        context.pixelGuardDataStore.edit { it[Keys.AUTO_CHECK_OTA] = enabled }
    }

    suspend fun setLastNotifiedOtaVersion(version: String) {
        context.pixelGuardDataStore.edit { it[Keys.LAST_NOTIFIED_OTA] = version }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.pixelGuardDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDarkStyle(style: DarkStyle) {
        context.pixelGuardDataStore.edit { it[Keys.DARK_STYLE] = style.name }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        context.pixelGuardDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        context.pixelGuardDataStore.edit { it[Keys.APP_LANGUAGE] = language.name }
    }
}
