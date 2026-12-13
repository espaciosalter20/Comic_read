package com.comicreader.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.comicreader.app.core.color.TonalScheme

/** Convierte el esquema generado desde la portada en un ColorScheme de Material 3. */
fun coverColorScheme(seed: Int, dark: Boolean): ColorScheme {
    val t = TonalScheme.fromSeed(seed, dark)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = Color(t.primary), onPrimary = Color(t.onPrimary),
        primaryContainer = Color(t.primaryContainer), onPrimaryContainer = Color(t.onPrimaryContainer),
        secondary = Color(t.secondary), onSecondary = Color(t.onSecondary),
        secondaryContainer = Color(t.secondaryContainer), onSecondaryContainer = Color(t.onSecondaryContainer),
        tertiary = Color(t.tertiary), onTertiary = Color(t.onTertiary),
        tertiaryContainer = Color(t.tertiaryContainer), onTertiaryContainer = Color(t.onTertiaryContainer),
        background = Color(t.surface), onBackground = Color(t.onSurface),
        surface = Color(t.surface), onSurface = Color(t.onSurface),
        surfaceVariant = Color(t.surfaceVariant), onSurfaceVariant = Color(t.onSurfaceVariant),
        surfaceContainer = Color(t.surfaceContainer),
        surfaceContainerHigh = Color(t.surfaceContainerHigh),
        surfaceContainerLow = Color(t.surfaceContainer),
        outline = Color(t.outline)
    )
}

/**
 * Aplica a [content] los colores de la portada (Material You por cómic).
 * Sin semilla, se mantiene el tema de la app.
 */
@Composable
fun CoverTheme(
    seed: Int?,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    if (seed == null) {
        content()
        return
    }
    val scheme = remember(seed, darkTheme) { coverColorScheme(seed, darkTheme) }
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, content = content)
}
