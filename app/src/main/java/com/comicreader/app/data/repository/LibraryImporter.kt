package com.comicreader.app.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import com.comicreader.app.data.metadata.MetadataSyncer
import com.comicreader.app.data.models.ComicFormat
import com.comicreader.app.data.preferences.AppPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Importa muchos archivos de una vez: una carpeta con todas sus subcarpetas o
 * varios archivos elegidos juntos. Corre fuera de la pantalla (sobrevive a
 * girar el teléfono) y publica su avance en [progress].
 */
@Singleton
class LibraryImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: ComicRepository,
    private val metadataSyncer: MetadataSyncer,
    private val appPreferences: AppPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _progress = MutableStateFlow<ImportProgress?>(null)
    val progress: StateFlow<ImportProgress?> = _progress.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    /** Un aviso por importación (o liberación de copias) terminada. */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Carpeta elegida con el selector del sistema (árbol de documentos). */
    fun importTree(treeUri: Uri) = start {
        rememberTree(treeUri)
        scanTree(treeUri)
    }

    /** Varios archivos elegidos a la vez en el selector. */
    fun importDocuments(uris: List<Uri>) = start { scanDocuments(uris) }

    /** Carpeta del almacenamiento leída directamente (con acceso a todos los archivos). */
    fun importDirectory(dir: File) = start {
        appPreferences.addLibraryFolder(dir.absolutePath)
        scanDirectory(dir)
    }

    /** Carpeta Descargas del teléfono, con sus subcarpetas. */
    fun importDownloads() = importDirectory(
        android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
    )

    /**
     * Cambia las copias internas por sus originales (mismo nombre y tamaño)
     * y borra las copias.
     */
    fun freeInternalCopies() {
        if (job?.isActive == true) return
        job = scope.launch {
            _progress.value = ImportProgress(scanning = true, label = "Buscando los originales de las copias…")
            val message = try {
                val r = repository.freeInternalCopies { n ->
                    _progress.value = ImportProgress(scanning = true, label = "Buscando los originales de las copias…", current = "$n archivos revisados")
                }
                when {
                    r.freed == 0 && r.kept == 0 -> "No hay copias internas"
                    r.freed == 0 -> "No se encontraron los originales de ${r.kept} copias; se conservan"
                    else -> buildString {
                        append(if (r.freed == 1) "1 copia liberada" else "${r.freed} copias liberadas")
                        append(" (").append(formatBytes(r.freedBytes)).append(")")
                        if (r.kept > 0) append(" · ${r.kept} sin original, se conservan")
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) "Cancelado" else e.message ?: "No se pudo liberar"
            } finally {
                _progress.value = null
            }
            _messages.tryEmit(message)
        }
    }

    /**
     * Busca en el teléfono los títulos cuyo archivo se movió y los vuelve a
     * vincular. [quiet]: búsqueda automática al abrir la app; solo avisa si
     * encuentra algo.
     */
    fun relocateMissing(quiet: Boolean = false) {
        if (job?.isActive == true) return
        job = scope.launch {
            val label = "Buscando títulos movidos…"
            _progress.value = ImportProgress(scanning = true, label = label)
            val message = try {
                val r = repository.relocateMissing { n ->
                    _progress.value = ImportProgress(scanning = true, label = label, current = "$n archivos revisados")
                }
                when {
                    r.found == 0 && r.stillMissing == 0 -> "Todos los títulos están en su sitio".takeUnless { quiet }
                    r.found == 0 -> "No se encontraron ${plural(r.stillMissing, "título movido", "títulos movidos")}"
                        .takeUnless { quiet }
                    else -> buildString {
                        append(plural(r.found, "título movido encontrado", "títulos movidos encontrados"))
                        if (r.stillMissing > 0) append(" · ${r.stillMissing} siguen sin aparecer")
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) "Búsqueda cancelada"
                else (e.message ?: "No se pudo buscar").takeUnless { quiet }
            } finally {
                _progress.value = null
            }
            message?.let { _messages.tryEmit(it) }
        }
    }

    /** Solo una revisión por arranque de la app. */
    @Volatile private var scannedOnStart = false

    /**
     * Revisión al abrir la app: busca en las carpetas de la biblioteca los
     * archivos que no están en ella y los suma. No quita nada ni avisa de lo
     * que falta; solo avisa si agregó algo.
     */
    fun scanLibraryFolders() {
        if (scannedOnStart) return
        scannedOnStart = true
        start(quiet = true) {
            if (!appPreferences.scanFoldersOnStart.first()) return@start emptyList()
            seedFoldersOnce()
            val folders = appPreferences.libraryFolders.first()
            folders.flatMap { folder ->
                currentCoroutineContext().ensureActive()
                // Una carpeta que ya no existe o una tarjeta SD sin montar se salta
                runCatching { scanFolder(folder) }.getOrDefault(emptyList())
            }.filterNot { c -> repository.isKnownFile(c.name, c.size, c.file) }
                .distinctBy { it.file?.absolutePath ?: "${it.folder}/${it.name}/${it.size}" }
        }
    }

    private suspend fun scanFolder(folder: String): List<Candidate> =
        if (folder.startsWith("content://")) {
            val uri = Uri.parse(folder)
            val granted = context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
            if (granted || StorageAccess.fileFromUri(context, uri) != null) scanTree(uri) else emptyList()
        } else {
            val dir = File(folder)
            if (dir.isDirectory && dir.canRead()) scanDirectory(dir) else emptyList()
        }

    /**
     * Las bibliotecas creadas antes de esta versión no tienen carpetas
     * guardadas: se deducen una vez de los títulos que se leen en su sitio.
     */
    private suspend fun seedFoldersOnce() {
        if (appPreferences.libraryFoldersSeeded.first()) return
        val roots = if (repository.hasAllFilesAccess()) repository.inPlaceRoots() else emptyList()
        appPreferences.seedLibraryFolders(roots)
    }

    /**
     * Recuerda una carpeta elegida con el selector. Con acceso a todos los
     * archivos se guarda su ruta real; si no, la dirección del selector con
     * permiso de lectura permanente.
     */
    private suspend fun rememberTree(treeUri: Uri) {
        val dir = StorageAccess.fileFromUri(context, treeUri)?.takeIf { it.isDirectory }
        if (dir != null) {
            appPreferences.addLibraryFolder(dir.absolutePath)
            return
        }
        val kept = runCatching {
            context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.isSuccess
        if (kept) appPreferences.addLibraryFolder(treeUri.toString())
    }

    private fun plural(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

    /** Cancela la importación en curso y las que esperaban turno. */
    fun cancel() {
        scope.coroutineContext[Job]?.children?.forEach { it.cancel() }
    }

    /** [quiet]: revisión automática; no muestra la búsqueda y solo avisa si agregó algo. */
    private fun start(quiet: Boolean = false, scan: suspend () -> List<Candidate>) {
        // Si ya hay una importación en marcha, esta espera su turno (el
        // asistente inicial permite elegir varias carpetas seguidas)
        val previous = job?.takeIf { it.isActive }
        job = scope.launch {
            previous?.join()
            if (!quiet) _progress.value = ImportProgress(scanning = true)
            val summary = ImportSummary()
            try {
                val candidates = scan()
                if (quiet && candidates.isEmpty()) return@launch
                _progress.value = ImportProgress(total = candidates.size, label = "Agregando archivos nuevos de tus carpetas…".takeIf { quiet })
                candidates.forEachIndexed { index, c ->
                    currentCoroutineContext().ensureActive()
                    _progress.value = ImportProgress(
                        done = index,
                        total = candidates.size,
                        current = c.name,
                        label = "Archivo nuevo ${index + 1} de ${candidates.size} de tus carpetas".takeIf { quiet }
                    )
                    val outcome = runCatching {
                        if (c.file != null) repository.registerInPlace(c.file, c.folder, skipExcluded = true)
                        else repository.importStream(c.name, c.size, skipExcluded = true, folderName = c.folder, open = c.open)
                    }.getOrNull()
                    when (outcome) {
                        is ImportOutcome.Added -> {
                            summary.added++
                            repository.generateCover(outcome.comic)
                            metadataSyncer.enqueue(outcome.comic.id)
                        }
                        is ImportOutcome.AlreadyThere -> summary.alreadyThere++
                        is ImportOutcome.Relinked -> summary.relinked++
                        ImportOutcome.Excluded -> summary.excluded++
                        ImportOutcome.Unsupported, null -> summary.failed++
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) summary.cancelled = true
                else if (!quiet) summary.error = e.message ?: "No se pudo leer la carpeta"
            } finally {
                _progress.value = null
                val message = if (quiet) summary.quietMessage() else summary.message()
                message?.let { _messages.tryEmit(it) }
            }
        }
    }

    // ---- Búsqueda de archivos ----

    /**
     * Archivo encontrado. Con [file] se registra en su sitio; sin él (no hay
     * permiso o no es un archivo local) se copia leyendo [open].
     */
    private class Candidate(
        val name: String,
        val size: Long,
        val folder: String?,
        val file: File? = null,
        val open: () -> InputStream?
    )

    private suspend fun scanTree(treeUri: Uri): List<Candidate> {
        StorageAccess.fileFromUri(context, treeUri)?.takeIf { it.isDirectory }?.let { return scanDirectory(it) }
        val resolver = context.contentResolver
        val found = mutableListOf<Candidate>()
        suspend fun walk(documentId: String, folderName: String?, depth: Int) {
            if (depth > MAX_DEPTH) return
            currentCoroutineContext().ensureActive()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
            val projection = arrayOf(
                Document.COLUMN_DOCUMENT_ID,
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE,
                Document.COLUMN_SIZE
            )
            val subfolders = mutableListOf<Pair<String, String>>()
            resolver.query(children, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2)
                    if (name.startsWith('.')) continue
                    if (mime == Document.MIME_TYPE_DIR) {
                        subfolders += id to name
                    } else if (isImportable(name)) {
                        val size = if (cursor.isNull(3)) -1L else cursor.getLong(3)
                        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                        found += Candidate(name, size, folderName) { resolver.openInputStream(uri) }
                    }
                }
            }
            subfolders.forEach { (id, name) -> walk(id, name, depth + 1) }
        }
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootName = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
            .let { queryString(it, Document.COLUMN_DISPLAY_NAME) }
        walk(rootId, rootName, 0)
        return found.sortedWith(compareBy({ it.folder ?: "" }, { it.name.lowercase() }))
    }

    private fun scanDocuments(uris: List<Uri>): List<Candidate> {
        val resolver = context.contentResolver
        return uris.mapNotNull { uri ->
            val name = queryString(uri, OpenableColumns.DISPLAY_NAME) ?: return@mapNotNull null
            val size = queryString(uri, OpenableColumns.SIZE)?.toLongOrNull() ?: -1L
            // Elegidos uno a uno: también se aceptan imágenes sueltas
            if (ComicFormat.fromExtension(name.substringAfterLast('.', "")) == null) return@mapNotNull null
            val file = StorageAccess.fileFromUri(context, uri)?.takeIf { it.isFile }
            Candidate(name, size, null, file) { resolver.openInputStream(uri) }
        }
    }

    private fun scanDirectory(dir: File): List<Candidate> =
        dir.walkTopDown()
            .maxDepth(MAX_DEPTH)
            .onEnter { it == dir || !StorageAccess.isSkippedDir(it) }
            .filter { it.isFile && isImportable(it.name) }
            .map { file -> Candidate(file.name, file.length(), file.parentFile?.name, file) { file.inputStream() } }
            .sortedWith(compareBy({ it.folder ?: "" }, { it.name.lowercase() }))
            .toList()

    private fun queryString(uri: Uri, column: String): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
        }
    }.getOrNull()

    private companion object {
        const val MAX_DEPTH = 12

        /**
         * En carpetas solo se buscan cómics y libros: las imágenes sueltas
         * (fotos, capturas) no se importan una a una.
         */
        fun isImportable(name: String): Boolean {
            val format = ComicFormat.fromExtension(name.substringAfterLast('.', "")) ?: return false
            return format != ComicFormat.IMAGE
        }
    }
}

