package com.comicreader.app.core.color

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Paleta de una imagen (portada o página). Kotlin puro: sirve para los colores
 * Material You de la biblioteca y, más adelante, para el modo Color Script, que
 * necesita la misma extracción página a página.
 */
data class ImagePalette(
    /** Color que más superficie ocupa. */
    val dominant: Int,
    /** Color saturado más representativo, si lo hay. */
    val vibrant: Int?,
    /** Color apagado más representativo, si lo hay. */
    val muted: Int?,
    /** Colores agrupados, de más a menos frecuente. */
    val swatches: List<Swatch>
) {
    /** Semilla para generar un esquema de color: lo vibrante manda, si existe. */
    val seed: Int get() = vibrant ?: dominant
}

data class Swatch(val color: Int, val population: Int)

object PaletteExtractor {

    private const val MIN_VIBRANT_SATURATION = 0.35f
    private const val MAX_MUTED_SATURATION = 0.35f

    /**
     * @param argb píxeles en ARGB (por ejemplo de Bitmap.getPixels).
     * @param maxSamples se toma como mucho este número de píxeles, repartidos.
     */
    fun extract(argb: IntArray, maxSamples: Int = 12_000): ImagePalette {
        require(argb.isNotEmpty()) { "Imagen vacía" }
        val step = max(1, argb.size / maxSamples)

        // Histograma con 5 bits por canal (32768 cubos): rápido y suficiente.
        val counts = IntArray(1 shl 15)
        val sumR = LongArray(1 shl 15)
        val sumG = LongArray(1 shl 15)
        val sumB = LongArray(1 shl 15)
        var i = 0
        while (i < argb.size) {
            val p = argb[i]
            if ((p ushr 24) >= 128) {
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val key = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
                counts[key]++
                sumR[key] += r.toLong(); sumG[key] += g.toLong(); sumB[key] += b.toLong()
            }
            i += step
        }

        val raw = counts.indices.filter { counts[it] > 0 }.map { key ->
            val n = counts[key]
            Swatch(rgb((sumR[key] / n).toInt(), (sumG[key] / n).toInt(), (sumB[key] / n).toInt()), n)
        }
        if (raw.isEmpty()) return ImagePalette(0xFF000000.toInt(), null, null, emptyList())

        val swatches = merge(raw.sortedByDescending { it.population })
        val dominant = swatches.first().color

        // Se ignoran casi blancos y casi negros: suelen ser papel y tinta.
        fun usable(c: Int): Boolean { val l = lightness(c); return l in 0.12f..0.92f }

        val vibrant = swatches
            .filter { usable(it.color) && saturation(it.color) >= MIN_VIBRANT_SATURATION }
            .maxByOrNull { saturation(it.color) * sqrt(it.population.toFloat()) }?.color
        val muted = swatches
            .filter { usable(it.color) && saturation(it.color) < MAX_MUTED_SATURATION }
            .maxByOrNull { it.population }?.color

        return ImagePalette(dominant, vibrant, muted, swatches.take(16))
    }

    /** Fusiona colores parecidos (distancia RGB < 40) para que la paleta no quede fragmentada. */
    private fun merge(sorted: List<Swatch>): List<Swatch> {
        val out = mutableListOf<Swatch>()
        for (s in sorted.take(512)) {
            val idx = out.indexOfFirst { distance(it.color, s.color) < 40 }
            if (idx < 0) {
                out += s
            } else {
                val t = out[idx]
                val n = t.population + s.population
                out[idx] = Swatch(
                    rgb(
                        (red(t.color) * t.population + red(s.color) * s.population) / n,
                        (green(t.color) * t.population + green(s.color) * s.population) / n,
                        (blue(t.color) * t.population + blue(s.color) * s.population) / n
                    ),
                    n
                )
            }
        }
        return out.sortedByDescending { it.population }
    }

    private fun distance(a: Int, b: Int): Double {
        val dr = (red(a) - red(b)).toDouble()
        val dg = (green(a) - green(b)).toDouble()
        val db = (blue(a) - blue(b)).toDouble()
        return sqrt(dr * dr + dg * dg + db * db)
    }
}

// --- Utilidades de color (ARGB y HSL) -------------------------------------

fun rgb(r: Int, g: Int, b: Int): Int =
    (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

fun red(c: Int) = (c shr 16) and 0xFF
fun green(c: Int) = (c shr 8) and 0xFF
fun blue(c: Int) = c and 0xFF

/** Devuelve [hue 0-360, saturation 0-1, lightness 0-1]. */
fun toHsl(c: Int): FloatArray {
    val r = red(c) / 255f
    val g = green(c) / 255f
    val b = blue(c) / 255f
    val mx = max(r, max(g, b))
    val mn = min(r, min(g, b))
    val l = (mx + mn) / 2f
    if (mx == mn) return floatArrayOf(0f, 0f, l)
    val d = mx - mn
    val s = if (l > 0.5f) d / (2f - mx - mn) else d / (mx + mn)
    val h = when (mx) {
        r -> ((g - b) / d + (if (g < b) 6f else 0f))
        g -> ((b - r) / d + 2f)
        else -> ((r - g) / d + 4f)
    } * 60f
    return floatArrayOf(h, s, l)
}

fun fromHsl(h: Float, s: Float, l: Float): Int {
    val hh = ((h % 360f) + 360f) % 360f / 360f
    val ss = s.coerceIn(0f, 1f)
    val ll = l.coerceIn(0f, 1f)
    if (ss == 0f) { val v = (ll * 255f + 0.5f).toInt(); return rgb(v, v, v) }
    val q = if (ll < 0.5f) ll * (1 + ss) else ll + ss - ll * ss
    val p = 2 * ll - q
    fun hue(t0: Float): Float {
        var t = t0
        if (t < 0) t += 1f
        if (t > 1) t -= 1f
        return when {
            t < 1f / 6f -> p + (q - p) * 6f * t
            t < 1f / 2f -> q
            t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
            else -> p
        }
    }
    return rgb(
        (hue(hh + 1f / 3f) * 255f + 0.5f).toInt(),
        (hue(hh) * 255f + 0.5f).toInt(),
        (hue(hh - 1f / 3f) * 255f + 0.5f).toInt()
    )
}

fun saturation(c: Int) = toHsl(c)[1]
fun lightness(c: Int) = toHsl(c)[2]

/** Luminancia relativa WCAG. */
fun luminance(c: Int): Double {
    fun ch(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }
    return 0.2126 * ch(red(c)) + 0.7152 * ch(green(c)) + 0.0722 * ch(blue(c))
}

/** Contraste WCAG entre dos colores (1 a 21). */
fun contrast(a: Int, b: Int): Double {
    val la = luminance(a)
    val lb = luminance(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
}
