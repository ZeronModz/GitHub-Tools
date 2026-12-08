package com.zeronmodz.githubtools.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * Full Material 3 tonal palette built from ONE seed colour.
 *
 * v1.3 only set primary/secondary/tertiary from the seed and left
 * every surface, card, background and icon on the default neutral
 * greys — so only buttons and switches looked themed. A real
 * Material theme tints EVERYTHING with the seed's hue: surfaces
 * and surface containers get a subtle wash of it, and secondary /
 * tertiary are different hues of the same seed. This builder does
 * that with plain HSV tones (no extra dependency): the seed's hue
 * drives primary, a nearby hue drives secondary, a contrasting hue
 * drives tertiary, and every surface is the seed hue at very low
 * saturation. Light and dark use the Material tone scale.
 *
 * [seedArgb] is a 0xAARRGGBB long (SeedColor.argb or a custom
 * colour picked from a wallpaper image).
 */
fun tonalColorScheme(seedArgb: Long, dark: Boolean): ColorScheme {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(seedArgb.toInt(), hsv)
    val h = hsv[0]
    val s = hsv[1].coerceIn(0.05f, 1f)
    val h2 = (h + 40f) % 360f // nearby hue -> secondary
    val h3 = (h + 160f) % 360f // contrasting hue -> tertiary

    fun tone(hue: Float, sat: Float, value: Float): Color {
        val c = android.graphics.Color.HSVToColor(
            floatArrayOf(
                ((hue % 360f) + 360f) % 360f,
                sat.coerceIn(0f, 1f),
                value.coerceIn(0f, 1f)
            )
        )
        return Color(c)
    }

    return if (!dark) {
        lightColorScheme(
            primary = tone(h, maxOf(s, 0.55f), 0.42f),
            onPrimary = tone(h, 0.10f, 1.0f),
            primaryContainer = tone(h, s * 0.55f, 0.92f),
            onPrimaryContainer = tone(h, maxOf(s, 0.5f), 0.16f),
            secondary = tone(h2, maxOf(s * 0.75f, 0.4f), 0.42f),
            onSecondary = tone(h2, 0.10f, 1.0f),
            secondaryContainer = tone(h2, s * 0.5f, 0.92f),
            onSecondaryContainer = tone(h2, maxOf(s, 0.5f), 0.16f),
            tertiary = tone(h3, maxOf(s * 0.75f, 0.4f), 0.42f),
            onTertiary = tone(h3, 0.10f, 1.0f),
            tertiaryContainer = tone(h3, s * 0.5f, 0.92f),
            onTertiaryContainer = tone(h3, maxOf(s, 0.5f), 0.16f),
            error = Color(0xFFB3261E),
            onError = Color.White,
            errorContainer = tone(0f, 0.55f, 0.93f),
            onErrorContainer = tone(0f, 0.6f, 0.2f),
            surfaceDim = tone(h, s * 0.12f, 0.87f),
            surface = tone(h, s * 0.08f, 0.985f),
            surfaceBright = tone(h, s * 0.08f, 0.99f),
            surfaceContainerLowest = tone(h, s * 0.05f, 1.0f),
            surfaceContainerLow = tone(h, s * 0.07f, 0.965f),
            surfaceContainer = tone(h, s * 0.07f, 0.94f),
            surfaceContainerHigh = tone(h, s * 0.07f, 0.915f),
            surfaceContainerHighest = tone(h, s * 0.07f, 0.89f),
            surfaceVariant = tone(h, s * 0.10f, 0.92f),
            onSurface = tone(h, s * 0.18f, 0.10f),
            onSurfaceVariant = tone(h, s * 0.12f, 0.33f),
            outline = tone(h, s * 0.10f, 0.55f),
            outlineVariant = tone(h, s * 0.07f, 0.82f),
            inverseSurface = tone(h, s * 0.15f, 0.20f),
            inverseOnSurface = tone(h, s * 0.05f, 0.95f),
            inversePrimary = tone(h, maxOf(s, 0.6f), 0.85f),
            scrim = Color.Black
        )
    } else {
        darkColorScheme(
            primary = tone(h, maxOf(s, 0.6f), 0.85f),
            onPrimary = tone(h, maxOf(s, 0.5f), 0.22f),
            primaryContainer = tone(h, maxOf(s, 0.6f), 0.32f),
            onPrimaryContainer = tone(h, s * 0.5f, 0.94f),
            secondary = tone(h2, maxOf(s * 0.75f, 0.45f), 0.85f),
            onSecondary = tone(h2, maxOf(s, 0.5f), 0.22f),
            secondaryContainer = tone(h2, maxOf(s, 0.6f), 0.32f),
            onSecondaryContainer = tone(h2, s * 0.5f, 0.94f),
            tertiary = tone(h3, maxOf(s * 0.75f, 0.45f), 0.85f),
            onTertiary = tone(h3, maxOf(s, 0.5f), 0.22f),
            tertiaryContainer = tone(h3, maxOf(s, 0.6f), 0.32f),
            onTertiaryContainer = tone(h3, s * 0.5f, 0.94f),
            error = Color(0xFFF2B8B5),
            onError = tone(0f, 0.5f, 0.25f),
            errorContainer = tone(0f, 0.5f, 0.32f),
            onErrorContainer = tone(0f, 0.5f, 0.94f),
            surfaceDim = tone(h, s * 0.10f, 0.06f),
            surface = tone(h, s * 0.10f, 0.08f),
            surfaceBright = tone(h, s * 0.10f, 0.25f),
            surfaceContainerLowest = tone(h, s * 0.10f, 0.04f),
            surfaceContainerLow = tone(h, s * 0.10f, 0.10f),
            surfaceContainer = tone(h, s * 0.10f, 0.13f),
            surfaceContainerHigh = tone(h, s * 0.10f, 0.18f),
            surfaceContainerHighest = tone(h, s * 0.10f, 0.23f),
            surfaceVariant = tone(h, s * 0.10f, 0.18f),
            onSurface = tone(h, s * 0.10f, 0.92f),
            onSurfaceVariant = tone(h, s * 0.10f, 0.82f),
            outline = tone(h, s * 0.10f, 0.65f),
            outlineVariant = tone(h, s * 0.10f, 0.35f),
            inverseSurface = tone(h, s * 0.08f, 0.92f),
            inverseOnSurface = tone(h, s * 0.15f, 0.15f),
            inversePrimary = tone(h, maxOf(s, 0.55f), 0.42f),
            scrim = Color.Black
        )
    }
}