/** Avance de una importación en bloque. */
data class ImportProgress(
    val scanning: Boolean = false,
    /** Texto principal; null = el de importar. */
    val label: String? = null,
    val done: Int = 0,
    val total: Int = 0,
    val current: String? = null
)

/** Resumen al terminar una importación en bloque. */
class ImportSummary {
    var added = 0
    var alreadyThere = 0
    var relinked = 0
    var excluded = 0
    var failed = 0
    var cancelled = false
    var error: String? = null

    /** Texto para el aviso de la biblioteca. */
    fun message(): String {
        error?.let { return it }
        if (added + alreadyThere + relinked + excluded + failed == 0) {
            return if (cancelled) "Importación cancelada" else "No se encontraron cómics ni libros en esa carpeta"
        }
        val parts = buildList {
            add(if (added == 1) "1 título agregado" else "$added títulos agregados")
            if (relinked > 0) add(if (relinked == 1) "1 movido encontrado de nuevo" else "$relinked movidos encontrados de nuevo")
            if (alreadyThere > 0) add("$alreadyThere ya estaban")
            if (excluded > 0) add("$excluded quitados antes")
            if (failed > 0) add("$failed con error")
        }
        return (if (cancelled) "Cancelado: " else "") + parts.joinToString(" · ")
    }

    /** Aviso de la revisión al abrir la app: solo si sumó algo. */
    fun quietMessage(): String? {
        if (added == 0 && relinked == 0) return null
        val parts = buildList {
            if (added > 0) add(if (added == 1) "1 archivo nuevo agregado" else "$added archivos nuevos agregados")
            if (relinked > 0) add(if (relinked == 1) "1 movido encontrado de nuevo" else "$relinked movidos encontrados de nuevo")
        }
        return parts.joinToString(" · ") + " desde tus carpetas"
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(java.util.Locale.getDefault(), "%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(java.util.Locale.getDefault(), "%.1f MB", bytes / (1L shl 20).toDouble())
    else -> String.format(java.util.Locale.getDefault(), "%d KB", bytes / 1024)
}
