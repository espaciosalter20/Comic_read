package com.comicreader.app.data.opds

import android.content.Context
import android.os.Environment
import com.comicreader.app.core.opds.OpdsAcquisition
import com.comicreader.app.core.opds.OpdsEntry
import com.comicreader.app.core.opds.OpdsFiles
import com.comicreader.app.data.metadata.MetadataSyncer
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.remote.OpdsServer
import com.comicreader.app.data.repository.ComicRepository
import com.comicreader.app.data.repository.ImportOutcome
import com.comicreader.app.data.repository.StorageAccess
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Estado de la descarga de un formato de un título. */
sealed interface DownloadState {
    /** [fraction] es null si el servidor no dice el tamaño. */
    data class Running(val fraction: Float?, val bytes: Long) : DownloadState
    data class Done(val comic: Comic) : DownloadState
    data class Failed(val message: String) : DownloadState
}

/**
 * Descarga títulos de un catálogo OPDS y los añade a la biblioteca.
 *
 * Con «acceso a todos los archivos» se guardan en Descargas/ComicVerse, a la
 * vista y fuera de la app (sobreviven si se desinstala); sin él, como copia
 * interna, igual que una importación normal. La biblioteca los reparte en
 * pilas por el nombre de cada archivo (ComicVerse es una carpeta contenedora).
 */
@Singleton
class OpdsDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OpdsClient,
    private val repository: ComicRepository,
    private val metadataSyncer: MetadataSyncer
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = mutableMapOf<String, Job>()

    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    /** Por URL de descarga. */
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun download(server: OpdsServer, entry: OpdsEntry, acquisition: OpdsAcquisition) {
        val key = acquisition.url
        if (jobs[key]?.isActive == true) return
        set(key, DownloadState.Running(null, 0))
        jobs[key] = scope.launch {
            val state = try {
                DownloadState.Done(fetch(server, entry, acquisition, key))
            } catch (e: CancellationException) {
                null
            } catch (e: OpdsException) {
                DownloadState.Failed(e.message ?: "No se pudo descargar")
            } catch (e: Exception) {
                DownloadState.Failed(e.message ?: "No se pudo descargar")
            }
            if (state == null) {
                _states.update { it - key }
            } else {
                set(key, state)
                _messages.tryEmit(
                    when (state) {
                        is DownloadState.Done -> "«${entry.title}» está en tu biblioteca"
                        is DownloadState.Failed -> "«${entry.title}»: ${state.message}"
                        else -> ""
                    }
                )
            }
        }
    }

    fun cancel(acquisition: OpdsAcquisition) {
        jobs.remove(acquisition.url)?.cancel()
    }

    private suspend fun fetch(
        server: OpdsServer,
        entry: OpdsEntry,
        acquisition: OpdsAcquisition,
        key: String
    ): Comic {
        client.open(server, acquisition.url).use { response ->
            val body = response.body ?: throw OpdsException("El servidor no devolvió el archivo")
            val total = body.contentLength().takeIf { it > 0 } ?: acquisition.length ?: -1L
            val name = OpdsFiles.fileName(
                response.header("Content-Disposition"),
                response.request.url.toString(),
                entry.title,
                acquisition.extension
            )
            val input = ProgressInputStream(body.byteStream()) { read ->
                set(key, DownloadState.Running(if (total > 0) (read.toFloat() / total).coerceIn(0f, 1f) else null, read))
            }
            val outcome = if (StorageAccess.hasAllFilesAccess(context)) {
                val file = saveToPublicFolder(input, name, total)
                repository.registerInPlace(file, ROOT_FOLDER, skipExcluded = false)
            } else {
                repository.importStream(name, total, skipExcluded = false, folderName = ROOT_FOLDER) { input }
            }
            return when (outcome) {
                is ImportOutcome.Added -> outcome.comic.also {
                    repository.generateCover(it)
                    metadataSyncer.enqueue(it.id)
                }
                is ImportOutcome.AlreadyThere -> outcome.comic
                is ImportOutcome.Relinked -> outcome.comic
                else -> throw OpdsException("La app no sabe abrir este formato")
            }
        }
    }

    /** Guarda en Descargas/ComicVerse/ sin dejar archivos a medias. */
    private suspend fun saveToPublicFolder(input: InputStream, name: String, total: Long): File {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), ROOT_FOLDER)
        if (!dir.isDirectory && !dir.mkdirs()) throw OpdsException("No se pudo crear la carpeta ${dir.path}")
        var target = File(dir, name)
        // El mismo archivo ya descargado: no se repite
        if (target.isFile && total > 0 && target.length() == total) return target
        if (target.exists()) target = uniqueName(dir, name)
        val partial = File(dir, ".$name.part")
        try {
            input.use { src ->
                partial.outputStream().use { dst ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = src.read(buffer)
                        if (n < 0) break
                        dst.write(buffer, 0, n)
                    }
                }
            }
            if (!partial.renameTo(target)) throw OpdsException("No se pudo guardar $name")
        } finally {
            partial.delete()
        }
        return target
    }

    private fun uniqueName(dir: File, name: String): File {
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        for (n in 2..999) {
            val f = File(dir, if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext")
            if (!f.exists()) return f
        }
        return File(dir, "$base (${System.currentTimeMillis()}).$ext")
    }

    private fun set(key: String, state: DownloadState) = _states.update { it + (key to state) }

    /** Cuenta los bytes leídos y avisa como mucho cada 256 KB. */
    private class ProgressInputStream(input: InputStream, private val onRead: (Long) -> Unit) : FilterInputStream(input) {
        private var read = 0L
        private var reported = 0L

        override fun read(): Int = super.read().also { if (it >= 0) advance(1) }

        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) advance(it.toLong()) }

        private fun advance(n: Long) {
            read += n
            if (read - reported >= 256 * 1024) {
                reported = read
                onRead(read)
            }
        }
    }

    companion object {
        const val ROOT_FOLDER = "ComicVerse"
    }
}
