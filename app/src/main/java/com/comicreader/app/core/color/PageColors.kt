package com.comicreader.app.core.color

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.comicreader.app.core.panels.PanelAlbum
import com.comicreader.app.core.reader.PanelCamera

/** Colores de una página (o de una viñeta) para el modo Color Script: uno para arriba y otro para abajo. */
data class PageGlow(val top: Int, val bottom: Int)

/**
 * Modo Color Script: saca los colores de cada página para iluminar el fondo del
 * lector. Lee la página muy reducida y guarda el resultado por ruta, así que
 * volver a una página ya vista no cuesta nada.
 */
object PageColors {
    private const val SAMPLE_SIDE = 128

    /** Para las viñetas hace falta más detalle: cada una es solo un trozo de la página. */
    private const val PANEL_SAMPLE_SIDE = 512

    private data class PanelsKey(val imagePath: String, val boxes: List<PanelCamera.Box>)

    private val panelCache = LruCache<PanelsKey, List<PageGlow>>(64)
    private val cache = LruCache<String, PageGlow>(256)

    /** Llamar fuera del hilo principal. Devuelve null si la imagen no se puede leer. */
    fun glowFor(imagePath: String, bitmap: Bitmap? = null): PageGlow? {
        cache.get(imagePath)?.let { return it }
        val small = bitmap?.let { scaled(it) } ?: decodeSmall(imagePath, SAMPLE_SIDE) ?: return null
        return try {
            val w = small.width
            val h = small.height
            if (w == 0 || h == 0) return null
            val band = maxOf(1, (h * 0.4f).toInt())
            val top = IntArray(w * band)
            val bottom = IntArray(w * band)
            small.getPixels(top, 0, w, 0, 0, w, band)
            small.getPixels(bottom, 0, w, 0, h - band, w, band)
            PageGlow(PaletteExtractor.extract(top).seed, PaletteExtractor.extract(bottom).seed)
                .also { cache.put(imagePath, it) }
        } catch (e: Exception) {
            null
        } finally {
            if (small !== bitmap) small.recycle()
        }
    }

    /**
     * Colores de cada viñeta de una página, en el mismo orden que [boxes] (en
     * píxeles de una página de [pageW] x [pageH]). Se calculan todas de una vez,
     * con una sola lectura de la página. Donde una viñeta no tiene un color vivo
     * (blanco y negro, casi vacía) se usa el de la página, para que la luz no
     * salte a un tono inventado. Llamar fuera del hilo principal.
     */
    fun panelGlows(imagePath: String, pageW: Int, pageH: Int, boxes: List<PanelCamera.Box>): List<PageGlow>? {
        if (boxes.isEmpty()) return null
        val key = PanelsKey(imagePath, boxes)
        panelCache.get(key)?.let { return it }
        val pageGlow = glowFor(imagePath) ?: return null
        val small = decodeSmall(imagePath, PANEL_SAMPLE_SIDE) ?: return null
        return try {
            boxes.map { box ->
                val crop = PanelAlbum.crop(box, pageW, pageH, small.width, small.height) ?: return@map pageGlow
                val band = maxOf(1, (crop.height * 0.4f).toInt())
                PageGlow(
                    top = vibrantIn(small, crop.left, crop.top, crop.width, band) ?: pageGlow.top,
                    bottom = vibrantIn(small, crop.left, crop.bottom - band, crop.width, band) ?: pageGlow.bottom
                )
            }.also { panelCache.put(key, it) }
        } catch (e: Exception) {
            null
        } finally {
            small.recycle()
        }
    }

    private fun vibrantIn(bitmap: Bitmap, x: Int, y: Int, w: Int, h: Int): Int? {
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, x, y, w, h)
        return PaletteExtractor.extract(pixels).vibrant
    }

    private fun scaled(source: Bitmap): Bitmap {
        val scale = SAMPLE_SIDE.toFloat() / maxOf(source.width, source.height)
        return if (scale < 1f) {
            Bitmap.createScaledBitmap(source, maxOf(1, (source.width * scale).toInt()), maxOf(1, (source.height * scale).toInt()), true)
        } else source
    }

    private fun decodeSmall(path: String, side: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= side) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, opts)
    }
}
