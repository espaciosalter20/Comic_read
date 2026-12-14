package com.comicreader.app.ui.theme

import android.app.Activity
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.comicreader.app.R

/**
 * Identidad visual de ComicVerse: fondo casi negro, acento fucsia, morado como
 * secundario y el degradado morado→fucsia como firma (ver [ComicVerse]).
 */
private val ComicVerseScheme = darkColorScheme(
    primary = ComicVerse.Fucsia,
    onPrimary = Color(0xFF1A0010),
    primaryContainer = Color(0xFF3A1230),
    onPrimaryContainer = Color(0xFFFFD9E6),
    secondary = ComicVerse.Morado,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2E2142),
    onSecondaryContainer = ComicVerse.Texto,
    tertiary = Color(0xFF7DF9FF),
    onTertiary = Color(0xFF00363A),
    background = ComicVerse.Fondo,
    onBackground = ComicVerse.Texto,
    surface = ComicVerse.Fondo,
    onSurface = ComicVerse.Texto,
    surfaceVariant = ComicVerse.Tarjeta,
    onSurfaceVariant = ComicVerse.TextoSecundario,
    surfaceContainerLowest = ComicVerse.Fondo,
    surfaceContainerLow = Color(0xFF140F1C),
    surfaceContainer = ComicVerse.Tarjeta,
    surfaceContainerHigh = Color(0xFF221A2E),
    surfaceContainerHighest = Color(0xFF2A2038),
    outline = ComicVerse.Borde,
    outlineVariant = Color(0xFF2A2038),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2B0000)
)

/** Bangers para títulos, con carácter de cómic. */
val Bangers = FontFamily(Font(R.font.bangers_regular))

/** Inter (fuente variable) para todo lo demás. */
@OptIn(ExperimentalTextApi::class)
val Inter = FontFamily(
    listOf(400, 500, 600, 700).map { w ->
        Font(
            R.font.inter_variable,
            weight = FontWeight(w),
            variationSettings = FontVariation.Settings(FontVariation.weight(w))
        )
    }
)

private val base = Typography()

private fun TextStyle.inter() = copy(fontFamily = Inter)
private fun TextStyle.bangers(size: Int, line: Int) = copy(
    fontFamily = Bangers,
    fontWeight = FontWeight.Normal,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = 1.sp
)

val ComicVerseTypography = Typography(
    displayLarge = base.displayLarge.bangers(57, 60),
    displayMedium = base.displayMedium.bangers(45, 48),
    displaySmall = base.displaySmall.bangers(38, 42),
    headlineLarge = base.headlineLarge.bangers(34, 38),
    headlineMedium = base.headlineMedium.bangers(30, 34),
    headlineSmall = base.headlineSmall.bangers(26, 30),
    titleLarge = base.titleLarge.bangers(26, 30),
    titleMedium = base.titleMedium.inter().copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.inter().copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = base.bodyLarge.inter(),
    bodyMedium = base.bodyMedium.inter(),
    bodySmall = base.bodySmall.inter(),
    labelLarge = base.labelLarge.inter().copy(fontWeight = FontWeight.SemiBold),
    labelMedium = base.labelMedium.inter(),
    labelSmall = base.labelSmall.inter()
)

/** Formas con corte diagonal (esquinas biseladas, como viñetas) en toda la app. */
val ComicVerseShapes = Shapes(
    extraSmall = bevel(4.dp),
    small = bevel(7.dp),
    medium = bevel(12.dp),
    large = bevel(16.dp),
    extraLarge = bevel(20.dp)
)

@Composable
fun ComicReaderTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // Barras transparentes (edge-to-edge) e iconos claros sobre el fondo oscuro
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = ComicVerseScheme,
        typography = ComicVerseTypography,
        shapes = ComicVerseShapes,
        content = content
    )
}
