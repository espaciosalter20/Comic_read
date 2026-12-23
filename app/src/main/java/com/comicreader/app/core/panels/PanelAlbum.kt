package com.comicreader.app.core.panels

import com.comicreader.app.core.reader.PanelCamera.Box
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Cuentas del álbum de viñetas favoritas: reconocer una viñeta ya guardada,
 * recortarla de su página y encuadrarla como fondo de pantalla. Kotlin puro
 * para poder probarlo en la JVM.
 */
object PanelAlbum {

    /** Cuánto deben coincidir dos rectángulos (0..1) para ser la misma viñeta. */
    const val SAME_PANEL = 0.9f

    /** Recorte en píxeles enteros: [right] y [bottom] quedan fuera. */
    data class Crop(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left
        val height get() = bottom - top
    }

    /** Intersección entre unión de dos rectángulos: 1 si son iguales, 0 si no se tocan. */
    fun overlap(a: Box, b: Box): Float {
        val w = minOf(a.right, b.right) - maxOf(a.left, b.left)
        val h = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        if (w <= 0f || h <= 0f) return 0f
        val shared = w * h
        val union = a.width * a.height + b.width * b.height - shared
        return if (union <= 0f) 0f else shared / union
    }

    /**
     * true si [a] y [b] son la misma viñeta. No se exige igualdad exacta para
     * que siga reconociéndose si el detector mejora y mueve un poco el borde.
     */
    fun samePanel(a: Box, b: Box): Boolean = overlap(a, b) >= SAME_PANEL

    /** Índice de la viñeta tocada en ([x], [y]); si hay varias, la más pequeña. -1 si ninguna. */
    fun panelAt(boxes: List<Box>, x: Float, y: Float): Int =
        boxes.indices
            .filter { i -> boxes[i].let { x >= it.left && x <= it.right && y >= it.top && y <= it.bottom } }
            .minByOrNull { i -> boxes[i].width * boxes[i].height } ?: -1

    /**
     * Recorte de [box] (en coordenadas de una página de [pageW] x [pageH]) sobre
     * la imagen real de [imageW] x [imageH], sin salirse de ella. Null si no
     * queda nada que recortar.
     */
    fun crop(box: Box, pageW: Int, pageH: Int, imageW: Int, imageH: Int): Crop? {
        if (pageW <= 0 || pageH <= 0 || imageW <= 0 || imageH <= 0) return null
        val sx = imageW.toFloat() / pageW
        val sy = imageH.toFloat() / pageH
        val crop = Crop(
            left = floor(box.left * sx).toInt().coerceIn(0, imageW),
            top = floor(box.top * sy).toInt().coerceIn(0, imageH),
            right = ceil(box.right * sx).toInt().coerceIn(0, imageW),
            bottom = ceil(box.bottom * sy).toInt().coerceIn(0, imageH)
        )
        return crop.takeIf { it.width > 0 && it.height > 0 }
    }

    /** Reducción (potencia de 2) para que el lado mayor no pase de [maxSide]. */
    fun sampleSize(width: Int, height: Int, maxSide: Int): Int {
        var sample = 1
        while (maxOf(width, height) / sample > maxSide) sample *= 2
        return sample
    }

    /**
     * Dónde dibujar una viñeta en una pantalla de [screenW] x [screenH]. Con
     * [fill] cubre toda la pantalla y se recorta lo que sobra; sin él se ve
     * entera y centrada.
     */
    fun wallpaperFrame(panelW: Int, panelH: Int, screenW: Int, screenH: Int, fill: Boolean): Box {
        if (panelW <= 0 || panelH <= 0) return Box(0f, 0f, screenW.toFloat(), screenH.toFloat())
        val sx = screenW.toFloat() / panelW
        val sy = screenH.toFloat() / panelH
        val scale = if (fill) maxOf(sx, sy) else minOf(sx, sy)
        val w = panelW * scale
        val h = panelH * scale
        val left = (screenW - w) / 2f
        val top = (screenH - h) / 2f
        return Box(left, top, left + w, top + h)
    }
}
