package com.comicreader.app.core.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ColorTest {

    private fun image(vararg parts: Pair<Int, Int>): IntArray =
        parts.flatMap { (color, count) -> List(count) { color } }.toIntArray()

    private val red = rgb(200, 30, 40)
    private val paper = rgb(245, 242, 235)
    private val ink = rgb(15, 15, 18)
    private val slate = rgb(110, 115, 125)

    @Test
    fun `el dominante es el color con mas superficie`() {
        val p = PaletteExtractor.extract(image(paper to 7000, red to 2000, ink to 1000))
        assertTrue(PaletteExtractor.run { abs(red(p.dominant) - 245) < 10 })
    }

    @Test
    fun `el vibrante ignora papel y tinta`() {
        val p = PaletteExtractor.extract(image(paper to 7000, ink to 2000, red to 1000))
        val v = assertNotNullAndGet(p.vibrant)
        assertTrue(abs(red(v) - 200) < 12 && abs(green(v) - 30) < 12)
        assertEquals(v, p.seed)
    }

    @Test
    fun `portada en grises no tiene vibrante y la semilla es el dominante`() {
        val p = PaletteExtractor.extract(image(slate to 6000, paper to 3000, ink to 1000))
        assertNull(p.vibrant)
        assertNotNull(p.muted)
        assertEquals(p.dominant, p.seed)
    }

    @Test
    fun `colores casi iguales se fusionan`() {
        val p = PaletteExtractor.extract(image(rgb(200, 30, 40) to 500, rgb(206, 34, 44) to 500, paper to 500))
        assertEquals(2, p.swatches.size)
    }

    @Test
    fun `pixeles transparentes no cuentan`() {
        val transparentRed = 0x00C81E28
        val p = PaletteExtractor.extract(image(transparentRed to 9000, paper to 100))
        assertTrue(abs(red(p.dominant) - 245) < 10)
    }

    @Test
    fun `hsl ida y vuelta`() {
        for (c in listOf(red, paper, ink, slate, rgb(20, 160, 90), rgb(60, 80, 220))) {
            val hsl = toHsl(c)
            val back = fromHsl(hsl[0], hsl[1], hsl[2])
            assertTrue("$c -> $back", abs(red(c) - red(back)) <= 2 && abs(green(c) - green(back)) <= 2 && abs(blue(c) - blue(back)) <= 2)
        }
    }

    @Test
    fun `el esquema conserva el tono de la semilla y tiene contraste suficiente`() {
        for (seed in listOf(red, slate, rgb(20, 160, 90), rgb(60, 80, 220), rgb(250, 220, 40))) {
            for (dark in listOf(false, true)) {
                val s = TonalScheme.fromSeed(seed, dark)
                val pairs = listOf(
                    s.primary to s.onPrimary,
                    s.primaryContainer to s.onPrimaryContainer,
                    s.secondaryContainer to s.onSecondaryContainer,
                    s.tertiaryContainer to s.onTertiaryContainer,
                    s.surface to s.onSurface,
                    s.surfaceVariant to s.onSurfaceVariant
                )
                pairs.forEach { (bg, fg) ->
                    assertTrue("seed=$seed dark=$dark", contrast(bg, fg) >= TonalScheme.MIN_CONTRAST)
                }
                if (saturation(seed) > 0.2f) {
                    val dh = abs(toHsl(s.primary)[0] - toHsl(seed)[0])
                    assertTrue("hue seed=$seed", minOf(dh, 360f - dh) < 8f)
                }
                assertTrue(if (dark) lightness(s.surface) < 0.2f else lightness(s.surface) > 0.9f)
            }
        }
    }

    private fun <T> assertNotNullAndGet(v: T?): T { assertNotNull(v); return v!! }
}
