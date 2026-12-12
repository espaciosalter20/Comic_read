package com.comicreader.app.core.detection

import kotlin.math.abs

/**
 * Rectángulo en píxeles (right y bottom exclusivos). Sin dependencias de Android
 * para poder probar el algoritmo en la JVM.
 */
data class PixelRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val area get() = width.toLong() * height
}

/**
 * Detección de viñetas por corte recursivo XY ("recursive XY-cut").
 *
 * 1. Estima el color del fondo (gutter) a partir del borde de la página, así
 *    funciona con calles blancas, negras o de color.
 * 2. Busca bandas horizontales donde casi toda la fila es fondo y corta la
 *    región por ellas; si no hay, prueba con bandas verticales.
 * 3. Repite en cada trozo. Las hojas del árbol son las viñetas, y el orden de
 *    lectura sale del propio recorrido: arriba-abajo y, dentro de cada fila,
 *    izquierda-derecha (o derecha-izquierda en manga).
 *
 * A diferencia de una rejilla global, acepta filas con distinto número de
 * viñetas y viñetas que ocupan varias columnas.
 */
class XyCut(private val config: Config = Config()) {

    data class Config(
        /** Diferencia máxima de luminancia con el fondo para considerar un píxel "fondo". */
        val backgroundTolerance: Int = 28,
        /** Fracción mínima de píxeles de fondo para que una fila o columna sea calle. */
        val gutterFillRatio: Float = 0.985f,
        /** Grosor mínimo de una calle, en fracción del lado de la página. */
        val minGutterRatio: Float = 0.006f,
        /** Área mínima de una viñeta, en fracción del área de la página. */
        val minPanelAreaRatio: Float = 0.012f,
        /** Lado mínimo de una viñeta, en fracción del lado de la página. */
        val minPanelSideRatio: Float = 0.06f,
        val maxDepth: Int = 8
    )

    /**
     * @param luma luminancia 0-255 por píxel, fila a fila.
     * @param rightToLeft orden de lectura manga.
     */
    fun detect(luma: IntArray, width: Int, height: Int, rightToLeft: Boolean): List<PixelRect> {
        require(luma.size == width * height) { "Tamaño de imagen incoherente" }
        if (width < 8 || height < 8) return emptyList()

        val background = estimateBackground(luma, width, height)
        val isBg = BooleanArray(luma.size) { abs(luma[it] - background) <= config.backgroundTolerance }

        val minGutterH = maxOf(2, (height * config.minGutterRatio).toInt())
        val minGutterW = maxOf(2, (width * config.minGutterRatio).toInt())
        val minArea = (width.toLong() * height * config.minPanelAreaRatio).toLong()
        val minSideW = (width * config.minPanelSideRatio).toInt()
        val minSideH = (height * config.minPanelSideRatio).toInt()

        val result = mutableListOf<PixelRect>()

        fun recurse(region: PixelRect, depth: Int) {
            val trimmed = trim(isBg, width, region) ?: return
            if (trimmed.area < minArea || trimmed.width < minSideW || trimmed.height < minSideH) return

            if (depth < config.maxDepth) {
                val rows = splitBands(isBg, width, trimmed, horizontal = true, minGutterH)
                // Un único trozo menor que la región significa que se han
                // recortado bordes casi vacíos (motas, números de página).
                if (rows.size > 1 || (rows.size == 1 && rows[0] != trimmed)) {
                    rows.forEach { recurse(it, depth + 1) }
                    return
                }
                val cols = splitBands(isBg, width, trimmed, horizontal = false, minGutterW)
                if (cols.size > 1 || (cols.size == 1 && cols[0] != trimmed)) {
                    (if (rightToLeft) cols.asReversed() else cols).forEach { recurse(it, depth + 1) }
                    return
                }
            }
            result += trimmed
        }

        recurse(PixelRect(0, 0, width, height), 0)
        return result
    }

    /** Mediana de la luminancia de una franja de 2 px en todo el borde. */
    private fun estimateBackground(luma: IntArray, width: Int, height: Int): Int {
        val histogram = IntArray(256)
        var count = 0
        for (x in 0 until width) {
            for (y in intArrayOf(0, 1, height - 2, height - 1)) { histogram[luma[y * width + x]]++; count++ }
        }
        for (y in 0 until height) {
            for (x in intArrayOf(0, 1, width - 2, width - 1)) { histogram[luma[y * width + x]]++; count++ }
        }
        var acc = 0
        for (v in 0..255) {
            acc += histogram[v]
            if (acc * 2 >= count) return v
        }
        return 255
    }

    /** Recorta los márgenes de fondo de la región; null si es todo fondo. */
    private fun trim(isBg: BooleanArray, width: Int, r: PixelRect): PixelRect? {
        fun rowHasContent(y: Int): Boolean {
            val base = y * width
            for (x in r.left until r.right) if (!isBg[base + x]) return true
            return false
        }
        fun colHasContent(x: Int, top: Int, bottom: Int): Boolean {
            for (y in top until bottom) if (!isBg[y * width + x]) return true
            return false
        }
        var top = r.top
        while (top < r.bottom && !rowHasContent(top)) top++
        if (top == r.bottom) return null
        var bottom = r.bottom
        while (bottom > top && !rowHasContent(bottom - 1)) bottom--
        var left = r.left
        while (left < r.right && !colHasContent(left, top, bottom)) left++
        var right = r.right
        while (right > left && !colHasContent(right - 1, top, bottom)) right--
        return PixelRect(left, top, right, bottom)
    }

    /**
     * Divide la región por las calles (bandas de fondo de al menos [minGutter]
     * de grosor) en la dirección indicada.
     */
    private fun splitBands(
        isBg: BooleanArray,
        width: Int,
        r: PixelRect,
        horizontal: Boolean,
        minGutter: Int
    ): List<PixelRect> {
        val length = if (horizontal) r.height else r.width
        val span = if (horizontal) r.width else r.height
        val needed = (span * config.gutterFillRatio).toInt()

        val gutter = BooleanArray(length) { i ->
            var bg = 0
            if (horizontal) {
                val base = (r.top + i) * width
                for (x in r.left until r.right) if (isBg[base + x]) bg++
            } else {
                val x = r.left + i
                for (y in r.top until r.bottom) if (isBg[y * width + x]) bg++
            }
            bg >= needed
        }

        val pieces = mutableListOf<PixelRect>()
        var start = 0
        var i = 0
        while (i < length) {
            if (gutter[i]) {
                var j = i
                while (j < length && gutter[j]) j++
                if (j - i >= minGutter && i > start) {
                    pieces += piece(r, horizontal, start, i)
                    start = j
                }
                i = j
            } else {
                i++
            }
        }
        if (start < length) pieces += piece(r, horizontal, start, length)
        return pieces
    }

    private fun piece(r: PixelRect, horizontal: Boolean, from: Int, to: Int) =
        if (horizontal) PixelRect(r.left, r.top + from, r.right, r.top + to)
        else PixelRect(r.left + from, r.top, r.left + to, r.bottom)
}
