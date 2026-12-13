package com.comicreader.app.core.color

import android.graphics.Bitmap

/**
 * Paleta de un Bitmap. Reduce la imagen antes de leer los píxeles, así que es
 * barato llamarlo por página (modo Color Script) además de por portada.
 */
fun Bitmap.extractPalette(maxSide: Int = 96): ImagePalette {
    val scale = maxSide.toFloat() / maxOf(width, height)
    val small = if (scale < 1f) {
        Bitmap.createScaledBitmap(this, maxOf(1, (width * scale).toInt()), maxOf(1, (height * scale).toInt()), true)
    } else this
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    if (small !== this) small.recycle()
    return PaletteExtractor.extract(pixels)
}
