package com.comicreader.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.comicreader.app.core.color.extractPalette
import com.comicreader.app.core.extractors.CoverExtractor
import com.comicreader.app.core.library.FileFingerprint
import com.comicreader.app.core.library.RelocationMatcher
import com.comicreader.app.data.local.ComicDao
import com.comicreader.app.data.local.ComicEntity
import com.comicreader.app.data.local.ExcludedFile
import com.comicreader.app.data.local.ExcludedFileDao
import com.comicreader.app.data.local.toModel
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.models.ComicFormat
import com.comicreader.app.data.models.ReadingDirection
import com.comicreader.app.data.models.ReadingMode
import com.comicreader.app.ui.viewmodels.SortOrder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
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
    private val dao: ComicDao,
    private val excludedDao: ExcludedFileDao
) {
    private val libraryDir = File(context.filesDir, "library").apply { mkdirs() }
    private val coversDir = File(context.filesDir, "covers").apply { mkdirs() }

    fun observeComics(sortOrder: SortOrder): Flow<List<Comic>> {
        val source = when (sortOrder) {
            SortOrder.TITLE -> dao.observeByTitle()
            SortOrder.DATE_ADDED -> dao.observeByDateAdded()
            SortOrder.LAST_READ -> dao.observeByLastRead()
        }
        return source.map { list ->
            list.map { e ->
                // Títulos anteriores a la v8: la carpeta sale de la ruta si no es una copia interna
                val folder = e.folder ?: File(e.filePath).parentFile?.takeIf { it != libraryDir }?.name
                // Un stat por título: barato, y marca los que se movieron o están en una SD sin montar
                e.toModel().copy(folder = folder, isMissing = !File(e.filePath).exists())
            }
        }.flowOn(Dispatchers.IO)
    }

    fun hasAllFilesAccess(): Boolean = StorageAccess.hasAllFilesAccess(context)

    suspend fun getComic(id: Long): Comic? = dao.getById(id)?.toModel()

    /**
     * Copia el documento elegido por el usuario a la biblioteca interna y lo
     * registra. Si ya estaba importado, devuelve el registro existente con su
     * progreso. Elegirlo a mano lo saca de la lista de títulos quitados.
     */
    suspend fun importFromUri(uri: Uri): Result<Comic> = withContext(Dispatchers.IO) {
        runCatching {
            // Con acceso a todos los archivos se lee desde su sitio, sin copia
            StorageAccess.fileFromUri(context, uri)?.takeIf { it.isFile }?.let { file ->
                excludedDao.forget(file.name)
                return@runCatching when (val outcome = registerInPlace(file, folderName = null, skipExcluded = false)) {
                    is ImportOutcome.Added -> outcome.comic
                    is ImportOutcome.AlreadyThere -> outcome.comic
                    is ImportOutcome.Relinked -> outcome.comic
                    ImportOutcome.Unsupported -> error("Formato no soportado: ${file.name}")
                    ImportOutcome.Excluded -> error("Título quitado de la biblioteca")
                }
            }
            val fileName = queryDisplayName(uri) ?: "comic_${System.currentTimeMillis()}"
            excludedDao.forget(sanitize(fileName))
            when (val outcome = importStream(fileName, querySize(uri), skipExcluded = false) {
                context.contentResolver.openInputStream(uri)
            }) {
                is ImportOutcome.Added -> outcome.comic
                is ImportOutcome.AlreadyThere -> outcome.comic
                is ImportOutcome.Relinked -> outcome.comic
                ImportOutcome.Unsupported -> error("Formato no soportado: $fileName")
                ImportOutcome.Excluded -> error("Título quitado de la biblioteca")
            }
        }
    }

    /**
     * Copia un archivo a la biblioteca interna si no estaba ya.
     *
     * Un archivo con el mismo nombre y tamaño que una copia existente se
     * considera el mismo título; con el mismo nombre pero otro tamaño (por
     * ejemplo «01.cbz» de dos series distintas) se guarda con otro nombre.
     *
     * @param size tamaño en bytes, o -1 si no se conoce.
     * @param folderName carpeta donde estaba; da contexto a nombres sin letras
     *   («01.cbz» dentro de «Saga» pasa a llamarse «Saga 01»).
     * @param skipExcluded true al importar carpetas: no vuelve a añadir lo que
     *   el usuario quitó.
     */
    suspend fun importStream(
        fileName: String,
        size: Long,
        skipExcluded: Boolean,
        folderName: String? = null,
        open: () -> InputStream?
    ): ImportOutcome = withContext(Dispatchers.IO) {
        val format = ComicFormat.fromExtension(fileName.substringAfterLast('.', ""))
            ?: return@withContext ImportOutcome.Unsupported
        val safeName = sanitize(fileName)
        val title = titleFor(fileName.substringBeforeLast('.'), folderName)
        if (skipExcluded && size >= 0 && excludedDao.isExcluded(safeName, size)) {
            return@withContext ImportOutcome.Excluded
        }

        var target = File(libraryDir, safeName)
        if (target.exists() && size >= 0 && target.length() != size) {
            target = uniqueTarget(safeName, size) ?: target
        }
        if (target.exists()) {
            val known = dao.getByPath(target.absolutePath)
            return@withContext if (known != null) ImportOutcome.AlreadyThere(known.toModel())
            else ImportOutcome.Added(registerFile(target, format, title, folderName))
        }

        // Se copia a un temporal para no dejar archivos a medias si falla
        val partial = File(libraryDir, ".$safeName.part")
        try {
            val input = open() ?: error("No se pudo leer $fileName")
            input.use { src -> partial.outputStream().use { dst -> src.copyTo(dst) } }
            check(partial.renameTo(target)) { "No se pudo guardar $fileName" }
        } finally {
            partial.delete()
        }
        ImportOutcome.Added(registerFile(target, format, title, folderName))
    }

    /**
     * Registra un archivo en su ubicación original, sin copiarlo. Si ya
     * estaba importado como copia interna, el título pasa a leer el original
     * (conserva su progreso) y la copia se borra.
     */
    suspend fun registerInPlace(file: File, folderName: String?, skipExcluded: Boolean): ImportOutcome =
        withContext(Dispatchers.IO) {
            val format = ComicFormat.fromExtension(file.extension)
                ?: return@withContext ImportOutcome.Unsupported
            val size = file.length()
            if (skipExcluded && excludedDao.isExcluded(sanitize(file.name), size)) {
                return@withContext ImportOutcome.Excluded
            }
            dao.getByPath(file.absolutePath)?.let { return@withContext ImportOutcome.AlreadyThere(it.toModel()) }
            findInternalCopy(file.name, size)?.let { copy ->
                adoptOriginal(copy, file)
                return@withContext ImportOutcome.AlreadyThere(copy.toModel().copy(filePath = file.absolutePath))
            }
            // ¿Es un título de la biblioteca que se movió? Se vuelve a vincular con su progreso
            findLostTitle(file)?.let { lost ->
                relink(lost, file)
                return@withContext ImportOutcome.Relinked(lost.toModel().copy(filePath = file.absolutePath))
            }
            val title = titleFor(file.nameWithoutExtension, folderName)
            ImportOutcome.Added(registerFile(file, format, title, file.parentFile?.name))
        }

    /**
     * true si el archivo ya está en la biblioteca (por su ruta o como copia
     * interna con el mismo nombre y tamaño) o se quitó a propósito: la
     * revisión de carpetas al abrir la app no lo vuelve a tocar.
     */
    suspend fun isKnownFile(fileName: String, size: Long, file: File?): Boolean = withContext(Dispatchers.IO) {
        val safeName = sanitize(fileName)
        if (size >= 0 && excludedDao.isExcluded(safeName, size)) return@withContext true
        if (file != null && dao.getByPath(file.absolutePath) != null) return@withContext true
        if (size >= 0) findInternalCopy(fileName, size) != null
        else File(libraryDir, safeName).exists()
    }

    /**
     * Carpetas de los títulos que se leen en su sitio, sin repetir subcarpetas
     * (para bibliotecas anteriores a que se recordaran las carpetas).
     */
    suspend fun inPlaceRoots(): List<String> = withContext(Dispatchers.IO) {
        com.comicreader.app.core.library.LibraryRoots.fromFiles(
            dao.getAll().map { it.filePath },
            excludedPrefixes = listOf(context.filesDir.absolutePath)
        )
    }

    /** Título guardado como copia interna con ese nombre y tamaño, si lo hay. */
    private suspend fun findInternalCopy(fileName: String, size: Long): ComicEntity? {
        val safeName = sanitize(fileName)
        val base = safeName.substringBeforeLast('.')
        val ext = safeName.substringAfterLast('.', "")
        val names = sequenceOf(safeName) + (2..MAX_NAME_VARIANTS).asSequence()
            .map { n -> if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext" }
        for (name in names) {
            val copy = File(libraryDir, name)
            if (copy.exists() && copy.length() == size) dao.getByPath(copy.absolutePath)?.let { return it }
        }
        return null
    }

    /** Hace que el título lea el original y borra la copia interna. */
    private suspend fun adoptOriginal(copy: ComicEntity, original: File) {
        relink(copy, original)
        File(copy.filePath).delete()
    }

    /** Apunta el título a [file] conservando progreso, portada y metadatos. */
    private suspend fun relink(entity: ComicEntity, file: File) {
        dao.updateLocation(
            entity.id,
            file.absolutePath,
            file.parentFile?.takeIf { it != libraryDir }?.name ?: entity.folder,
            file.length(),
            FileFingerprint.of(file)
        )
    }

    /** Título cuyo archivo desapareció y que [file] puede sustituir (misma huella o nombre). */
    private suspend fun findLostTitle(file: File): ComicEntity? {
        val size = file.length()
        val lost = dao.getAll().filter { it.fileSize == null || it.fileSize == size }
            .filter { !File(it.filePath).exists() }
        if (lost.isEmpty()) return null
        val match = RelocationMatcher.match(
            // Sin tamaño guardado se compara solo el nombre
            lost.map { it.toLost() ?: RelocationMatcher.Lost(it.id, File(it.filePath).name, size, null, it.folder) },
            sequenceOf(RelocationMatcher.Found(file.absolutePath, file.name, size, file.parentFile?.name)),
            fingerprintOf = { FileFingerprint.of(file) }
        )
        val id = match.keys.firstOrNull() ?: return null
        return lost.first { it.id == id }
    }

    /** Datos para buscarlo; null si no se sabe su tamaño (no hay con qué compararlo). */
    private fun ComicEntity.toLost(): RelocationMatcher.Lost? {
        val name = File(filePath).name
        val size = fileSize ?: return null
        return RelocationMatcher.Lost(id, name, size, fingerprint, folder ?: File(filePath).parentFile?.name)
    }

    /**
     * Guarda tamaño y huella de los títulos registrados antes de que
     * existieran (mientras su archivo siga en su sitio).
     */
    suspend fun backfillFingerprints() = withContext(Dispatchers.IO) {
        dao.getWithoutFingerprint().forEach { e ->
            val file = File(e.filePath)
            if (!file.isFile) return@forEach
            FileFingerprint.of(file)?.let { dao.updateFingerprint(e.id, file.length(), it) }
        }
    }

    /**
     * Busca en el almacenamiento del teléfono los archivos de los títulos que
     * ya no están en su sitio y los vuelve a vincular. Los títulos sin huella
     * (guardados antes de la v10 y movidos antes de calcularla) se buscan por
     * nombre; su tamaño se toma de cualquier archivo con ese nombre.
     */
    suspend fun relocateMissing(onScanned: (Int) -> Unit = {}): RelocateResult = withContext(Dispatchers.IO) {
        val all = dao.getAll()
        val missing = all.filter { !File(it.filePath).exists() }
        if (missing.isEmpty()) return@withContext RelocateResult(0, 0)
        val known = all.mapTo(HashSet()) { it.filePath }

        val withSize = missing.mapNotNull { it.toLost() }
        // Sin tamaño guardado solo queda el nombre: se aceptan si hay un único archivo con ese nombre
        val byNameOnly = missing.filter { it.fileSize == null }
            .groupBy { File(it.filePath).name.lowercase() }
        val nameHits = mutableMapOf<String, MutableList<File>>()

        val bySize = withSize.mapTo(HashSet()) { it.size }
        val candidates = mutableListOf<RelocationMatcher.Found>()
        var scanned = 0
        walkStorage().forEach { file ->
            scanned++
            if (scanned % 500 == 0) onScanned(scanned)
            if (file.absolutePath in known) return@forEach
            val size = file.length()
            if (size in bySize) {
                candidates += RelocationMatcher.Found(file.absolutePath, file.name, size, file.parentFile?.name)
            }
            val lower = file.name.lowercase()
            if (lower in byNameOnly) nameHits.getOrPut(lower) { mutableListOf() } += file
        }

        val matches = RelocationMatcher.match(withSize, candidates.asSequence()) { FileFingerprint.of(File(it.path)) }
        var found = 0
        val used = HashSet<String>()
        matches.forEach { (id, f) ->
            val entity = missing.first { it.id == id }
            relink(entity, File(f.path))
            used += f.path
            found++
        }
        byNameOnly.forEach { (name, entities) ->
            val files = nameHits[name].orEmpty().filter { it.absolutePath !in used }
            if (entities.size == 1 && files.size == 1) {
                relink(entities.single(), files.single())
                found++
            }
        }
        RelocateResult(found = found, stillMissing = missing.size - found)
    }

    /**
     * Vincula un título perdido con el archivo que el usuario eligió a mano.
     * Con acceso a todos los archivos se lee desde su sitio; si no, se copia.
     */
    suspend fun relinkFromUri(comicId: Long, uri: Uri): Result<Comic> = withContext(Dispatchers.IO) {
        runCatching {
            val entity = dao.getById(comicId) ?: error("El título ya no está en la biblioteca")
            val file = StorageAccess.fileFromUri(context, uri)?.takeIf { it.isFile }
                ?: copyIntoLibrary(queryDisplayName(uri) ?: File(entity.filePath).name) {
                    context.contentResolver.openInputStream(uri)
                }
            ComicFormat.fromExtension(file.extension) ?: error("Formato no soportado: ${file.name}")
            dao.getByPath(file.absolutePath)?.let { other ->
                if (other.id != comicId) error("«${file.name}» ya es otro título de la biblioteca")
            }
            relink(entity, file)
            entity.toModel().copy(filePath = file.absolutePath)
        }
    }

    /** Copia un documento a la biblioteca interna con un nombre libre. */
    private fun copyIntoLibrary(fileName: String, open: () -> InputStream?): File {
        val safeName = sanitize(fileName)
        val target = File(libraryDir, safeName).takeIf { !it.exists() } ?: uniqueTarget(safeName, -1)
            ?: error("No se pudo guardar $fileName")
        val partial = File(libraryDir, ".$safeName.part")
        try {
            val input = open() ?: error("No se pudo leer $fileName")
            input.use { src -> partial.outputStream().use { dst -> src.copyTo(dst) } }
            check(partial.renameTo(target)) { "No se pudo guardar $fileName" }
        } finally {
            partial.delete()
        }
        return target
    }

    /** Todos los archivos del almacenamiento compartido y las SD (sin ocultos ni Android/). */
    private fun walkStorage(): Sequence<File> = StorageAccess.storageRoots().asSequence().flatMap { root ->
        root.walkTopDown()
            .onEnter { it == root || !StorageAccess.isSkippedDir(it) }
            .filter { it.isFile }
    }

    /** true si el título se lee desde una copia guardada dentro de la app. */
    fun isInternalCopy(comic: Comic): Boolean = File(comic.filePath).parentFile == libraryDir

    /**
     * Busca el original de cada copia interna en el almacenamiento del
     * teléfono (mismo nombre y tamaño); si lo encuentra, el título pasa a
     * leerlo desde ahí y la copia se borra. Las copias sin original se quedan.
     */
    suspend fun freeInternalCopies(onScanned: (Int) -> Unit = {}): FreeCopiesResult = withContext(Dispatchers.IO) {
        val copies = dao.getUnderPath(libraryDir.absolutePath + File.separator)
            .filter { File(it.filePath).parentFile == libraryDir }
        if (copies.isEmpty()) return@withContext FreeCopiesResult(0, 0, 0)

        // Nombres y tamaños que buscamos; quitamos el « (2)» que se añadía a los repetidos
        val variant = Regex(" \\(\\d+\\)$")
        fun key(name: String, size: Long): String {
            val base = name.substringBeforeLast('.').replace(variant, "")
            val ext = name.substringAfterLast('.', "")
            return "${sanitize(base).lowercase()}.${ext.lowercase()}|$size"
        }
        val wanted = copies.associateBy { File(it.filePath).let { f -> key(f.name, f.length()) } }.toMutableMap()

        var scanned = 0
        val found = mutableMapOf<String, File>()
        walkStorage().forEach { file ->
            scanned++
            if (scanned % 500 == 0) onScanned(scanned)
            val k = key(file.name, file.length())
            if (k in wanted && k !in found) found[k] = file
        }

        var freed = 0
        var freedBytes = 0L
        found.forEach { (k, original) ->
            val copy = wanted.remove(k) ?: return@forEach
            if (dao.getByPath(original.absolutePath) != null) return@forEach
            freedBytes += File(copy.filePath).length()
            adoptOriginal(copy, original)
            freed++
        }
        FreeCopiesResult(freed = freed, freedBytes = freedBytes, kept = copies.size - freed)
    }

    /**
     * Busca «nombre (2).ext», «nombre (3).ext»…: devuelve uno libre o uno que
     * ya tenga el mismo tamaño (el mismo archivo importado antes).
     */
    private fun uniqueTarget(safeName: String, size: Long): File? {
        val base = safeName.substringBeforeLast('.')
        val ext = safeName.substringAfterLast('.', "")
        for (n in 2..MAX_NAME_VARIANTS) {
            val candidate = File(libraryDir, if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext")
            if (!candidate.exists() || candidate.length() == size) return candidate
        }
        return null
    }

    /**
     * Genera la portada sin abrir el cómic (para importaciones en bloque).
     */
    suspend fun generateCover(comic: Comic) = withContext(Dispatchers.IO) {
        if (comic.coverPath != null) return@withContext
        val tmp = File(context.cacheDir, "cover_${comic.id}.tmp")
        try {
            if (CoverExtractor.extract(File(comic.filePath), comic.format, tmp)) {
                saveCover(comic.id, tmp.absolutePath)
            }
        } finally {
            tmp.delete()
        }
    }

    /**
     * Registra un archivo que ya existe en disco.
     */
    suspend fun registerFile(
        file: File,
        format: ComicFormat,
        title: String = file.nameWithoutExtension,
        folder: String? = file.parentFile?.takeIf { it != libraryDir }?.name
    ): Comic = withContext(Dispatchers.IO) {
        dao.getByPath(file.absolutePath)?.let { return@withContext it.toModel() }
        val entity = ComicEntity(
            title = title,
            filePath = file.absolutePath,
            format = format,
            folder = folder,
            fileSize = file.length(),
            fingerprint = FileFingerprint.of(file)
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

    suspend fun dismissFromContinueReading(comicId: Long) = dao.dismissFromContinueReading(comicId)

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

    /**
     * Quita un título de la biblioteca: borra la copia interna de la app, su
     * portada y su progreso. El archivo original (en Descargas, la tarjeta SD,
     * etc.) no se toca. Se recuerda para que no vuelva al reimportar su carpeta.
     */
    suspend fun remove(comic: Comic) = withContext(Dispatchers.IO) {
        val file = File(comic.filePath)
        if (file.exists()) excludedDao.insert(ExcludedFile(sanitize(file.name), file.length()))
        // Solo se borra la copia interna (de títulos importados antes); nunca el original
        if (file.parentFile == libraryDir) file.delete()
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

    private fun querySize(uri: Uri): Long {
        if (uri.scheme != "content") return uri.path?.let { File(it).length() } ?: -1
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst() && index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else -1L
            }
        }.getOrNull() ?: -1L
    }

    private fun titleFor(baseName: String, folderName: String?): String =
        if (folderName != null && baseName.none { it.isLetter() }) "$folderName $baseName" else baseName

    private fun sanitize(name: String) = name.replace(Regex("[\\\\/:*?\"<>|]"), "_")

    private companion object {
        const val COVER_WIDTH = 400
        const val EPUB_PROGRESS_SCALE = 100
        const val MAX_NAME_VARIANTS = 50
    }
}

/** Resultado de importar un archivo. */
sealed interface ImportOutcome {
    data class Added(val comic: Comic) : ImportOutcome
    data class AlreadyThere(val comic: Comic) : ImportOutcome
    /** El usuario lo había quitado de la biblioteca. */
    data object Excluded : ImportOutcome
    data object Unsupported : ImportOutcome
    /** Era un título cuyo archivo se había movido: se volvió a vincular. */
    data class Relinked(val comic: Comic) : ImportOutcome
}

/** Resultado de buscar títulos movidos. */
data class RelocateResult(val found: Int, val stillMissing: Int)

/** Resultado de liberar copias internas. */
data class FreeCopiesResult(val freed: Int, val freedBytes: Long, val kept: Int)