/** Distinct token colours for the code editor, all derived from the
    seed hue (so they follow the theme) but different hues per token
    type — like the reference editor Hasan showed: tags one colour,
    attribute names another, strings another. Returned as hex
    strings ("#RRGGBB") for the TextMate theme JSON. */
data class EditorTokenPalette(
    val keyword: String,
    val string: String,
    val number: String,
    val function: String,
    val type: String,
    val variable: String,
    val tag: String,
    val attributeName: String,
    val punctuation: String,
    val comment: String,
    val operator: String,
    val preprocessor: String,
    val error: String
)

fun editorTokenPalette(seedArgb: Long, dark: Boolean): EditorTokenPalette {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(seedArgb.toInt(), hsv)
    val h = hsv[0]
    val s = hsv[1].coerceIn(0.05f, 1f)

    fun hex(hue: Float, sat: Float, value: Float): String {
        val c = android.graphics.Color.HSVToColor(
            floatArrayOf(
                ((hue % 360f) + 360f) % 360f,
                sat.coerceIn(0f, 1f),
                value.coerceIn(0f, 1f)
            )
        )
        return String.format("#%06X", 0xFFFFFF and c)
    }

    return if (!dark) {
        EditorTokenPalette(
            keyword = hex(h, maxOf(s, 0.55f), 0.42f),
            string = hex((h + 160f) % 360f, maxOf(s * 0.75f, 0.45f), 0.42f),
            number = hex(28f, 0.85f, 0.55f),
            function = hex((h + 210f) % 360f, maxOf(s * 0.8f, 0.5f), 0.45f),
            type = hex((h + 190f) % 360f, maxOf(s * 0.7f, 0.45f), 0.42f),
            variable = hex(h, s * 0.18f, 0.12f),
            tag = hex(h, maxOf(s, 0.55f), 0.42f),
            attributeName = hex((h + 150f) % 360f, maxOf(s * 0.8f, 0.5f), 0.38f),
            punctuation = hex(h, s * 0.12f, 0.40f),
            comment = hex(h, s * 0.12f, 0.45f),
            operator = hex(h, maxOf(s, 0.55f), 0.42f),
            preprocessor = hex(28f, 0.85f, 0.55f),
            error = "#B3261E"
        )
    } else {
        EditorTokenPalette(
            keyword = hex(h, maxOf(s, 0.6f), 0.85f),
            string = hex((h + 160f) % 360f, maxOf(s * 0.75f, 0.5f), 0.82f),
            number = hex(35f, 0.85f, 0.75f),
            function = hex((h + 210f) % 360f, maxOf(s * 0.8f, 0.55f), 0.82f),
            type = hex((h + 190f) % 360f, maxOf(s * 0.7f, 0.5f), 0.82f),
            variable = hex(h, s * 0.10f, 0.92f),
            tag = hex(h, maxOf(s, 0.6f), 0.85f),
            attributeName = hex((h + 150f) % 360f, maxOf(s * 0.8f, 0.55f), 0.78f),
            punctuation = hex(h, s * 0.10f, 0.65f),
            comment = hex(h, s * 0.10f, 0.68f),
            operator = hex(h, maxOf(s, 0.6f), 0.85f),
            preprocessor = hex(35f, 0.85f, 0.75f),
            error = "#F2B8B5"
        )
    }
}

/** Hex ("#RRGGBB") for a Compose Color, for theme JSON / CSS. */
fun Color.toHex(): String = String.format("#%06X", 0xFFFFFF and toArgb())
