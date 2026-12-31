package com.pixelguard

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import com.pixelguard.core.model.AppLanguage
import com.pixelguard.core.model.DarkStyle
import com.pixelguard.core.model.ThemeMode
import com.pixelguard.ui.i18n.stringsFor
import com.pixelguard.ui.theme.applyDarkStyleSurfaces
import com.pixelguard.ui.theme.resolveUseDarkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AppearanceAndLanguageTest {

    @Test
    fun resolvesDarkThemeAcrossFollowSystemLightAndDarkModes() {
        assertFalse(resolveUseDarkTheme(ThemeMode.FOLLOW_SYSTEM, systemIsDark = false))
        assertTrue(resolveUseDarkTheme(ThemeMode.FOLLOW_SYSTEM, systemIsDark = true))
        assertFalse(resolveUseDarkTheme(ThemeMode.LIGHT, systemIsDark = true))
        assertTrue(resolveUseDarkTheme(ThemeMode.DARK, systemIsDark = false))
    }

    @Test
    fun appliesThreeDistinctDarkSurfacePalettes() {
        val base = darkColorScheme()
        val charcoal = applyDarkStyleSurfaces(base, DarkStyle.CHARCOAL)
        val amoled = applyDarkStyleSurfaces(base, DarkStyle.AMOLED_BLACK)
        val midnight = applyDarkStyleSurfaces(base, DarkStyle.MIDNIGHT_BLUE)

        assertEquals(Color(0xFF000000), amoled.background)
        assertEquals(Color(0xFF09101D), midnight.background)
        assertNotEquals(charcoal.background, amoled.background)
        assertNotEquals(amoled.background, midnight.background)
    }

    @Test
    fun resolvesSystemLocaleAndExplicitLanguageOverrides() {
        assertEquals(AppLanguage.ZH_TW, AppLanguage.SYSTEM.resolveEffective(Locale.TAIWAN))
        assertEquals(AppLanguage.ZH_TW, AppLanguage.SYSTEM.resolveEffective(Locale("zh", "HK")))
        assertEquals(AppLanguage.ZH_CN, AppLanguage.SYSTEM.resolveEffective(Locale.SIMPLIFIED_CHINESE))
        assertEquals(AppLanguage.EN, AppLanguage.SYSTEM.resolveEffective(Locale.US))
        assertEquals(AppLanguage.JA, AppLanguage.SYSTEM.resolveEffective(Locale.JAPAN))

        // Explicit choice ignores system locale
        assertEquals(AppLanguage.JA, AppLanguage.JA.resolveEffective(Locale.US))
        assertEquals(AppLanguage.EN, AppLanguage.EN.resolveEffective(Locale.TAIWAN))
    }

    @Test
    fun allFourLanguagePacksProduceCleanLocalizedLabels() {
        val tw = stringsFor(AppLanguage.ZH_TW)
        val cn = stringsFor(AppLanguage.ZH_CN)
        val en = stringsFor(AppLanguage.EN)
        val ja = stringsFor(AppLanguage.JA)

        assertEquals("總覽", tw.tabOverview)
        assertEquals("概览", cn.tabOverview)
        assertEquals("Overview", en.tabOverview)
        assertEquals("概要", ja.tabOverview)

        // Verify all 3 dark style labels & dynamic lambdas execute safely across every language
        listOf(tw, cn, en, ja).forEach { pack ->
            DarkStyle.entries.forEach { style ->
                assertTrue(pack.darkStyleLabel(style).isNotBlank())
            }
            ThemeMode.entries.forEach { mode ->
                assertTrue(pack.themeModeLabel(mode).isNotBlank())
            }
            assertTrue(pack.memUsedFormat("4.2", "12.0", 35).contains("35"))
            assertTrue(pack.otaBannerTitle("1.0.8").contains("1.0.8"))
        }
    }
}
