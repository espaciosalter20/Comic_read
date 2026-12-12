package com.comicreader.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.comicreader.app.core.color.extractPalette
import com.comicreader.app.data.local.ComicDao
import com.comicreader.app.data.local.ComicEntity
import com.comicreader.app.data.local.toModel
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.models.ComicFormat
import com.comicreader.app.data.models.ReadingDirection
import com.comicreader.app.data.models.ReadingMode
import com.comicreader.app.ui.viewmodels.SortOrder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fuente única de verdad para la biblioteca: guarda los archivos importados en
 * almacenamiento interno (para que no se pierdan al limpiar la caché) y su
 * progreso de lectura en Room.
 */
@Singleton
class ComicRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ComicDao
) {
    private val libraryDir = File(context.filesDir, "library").apply { mkdirs() }
    private val coversDir = File(context.filesDir, "covers").apply { mkdirs() }

    fun observeComics(sortOrder: SortOrder): Flow<List<Comic>> {
        val source = when (sortOrder) {
            SortOrder.TITLE -> dao.observeByTitle()
            SortOrder.DATE_ADDED -> dao.observeByDateAdded()
            SortOrder.LAST_READ -> dao.observeByLastRead()
        }
        return source.map { list -> list.map { it.toModel() } }
    }

    suspend fun getComic(id: Long): Comic? = dao.getById(id)?.toModel()

    /**
     * Copia el documento elegido por el usuario a la biblioteca interna y lo
     * registra. Si ya estaba importado, devuelve el registro existente con su
     * progreso.
     */
    suspend fun importFromUri(uri: Uri): Result<Comic> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = queryDisplayName(uri) ?: "comic_${System.currentTimeMillis()}"
            val format = ComicFormat.fromExtension(fileName.substringAfterLast('.', ""))
                ?: error("Formato no soportado: $fileName")

            val target = File(libraryDir, sanitize(fileName))
            if (!target.exists()) {
                val input = context.contentResolver.openInputStream(uri)
                    ?: error("No se pudo leer el archivo")
                input.use { src -> target.outputStream().use { dst -> src.copyTo(dst) } }
            }
            registerFile(target, format)
        }
    }

    /**
     * Registra un archivo que ya existe en disco.
     */
    suspend fun registerFile(file: File, format: ComicFormat): Comic = withContext(Dispatchers.IO) {
        dao.getByPath(file.absolutePath)?.let { return@withContext it.toModel() }
        val entity = ComicEntity(
            title = file.nameWithoutExtension,
            filePath = file.absolutePath,
            format = format
        )
        val id = dao.insert(entity)
        (dao.getById(id) ?: dao.getByPath(file.absolutePath))?.toModel()
            ?: entity.copy(id = id).toModel()
    }

    suspend fun saveProgress(comicId: Long, page: Int, panel: Int) {
        dao.updateProgress(comicId, page, panel, System.currentTimeMillis())
    }

    /**
     * Guarda la posición de un EPUB. El progreso se expresa en porcentaje
     * (0-100) en currentPage/totalPages para que la biblioteca lo muestre.
     */
    suspend fun saveEpubProgress(comicId: Long, locatorJson: String, totalProgression: Double) {
        val percent = (totalProgression * EPUB_PROGRESS_SCALE).toInt().coerceIn(0, EPUB_PROGRESS_SCALE)
        dao.updateEpubProgress(comicId, locatorJson, percent, EPUB_PROGRESS_SCALE, System.currentTimeMillis())
    }

    suspend fun setReadingMode(comicId: Long, mode: ReadingMode?) = dao.setReadingMode(comicId, mode)

    suspend fun setReadingDirection(comicId: Long, direction: ReadingDirection?) =
        dao.setReadingDirection(comicId, direction)

    suspend fun getEpubLocator(comicId: Long): String? = dao.getEpubLocator(comicId)

    suspend fun updateTotalPages(comicId: Long, totalPages: Int) {
        dao.updateTotalPages(comicId, totalPages)
    }

    suspend fun setFavorite(comicId: Long, favorite: Boolean) = dao.setFavorite(comicId, favorite)

    /**
     * Guarda una miniatura de la primera página como portada persistente.
     */
    suspend fun saveCover(comicId: Long, firstPagePath: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(firstPagePath, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= COVER_WIDTH) sample *= 2
            val bitmap = BitmapFactory.decodeFile(
                firstPagePath,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return@runCatching null
            val cover = File(coversDir, "$comicId.jpg")
            cover.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            val seed = bitmap.extractPalette().seed
            bitmap.recycle()
            dao.updateCover(comicId, cover.absolutePath)
            dao.updateCoverColor(comicId, seed)
            cover.absolutePath
        }.getOrNull()
    }

    /**
     * Calcula el color de las portadas guardadas antes de que existiera esta
     * función (o si falló el cálculo).
     */
    suspend fun backfillCoverColors() = withContext(Dispatchers.IO) {
        dao.getWithoutCoverColor().forEach { entity ->
            val path = entity.coverPath ?: return@forEach
            val bitmap = BitmapFactory.decodeFile(path) ?: return@forEach
            dao.updateCoverColor(entity.id, bitmap.extractPalette().seed)
            bitmap.recycle()
        }
    }

    fun fileSize(comic: Comic): Long = File(comic.filePath).length()

    suspend fun delete(comic: Comic) = withContext(Dispatchers.IO) {
        File(comic.filePath).takeIf { it.parentFile == libraryDir }?.delete()
        comic.coverPath?.let { File(it).delete() }
        dao.delete(comic.id)
    }

    private fun queryDisplayName(uri: Uri): String? {
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index >= 0) return cursor.getString(index)
                    }
                }
        }
        return uri.path?.substringAfterLast('/')
    }

    private fun sanitize(name: String) = name.replace(Regex("[\\\\/:*?\"<>|]"), "_")

    private companion object {
        const val COVER_WIDTH = 400
        const val EPUB_PROGRESS_SCALE = 100
    }
}
