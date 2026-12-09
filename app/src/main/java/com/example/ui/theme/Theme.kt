package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class NoorGlassPalette(
    val isNight: Boolean,
    val isIncognito: Boolean,
    val baseBackground: Color,
    val glassCard: Color,
    val glassCardBottom: Color,
    val glassCardStrong: Color,
    val glassSheet: Color,
    val glassBorder: Color,
    val glassSpecular: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val emerald: Color,
    val amber: Color
)

val LocalNoorGlassPalette = staticCompositionLocalOf {
    NoorGlassPalette(
        isNight = true,
        isIncognito = false,
        baseBackground = NightBase,
        glassCard = NightGlassCard,
        glassCardBottom = NightGlassCardBottom,
        glassCardStrong = NightGlassStrong,
        glassSheet = NightGlassSheet,
        glassBorder = NightGlassBorder,
        glassSpecular = NightGlassSpecular,
        textPrimary = NightTextPrimary,
        textSecondary = NightTextSecondary,
        textMuted = NightTextMuted,
        accent = SkyAccent,
        emerald = EmeraldSoft,
        amber = AmberSun
    )
}

private val NoorDarkColorScheme = darkColorScheme(
    primary = SkyAccent,
    onPrimary = NightBase,
    secondary = EmeraldSoft,
    tertiary = AmberSun,
    background = NightBase,
    surface = NightGlassStrong,
    surfaceVariant = NightGlassCard,
    onBackground = NightTextPrimary,
    onSurface = NightTextPrimary,
    onSurfaceVariant = NightTextSecondary,
    outline = NightGlassBorder
)

private val NoorDaySmokedColorScheme = darkColorScheme(
    primary = SkyAccentDay,
    onPrimary = Color(0xFF07131A),
    secondary = EmeraldDay,
    tertiary = AmberDay,
    background = DayBase,
    surface = DayGlassStrong,
    surfaceVariant = DayGlassCard,
    onBackground = DayTextPrimary,
    onSurface = DayTextPrimary,
    onSurfaceVariant = DayTextSecondary,
    outline = DayGlassBorder
)

@Composable
fun NoorBrowserTheme(
    isNight: Boolean = true,
    isIncognito: Boolean = false,
    content: @Composable () -> Unit
) {
    val palette = androidx.compose.runtime.remember(isNight, isIncognito) {
        when {
            isIncognito -> NoorGlassPalette(
                isNight = true,
                isIncognito = true,
                baseBackground = Color(0xFF0A0614),
                glassCard = IncognitoGlassCard,
                glassCardBottom = IncognitoGlassCardBottom,
                glassCardStrong = IncognitoGlassStrong,
                glassSheet = Color(0xF2150D24),
                glassBorder = IncognitoGlassBorder,
                glassSpecular = Color(0x66E9D5FF),
                textPrimary = NightTextPrimary,
                textSecondary = NightTextSecondary,
                textMuted = Color(0xFFD8B4FE),
                accent = IncognitoViolet,
                emerald = EmeraldSoft,
                amber = AmberSun
            )
            isNight -> NoorGlassPalette(
                isNight = true,
                isIncognito = false,
                baseBackground = NightBase,
                glassCard = NightGlassCard,
                glassCardBottom = NightGlassCardBottom,
                glassCardStrong = NightGlassStrong,
                glassSheet = NightGlassSheet,
                glassBorder = NightGlassBorder,
                glassSpecular = NightGlassSpecular,
                textPrimary = NightTextPrimary,
                textSecondary = NightTextSecondary,
                textMuted = NightTextMuted,
                accent = SkyAccent,
                emerald = EmeraldSoft,
                amber = AmberSun
            )
            else -> NoorGlassPalette(
                isNight = false,
                isIncognito = false,
                baseBackground = DayBase,
                glassCard = DayGlassCard,
                glassCardBottom = DayGlassCardBottom,
                glassCardStrong = DayGlassStrong,
                glassSheet = DayGlassSheet,
                glassBorder = DayGlassBorder,
                glassSpecular = DayGlassSpecular,
                textPrimary = DayTextPrimary,
                textSecondary = DayTextSecondary,
                textMuted = DayTextMuted,
                accent = SkyAccentDay,
                emerald = EmeraldDay,
                amber = AmberDay
            )
        }
    }

    val colorScheme = if (isNight || isIncognito) NoorDarkColorScheme else NoorDaySmokedColorScheme

    CompositionLocalProvider(LocalNoorGlassPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NoorTypography,
            content = content
        )
    }
}
