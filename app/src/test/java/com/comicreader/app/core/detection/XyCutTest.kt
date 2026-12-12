package com.comicreader.app.core.detection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XyCutTest {

    private val width = 600
    private val height = 900

    /** Página blanca con viñetas negras en los rectángulos dados. */
    private fun page(vararg panels: PixelRect, bg: Int = 255, ink: Int = 20): IntArray {
        val luma = IntArray(width * height) { bg }
        for (p in panels) for (y in p.top until p.bottom) for (x in p.left until p.right) luma[y * width + x] = ink
        return luma
    }

    @Test
    fun `filas con distinto numero de viñetas se ordenan en Z`() {
        val a = PixelRect(20, 20, 580, 300)        // fila 1: una viñeta ancha
        val b = PixelRect(20, 320, 290, 600)       // fila 2: dos viñetas
        val c = PixelRect(310, 320, 580, 600)
        val d = PixelRect(20, 620, 180, 880)       // fila 3: tres viñetas
        val e = PixelRect(200, 620, 400, 880)
        val f = PixelRect(420, 620, 580, 880)
        val result = XyCut().detect(page(a, b, c, d, e, f), width, height, rightToLeft = false)
        assertEquals(listOf(a, b, c, d, e, f), result)
    }

    @Test
    fun `manga lee de derecha a izquierda`() {
        val left = PixelRect(20, 20, 290, 880)
        val right = PixelRect(310, 20, 580, 880)
        val result = XyCut().detect(page(left, right), width, height, rightToLeft = true)
        assertEquals(listOf(right, left), result)
    }

    @Test
    fun `viñeta alta que ocupa dos filas a la izquierda`() {
        val tall = PixelRect(20, 20, 290, 880)
        val topRight = PixelRect(310, 20, 580, 440)
        val bottomRight = PixelRect(310, 460, 580, 880)
        val result = XyCut().detect(page(tall, topRight, bottomRight), width, height, rightToLeft = false)
        assertEquals(listOf(tall, topRight, bottomRight), result)
    }

    @Test
    fun `calles negras tambien funcionan`() {
        val top = PixelRect(20, 20, 580, 440)
        val bottom = PixelRect(20, 460, 580, 880)
        val result = XyCut().detect(page(top, bottom, bg = 0, ink = 230), width, height, rightToLeft = false)
        assertEquals(listOf(top, bottom), result)
    }

    @Test
    fun `motas pequeñas se descartan`() {
        val panel = PixelRect(20, 20, 580, 880)
        val speck = PixelRect(590, 890, 595, 895)
        val result = XyCut().detect(page(panel, speck), width, height, rightToLeft = false)
        assertEquals(listOf(panel), result)
    }

    @Test
    fun `pagina en blanco no devuelve viñetas`() {
        assertTrue(XyCut().detect(page(), width, height, rightToLeft = false).isEmpty())
    }
}
