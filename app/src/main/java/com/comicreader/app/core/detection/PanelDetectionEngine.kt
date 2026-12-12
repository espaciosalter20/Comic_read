package com.comicreader.app.core.detection

import android.graphics.BitmapFactory
import android.graphics.RectF
import com.comicreader.app.data.models.Panel
import com.comicreader.app.data.models.PanelDetectionResult
import com.comicreader.app.data.models.ReadingDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Motor de detección de viñetas. Las coordenadas de los paneles devueltos están
 * en píxeles de la imagen original ([imageWidth] x [imageHeight]).
 *
 * Es el punto de enganche para un motor basado en ML (por ejemplo MLKit con un
 * modelo TFLite entrenado con viñetas) que podría sustituir o complementar al
 * algoritmo clásico sin tocar el ViewModel.
 */
interface PanelDetectionEngine {
    suspend fun detect(
        imagePath: String,
        imageWidth: Int,
        imageHeight: Int,
        direction: ReadingDirection
    ): PanelDetectionResult
}

/**
 * Motor por defecto: corte recursivo XY sobre una versión reducida de la página.
 */
class XyCutPanelDetector(
    private val xyCut: XyCut = XyCut(),
    private val analysisSide: Int = 800
) : PanelDetectionEngine {

    override suspend fun detect(
        imagePath: String,
        imageWidth: Int,
        imageHeight: Int,
        direction: ReadingDirection
    ): PanelDetectionResult = withContext(Dispatchers.Default) {
        try {
            val longest = maxOf(imageWidth, imageHeight)
            var sample = 1
            while (longest / (sample * 2) >= analysisSide) sample *= 2
            val bitmap = BitmapFactory.decodeFile(
                imagePath,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return@withContext PanelDetectionResult.Error("No se pudo leer la página")

            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            bitmap.recycle()
            val luma = IntArray(pixels.size) { i ->
                val p = pixels[i]
                (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
            }

            val rects = xyCut.detect(luma, w, h, direction == ReadingDirection.RIGHT_TO_LEFT)
            val sx = imageWidth.toFloat() / w
            val sy = imageHeight.toFloat() / h

            val panels = if (rects.size <= 1) {
                listOf(Panel(0, RectF(0f, 0f, imageWidth.toFloat(), imageHeight.toFloat()), 0, 0.5f))
            } else {
                rects.mapIndexed { index, r ->
                    Panel(
                        id = index,
                        bounds = RectF(r.left * sx, r.top * sy, r.right * sx, r.bottom * sy),
                        readingOrder = index,
                        confidence = 0.8f
                    )
                }
            }
            PanelDetectionResult.Success(panels)
        } catch (e: Exception) {
            PanelDetectionResult.Error("Error detectando paneles: ${e.message}")
        }
    }
}
