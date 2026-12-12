package com.comicreader.app.core.color

/**
 * Esquema de color al estilo Material You generado a partir de una semilla
 * (el color de una portada). Kotlin puro (ARGB); la capa de Compose lo
 * convierte en ColorScheme.
 *
 * Se trabaja en HSL: se mantiene el tono (hue) de la semilla, se limita la
 * saturación para que no chille y se fijan luminosidades por rol. Después se
 * garantiza un contraste mínimo de 4.5:1 en los pares texto/fondo.
 */
data class TonalScheme(
    val primary: Int, val onPrimary: Int,
    val primaryContainer: Int, val onPrimaryContainer: Int,
    val secondary: Int, val onSecondary: Int,
    val secondaryContainer: Int, val onSecondaryContainer: Int,
    val tertiary: Int, val onTertiary: Int,
    val tertiaryContainer: Int, val onTertiaryContainer: Int,
    val surface: Int, val onSurface: Int,
    val surfaceVariant: Int, val onSurfaceVariant: Int,
    val surfaceContainer: Int, val surfaceContainerHigh: Int,
    val outline: Int
) {
    companion object {
        const val MIN_CONTRAST = 4.5

        fun fromSeed(seed: Int, dark: Boolean): TonalScheme {
            val (h, s0, _) = toHsl(seed).let { Triple(it[0], it[1], it[2]) }
            val s = s0.coerceIn(0.25f, 0.75f)
            val gray = s0 < 0.08f // semilla casi gris: esquema neutro
            val sat = if (gray) 0.04f else s
            val sat2 = if (gray) 0.03f else s * 0.4f
            val hTer = h + 60f

            val primary = fillable(h, sat, if (dark) 0.78f else 0.38f, dark)
            val primaryContainer = fromHsl(h, sat * 0.7f, if (dark) 0.26f else 0.88f)
            val secondary = fillable(h, sat2, if (dark) 0.76f else 0.40f, dark)
            val secondaryContainer = fromHsl(h, sat2, if (dark) 0.25f else 0.89f)
            val tertiary = fillable(hTer, sat * 0.6f, if (dark) 0.77f else 0.40f, dark)
            val tertiaryContainer = fromHsl(hTer, sat * 0.5f, if (dark) 0.26f else 0.89f)
            val surface = fromHsl(h, if (gray) 0.02f else 0.08f, if (dark) 0.08f else 0.98f)
            val surfaceVariant = fromHsl(h, if (gray) 0.03f else 0.12f, if (dark) 0.22f else 0.90f)
            val surfaceContainer = fromHsl(h, if (gray) 0.02f else 0.10f, if (dark) 0.12f else 0.94f)
            val surfaceContainerHigh = fromHsl(h, if (gray) 0.02f else 0.10f, if (dark) 0.16f else 0.92f)

            return TonalScheme(
                primary = primary,
                onPrimary = onColor(primary, h, sat, dark),
                primaryContainer = primaryContainer,
                onPrimaryContainer = onColor(primaryContainer, h, sat, !dark),
                secondary = secondary,
                onSecondary = onColor(secondary, h, sat2, dark),
                secondaryContainer = secondaryContainer,
                onSecondaryContainer = onColor(secondaryContainer, h, sat2, !dark),
                tertiary = tertiary,
                onTertiary = onColor(tertiary, hTer, sat * 0.6f, dark),
                tertiaryContainer = tertiaryContainer,
                onTertiaryContainer = onColor(tertiaryContainer, hTer, sat * 0.5f, !dark),
                surface = surface,
                onSurface = onColor(surface, h, 0.08f, !dark),
                surfaceVariant = surfaceVariant,
                onSurfaceVariant = onColor(surfaceVariant, h, 0.12f, !dark, preferred = if (dark) 0.80f else 0.30f),
                surfaceContainer = surfaceContainer,
                surfaceContainerHigh = surfaceContainerHigh,
                outline = fromHsl(h, 0.08f, if (dark) 0.58f else 0.48f)
            )
        }

        /**
         * Color de relleno (botones, barras) sobre el que el texto blanco (tema
         * claro) o casi negro (tema oscuro) se lee bien. Algunos tonos, como el
         * verde o el amarillo, son muy luminosos y hay que oscurecerlos más.
         */
        private fun fillable(hue: Float, sat: Float, start: Float, dark: Boolean): Int {
            val text = if (dark) 0xFF101010.toInt() else 0xFFFFFFFF.toInt()
            var l = start
            var c = fromHsl(hue, sat, l)
            while (contrast(c, text) < MIN_CONTRAST + 0.2 && l in 0.05f..0.95f) {
                l += if (dark) 0.02f else -0.02f
                c = fromHsl(hue, sat, l)
            }
            return c
        }

        /**
         * Color de texto sobre [background]: muy oscuro o muy claro del mismo
         * tono, ajustado hasta cumplir [MIN_CONTRAST].
         */
        private fun onColor(
            background: Int,
            hue: Float,
            sat: Float,
            darkText: Boolean,
            preferred: Float = if (darkText) 0.12f else 0.95f
        ): Int {
            var l = preferred
            var c = fromHsl(hue, sat * 0.5f, l)
            while (contrast(c, background) < MIN_CONTRAST && l in 0.01f..0.99f) {
                l += if (darkText) -0.03f else 0.03f
                c = fromHsl(hue, sat * 0.5f, l.coerceIn(0f, 1f))
            }
            if (contrast(c, background) < MIN_CONTRAST) c = if (darkText) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            return c
        }
    }
}
