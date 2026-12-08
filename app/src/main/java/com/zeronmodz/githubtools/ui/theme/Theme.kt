package com.zeronmodz.githubtools.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.zeronmodz.githubtools.data.SeedColor
import com.zeronmodz.githubtools.data.ThemeMode

/**
 * Material 3 theme.
 *
 * - Dynamic color on Android 12+ when the user leaves it on: the
 *   palette comes from the wallpaper (dynamicDark/LightColorScheme).
 * - Otherwise the palette is a FULL tonal scheme built from the
 *   chosen seed colour (see tonalColorScheme): every surface, card,
 *   background and icon is tinted with the seed's hue — not just
 *   buttons and switches. Secondary/tertiary are different hues of
 *   the same seed, so the theme has real depth.
 * - AMOLED black: dark scheme with pure-black background/surface so
 *   OLED pixels turn fully off.
 * - Light and dark are both first-class: every screen uses
 *   MaterialTheme.colorScheme, never a hard-coded white/black.
 */
@Composable
fun GitHubToolsTheme(
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    seedColor: SeedColor,
    /** ARGB of a custom seed (wallpaper image), used when seedColor is CUSTOM. */
    customSeedArgb: Long = SeedColor.GREEN.argb,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
        ThemeMode.SYSTEM -> systemDark
    }
    val context = LocalContext.current
    val useDynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val seedArgb = if (seedColor == SeedColor.CUSTOM) customSeedArgb else seedColor.argb
    val colorScheme = when {
        useDynamic && dark -> dynamicDarkColorScheme(context)
        useDynamic && !dark -> dynamicLightColorScheme(context)
        else -> tonalColorScheme(seedArgb, dark)
    }.let { scheme ->
        // AMOLED: pure black background + surface, keep the accent.
        if (themeMode == ThemeMode.AMOLED) {
            scheme.copy(
                background = Color.Black,
                surface = Color.Black,
                surfaceVariant = Color(0xFF121212),
                surfaceContainerLowest = Color.Black,
                surfaceContainerLow = Color(0xFF0A0A0A),
                surfaceContainer = Color(0xFF121212),
                surfaceContainerHigh = Color(0xFF1C1C1C),
                surfaceContainerHighest = Color(0xFF242424)
            )
        } else {
            scheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
