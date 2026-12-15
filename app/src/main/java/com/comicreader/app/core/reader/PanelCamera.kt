package com.comicreader.app.core.reader

/**
 * Cámara de la lectura guiada (viñeta a viñeta). Kotlin puro para poder
 * probarla en la JVM.
 *
 * La página se dibuja ajustada a la pantalla (como ContentScale.Fit) y encima
 * se aplica una transformación con origen en la esquina superior izquierda:
 *
 *     pantalla = escala * (origen_ajuste + punto_imagen * escala_ajuste) + traslación
 *
 * [focus] calcula la escala y la traslación que encuadran un rectángulo de la
 * imagen (una viñeta o la página entera) en el centro de la pantalla.
 */
object PanelCamera {

    /** Zoom máximo sobre la página ajustada; evita ampliar de más viñetas diminutas. */
    const val MAX_ZOOM = 4f

    /** Margen alrededor de la viñeta, en fracción de su lado. */
    const val PADDING = 0.04f

    /** Rectángulo en píxeles de la imagen original. */
    data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val width get() = right - left
        val height get() = bottom - top
        val centerX get() = (left + right) / 2f
        val centerY get() = (top + bottom) / 2f

        /** Interpolación lineal entre dos encuadres (t entre 0 y 1). */
        fun lerp(to: Box, t: Float) = Box(
            left + (to.left - left) * t,
            top + (to.top - top) * t,
            right + (to.right - right) * t,
            bottom + (to.bottom - bottom) * t
        )
    }

    /** Transformación a aplicar sobre la página ajustada (origen en 0,0). */
    data class Viewport(val scale: Float, val translationX: Float, val translationY: Float)

    /** Cómo queda la página ajustada a la pantalla: escala y esquina superior izquierda. */
    data class Fit(val scale: Float, val left: Float, val top: Float)

    fun fit(imageW: Float, imageH: Float, viewW: Float, viewH: Float): Fit {
        if (imageW <= 0f || imageH <= 0f || viewW <= 0f || viewH <= 0f) return Fit(1f, 0f, 0f)
        val s = minOf(viewW / imageW, viewH / imageH)
        return Fit(s, (viewW - imageW * s) / 2f, (viewH - imageH * s) / 2f)
    }

    fun fullPage(imageW: Float, imageH: Float) = Box(0f, 0f, imageW, imageH)

    /**
     * Encuadra [target] (en píxeles de la imagen) en una vista de [viewW] x [viewH].
     * Nunca aleja por debajo de la página entera ni amplía más de [maxZoom]. Si la
     * página ampliada cubre la pantalla, no deja ver fuera de ella: así la viñeta
     * de un borde se pega al borde en lugar de quedar rodeada de negro.
     */
    fun focus(
        imageW: Float,
        imageH: Float,
        viewW: Float,
        viewH: Float,
        target: Box,
        padding: Float = PADDING,
        maxZoom: Float = MAX_ZOOM
    ): Viewport {
        if (imageW <= 0f || imageH <= 0f || viewW <= 0f || viewH <= 0f) return Viewport(1f, 0f, 0f)
        if (target.width <= 0f || target.height <= 0f) return Viewport(1f, 0f, 0f)
        val fit = fit(imageW, imageH, viewW, viewH)

        val boxW = target.width * fit.scale * (1f + 2f * padding)
        val boxH = target.height * fit.scale * (1f + 2f * padding)
        val scale = minOf(viewW / boxW, viewH / boxH).coerceIn(1f, maxZoom)

        val cx = fit.left + target.centerX * fit.scale
        val cy = fit.top + target.centerY * fit.scale
        val tx = clampAxis(viewW / 2f - scale * cx, scale, fit.left, imageW * fit.scale, viewW)
        val ty = clampAxis(viewH / 2f - scale * cy, scale, fit.top, imageH * fit.scale, viewH)
        return Viewport(scale, tx, ty)
    }

    /**
     * Limita la traslación de un eje para que la imagen ampliada no deje hueco
     * en pantalla; si la imagen es más pequeña que la vista, la centra.
     */
    private fun clampAxis(t: Float, scale: Float, start: Float, length: Float, view: Float): Float {
        val scaledLength = length * scale
        if (scaledLength <= view) return (view - scaledLength) / 2f - scale * start
        val max = -scale * start
        val min = view - scale * (start + length)
        return t.coerceIn(min, max)
    }

    /** Lleva un rectángulo de la imagen a coordenadas de pantalla con el [viewport] dado. */
    fun toScreen(box: Box, fit: Fit, viewport: Viewport): Box {
        fun x(v: Float) = viewport.scale * (fit.left + v * fit.scale) + viewport.translationX
        fun y(v: Float) = viewport.scale * (fit.top + v * fit.scale) + viewport.translationY
        return Box(x(box.left), y(box.top), x(box.right), y(box.bottom))
    }
}
