package com.comicreader.app.core.color

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache

/** Colores de una página para el modo Color Script: uno para arriba y otro para abajo. */
data class PageGlow(val top: Int, val bottom: Int)

/**
 * Modo Color Script: saca los colores de cada página para iluminar el fondo del
 * lector. Lee la página muy reducida y guarda el resultado por ruta, así que
 * volver a una página ya vista no cuesta nada.
 */
object PageColors {
    private const val SAMPLE_SIDE = 128
    private val cache = LruCache<String, PageGlow>(256)

    /** Llamar fuera del hilo principal. Devuelve null si la imagen no se puede leer. */
    fun glowFor(imagePath: String, bitmap: Bitmap? = null): PageGlow? {
        cache.get(imagePath)?.let { return it }
        val small = bitmap?.let { scaled(it) } ?: decodeSmall(imagePath) ?: return null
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

    private fun scaled(source: Bitmap): Bitmap {
        val scale = SAMPLE_SIDE.toFloat() / maxOf(source.width, source.height)
        return if (scale < 1f) {
            Bitmap.createScaledBitmap(source, maxOf(1, (source.width * scale).toInt()), maxOf(1, (source.height * scale).toInt()), true)
        } else source
    }

    private fun decodeSmall(path: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SAMPLE_SIDE) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, opts)
    }
}
