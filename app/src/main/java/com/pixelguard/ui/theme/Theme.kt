package com.pixelguard.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.pixelguard.core.model.DarkStyle
import com.pixelguard.core.model.ThemeMode

private val PixelLightColors = lightColorScheme(
    primary = Color(0xFF1A73E8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF006A60),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFA6F2E5),
    onSecondaryContainer = Color(0xFF00201C),
    tertiary = Color(0xFF7D5700),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDEAA),
    onTertiaryContainer = Color(0xFF271900),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    background = Color(0xFFF8F9FA),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEEF2F6)
)

// Dark Style 1: Charcoal Material Dark (soft balanced gray)
private val CharcoalDarkColors = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0842A0),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFF8AD6C9),
    onSecondary = Color(0xFF003731),
    secondaryContainer = Color(0xFF005048),
    onSecondaryContainer = Color(0xFFA6F2E5),
    tertiary = Color(0xFFF5BF48),
    onTertiary = Color(0xFF422C00),
    tertiaryContainer = Color(0xFF5F4100),
    onTertiaryContainer = Color(0xFFFFDEAA),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    background = Color(0xFF121316),
    surface = Color(0xFF1B1D21),
    surfaceVariant = Color(0xFF262A30)
)

// Dark Style 2: AMOLED Pure Black (zero-pixel OLED power saving)
private val AmoledBlackDarkColors = darkColorScheme(
    primary = Color(0xFF8AB4F8),
    onPrimary = Color(0xFF001D4A),
    primaryContainer = Color(0xFF0A2E6E),
    onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = Color(0xFF6DD5C5),
    onSecondary = Color(0xFF002D27),
    secondaryContainer = Color(0xFF00413A),
    onSecondaryContainer = Color(0xFFB4F7EA),
    tertiary = Color(0xFFF6C24C),
    onTertiary = Color(0xFF382400),
    tertiaryContainer = Color(0xFF4D3400),
    onTertiaryContainer = Color(0xFFFFE0A6),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF7A0007),
    background = Color(0xFF000000),
    surface = Color(0xFF090A0C),
    surfaceVariant = Color(0xFF14161A)
)

// Dark Style 3: Midnight Slate Blue (eye-comfort deep ocean tone)
private val MidnightBlueDarkColors = darkColorScheme(
    primary = Color(0xFF93C5FD),
    onPrimary = Color(0xFF07254E),
    primaryContainer = Color(0xFF163B70),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF5EEAD4),
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = Color(0xFF114B47),
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = Color(0xFFFCD34D),
    onTertiary = Color(0xFF3B2500),
    tertiaryContainer = Color(0xFF593A02),
    onTertiaryContainer = Color(0xFFFEF3C7),
    error = Color(0xFFFCA5A5),
    errorContainer = Color(0xFF7F1D1D),
    background = Color(0xFF09101D),
    surface = Color(0xFF101B2E),
    surfaceVariant = Color(0xFF1A2842)
)

/**
 * Resolves whether dark mode should be active given user preference and system setting.
 */
fun resolveUseDarkTheme(themeMode: ThemeMode, systemIsDark: Boolean): Boolean = when (themeMode) {
    ThemeMode.FOLLOW_SYSTEM -> systemIsDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/**
 * Applies the selected [DarkStyle] surface palette on top of a dark [ColorScheme],
 * preserving Material You accent colors while ensuring AMOLED Pure Black and Midnight Blue
 * remain visibly distinct and OLED-efficient even when dynamic color is enabled.
 */
fun applyDarkStyleSurfaces(base: ColorScheme, darkStyle: DarkStyle): ColorScheme = when (darkStyle) {
    DarkStyle.CHARCOAL -> base
    DarkStyle.AMOLED_BLACK -> base.copy(
        background = Color(0xFF000000),
        surface = Color(0xFF090A0C),
        surfaceVariant = Color(0xFF14161A),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF07080A),
        surfaceContainer = Color(0xFF0E1013),
        surfaceContainerHigh = Color(0xFF14161A),
        surfaceContainerHighest = Color(0xFF1C1F24)
    )
    DarkStyle.MIDNIGHT_BLUE -> base.copy(
        background = Color(0xFF09101D),
        surface = Color(0xFF101B2E),
        surfaceVariant = Color(0xFF1A2842),
        surfaceContainerLowest = Color(0xFF060C16),
        surfaceContainerLow = Color(0xFF0D1627),
        surfaceContainer = Color(0xFF121F35),
        surfaceContainerHigh = Color(0xFF1A2842),
        surfaceContainerHighest = Color(0xFF223352)
    )
}

@Composable
fun PixelGuardTheme(
    themeMode: ThemeMode = ThemeMode.FOLLOW_SYSTEM,
    darkStyle: DarkStyle = DarkStyle.CHARCOAL,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDarkTheme = resolveUseDarkTheme(themeMode, systemDark)
    val context = LocalContext.current

    val colorScheme = if (useDarkTheme) {
        val baseDark = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            dynamicDarkColorScheme(context)
        } else {
            when (darkStyle) {
                DarkStyle.CHARCOAL -> CharcoalDarkColors
                DarkStyle.AMOLED_BLACK -> AmoledBlackDarkColors
                DarkStyle.MIDNIGHT_BLUE -> MidnightBlueDarkColors
            }
        }
        applyDarkStyleSurfaces(baseDark, darkStyle)
    } else {
        if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            dynamicLightColorScheme(context)
        } else {
            PixelLightColors
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = context.findActivity()
            if (activity != null) {
                runCatching {
                    val controller = WindowCompat.getInsetsController(activity.window, view)
                    controller.isAppearanceLightStatusBars = !useDarkTheme
                    controller.isAppearanceLightNavigationBars = !useDarkTheme
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
