package com.comicreader.app.data.panels

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.hardware.display.DisplayManager
import android.view.Display
import com.comicreader.app.core.color.extractPalette
import com.comicreader.app.core.panels.PanelAlbum
import com.comicreader.app.core.reader.PanelCamera.Box
import com.comicreader.app.data.local.FavoritePanelDao
import com.comicreader.app.data.local.FavoritePanelEntity
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.models.ComicPage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Viñeta del álbum, con su recorte ya localizado en el teléfono. */
data class FavoritePanel(
    val id: Long,
    /** null si el cómic ya no está en la biblioteca. */
    val comicId: Long?,
    val comicTitle: String,
    val page: Int,
    val panel: Int,
    val box: Box,
    val image: File,
    val width: Int,
    val height: Int,
    val seedColor: Int?
) {
    val aspectRatio: Float get() = if (width > 0 && height > 0) width.toFloat() / height else 1f

    /** true si es la viñeta [box] de esa página. */
    fun isAt(comicId: Long, page: Int, box: Box): Boolean =
        this.comicId == comicId && this.page == page && PanelAlbum.samePanel(this.box, box)
}

/** Dónde poner el fondo de pantalla. */
enum class WallpaperTarget(val label: String, val flags: Int) {
    HOME("Inicio", WallpaperManager.FLAG_SYSTEM),
    LOCK("Bloqueo", WallpaperManager.FLAG_LOCK),
    BOTH("Ambas", WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
}

/**
 * Álbum de viñetas favoritas. Cada viñeta se recorta de la página a tamaño
 * original y se guarda aparte: las páginas extraídas son caché y se borran.
 */
@Singleton
class FavoritePanelRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: FavoritePanelDao
) {
    private val dir: File get() = File(context.filesDir, "panels").apply { mkdirs() }

    /** Evita guardar dos veces la misma viñeta si se toca muy seguido. */
    private val mutex = Mutex()

    /**
     * Viñetas guardadas, de la más nueva a la más antigua. Las que no tienen
     * imagen se omiten: pasa al restaurar la copia de Android, que lleva la base
     * de datos pero no los recortes.
     */
    val panels: Flow<List<FavoritePanel>> = dao.observeAll()
        .map { list -> list.map { it.toModel() }.filter { it.image.exists() } }
        .flowOn(Dispatchers.IO)

    /** Guarda la viñeta o la quita si ya estaba. Devuelve true si queda guardada. */
    suspend fun toggle(comic: Comic, page: ComicPage, pageIndex: Int, panelIndex: Int, box: Box): Result<Boolean> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching {
                    val existing = dao.onPage(comic.id, pageIndex)
                        .map { it.toModel() }
                        .filter { it.isAt(comic.id, pageIndex, box) }
                    val wasSaved = existing.any { it.image.exists() }
                    if (!wasSaved) save(comic, page, pageIndex, panelIndex, box)
                    existing.forEach { delete(it) }
                    !wasSaved
                }
            }
        }

    suspend fun remove(panel: FavoritePanel) = withContext(Dispatchers.IO) { delete(panel) }

    private suspend fun delete(panel: FavoritePanel) {
        dao.delete(panel.id)
        panel.image.delete()
    }

    private suspend fun save(comic: Comic, page: ComicPage, pageIndex: Int, panelIndex: Int, box: Box) {
        val bitmap = cropPage(page, box) ?: error("No se pudo recortar la viñeta")
        val file = File(dir, "${UUID.randomUUID()}.jpg")
        try {
            val written = file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            check(written) { "No se pudo guardar la viñeta" }
            dao.insert(
                FavoritePanelEntity(
                    comicId = comic.id,
                    comicTitle = comic.title,
                    page = pageIndex,
                    panel = panelIndex,
                    boxLeft = box.left,
                    boxTop = box.top,
                    boxRight = box.right,
                    boxBottom = box.bottom,
                    fileName = file.name,
                    width = bitmap.width,
                    height = bitmap.height,
                    seedColor = runCatching { bitmap.extractPalette().seed }.getOrNull(),
                    savedAt = System.currentTimeMillis()
                )
            )
        } catch (e: Throwable) {
            file.delete()
            throw e
        } finally {
            bitmap.recycle()
        }
    }

    private fun cropPage(page: ComicPage, box: Box): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(page.imagePath, bounds)
        val crop = PanelAlbum.crop(box, page.width, page.height, bounds.outWidth, bounds.outHeight) ?: return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = PanelAlbum.sampleSize(crop.width, crop.height, MAX_SIDE)
        }
        // Lee solo el trozo de la viñeta, sin cargar la página entera en memoria
        val region = runCatching {
            @Suppress("DEPRECATION")
            val decoder = BitmapRegionDecoder.newInstance(page.imagePath, false)
            try {
                decoder?.decodeRegion(Rect(crop.left, crop.top, crop.right, crop.bottom), options)
            } finally {
                decoder?.recycle()
            }
        }.getOrNull()
        if (region != null) return region

        // Formatos que no se pueden leer por trozos (GIF)
        val full = BitmapFactory.decodeFile(page.imagePath, options) ?: return null
        val scaled = PanelAlbum.crop(box, page.width, page.height, full.width, full.height) ?: return null
        val cut = Bitmap.createBitmap(full, scaled.left, scaled.top, scaled.width, scaled.height)
        if (cut !== full) full.recycle()
        return cut
    }

    /**
     * Imagen del fondo de pantalla, al tamaño de la pantalla en vertical. Si la
     * viñeta no la llena, el resto se ilumina con [glow], como en Color Script.
     */
    suspend fun renderWallpaper(panel: FavoritePanel, fill: Boolean, glow: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val source = BitmapFactory.decodeFile(panel.image.path) ?: return@runCatching null
            val screen = screenSize()
            val w = screen.x
            val h = screen.y
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawColor(BACKGROUND)
            val radius = h * 0.6f
            val soft = Color.argb(140, Color.red(glow), Color.green(glow), Color.blue(glow))
            for (y in listOf(0f, h.toFloat())) {
                val paint = Paint(Paint.DITHER_FLAG).apply {
                    shader = RadialGradient(w / 2f, y, radius, soft, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                }
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            }
            val frame = PanelAlbum.wallpaperFrame(source.width, source.height, w, h, fill)
            canvas.drawBitmap(
                source,
                null,
                RectF(frame.left, frame.top, frame.right, frame.bottom),
                Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            )
            source.recycle()
            out
        }.getOrNull()
    }

    suspend fun setWallpaper(panel: FavoritePanel, fill: Boolean, glow: Int, target: WallpaperTarget): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val manager = WallpaperManager.getInstance(context)
                check(manager.isWallpaperSupported && manager.isSetWallpaperAllowed) {
                    "Este teléfono no permite cambiar el fondo de pantalla"
                }
                val bitmap = renderWallpaper(panel, fill, glow) ?: error("No se pudo preparar el fondo de pantalla")
                try {
                    val id = manager.setBitmap(bitmap, null, true, target.flags)
                    check(id != 0) { "No se pudo cambiar el fondo de pantalla" }
                } finally {
                    bitmap.recycle()
                }
            }
        }

    /** Tamaño real de la pantalla, en vertical. */
    private fun screenSize(): Point {
        val size = Point()
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        @Suppress("DEPRECATION")
        display?.getRealSize(size)
        if (size.x <= 0 || size.y <= 0) {
            val metrics = context.resources.displayMetrics
            size.set(metrics.widthPixels, metrics.heightPixels)
        }
        return Point(minOf(size.x, size.y), maxOf(size.x, size.y))
    }

    private fun FavoritePanelEntity.toModel() = FavoritePanel(
        id = id,
        comicId = comicId,
        comicTitle = comicTitle,
        page = page,
        panel = panel,
        box = Box(boxLeft, boxTop, boxRight, boxBottom),
        image = File(dir, fileName),
        width = width,
        height = height,
        seedColor = seedColor
    )

    private companion object {
        /** Lado máximo del recorte: de sobra para una pantalla y sin gastar memoria de más. */
        const val MAX_SIDE = 3000

        /** Mismo fondo que la app (ComicVerse.Fondo). */
        const val BACKGROUND = 0xFF0E0B14.toInt()
    }
}
