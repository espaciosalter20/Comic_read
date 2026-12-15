package com.comicreader.app.core.extractors

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.comicreader.app.data.models.ComicFormat
import com.github.junrar.Archive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.sf.sevenzipjbinding.ExtractOperationResult
import net.sf.sevenzipjbinding.ISequentialOutStream
import net.sf.sevenzipjbinding.SevenZip
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream
import java.io.File
import java.io.RandomAccessFile

/**
 * Saca solo la portada de un archivo, sin extraer todas las páginas, para que
 * los títulos importados en bloque tengan portada antes de abrirlos.
 */
object CoverExtractor {

    /** Escribe la portada en [out]. Devuelve false si no se pudo. */
    suspend fun extract(file: File, format: ComicFormat, out: File): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            when (format) {
                ComicFormat.CBZ, ComicFormat.ZIP -> fromZip(file, out, preferCover = false)
                ComicFormat.EPUB -> fromZip(file, out, preferCover = true)
                ComicFormat.CBR, ComicFormat.RAR ->
                    runCatching { fromSevenZip(file, out) }.getOrElse { fromJUnrar(file, out) }
                ComicFormat.PDF -> fromPdf(file, out)
                ComicFormat.IMAGE -> { file.copyTo(out, overwrite = true); true }
            }
        }.getOrDefault(false) && out.length() > 0
    }

    private fun fromZip(file: File, out: File, preferCover: Boolean): Boolean {
        val zip = ZipFile(file)
        val images = zip.fileHeaders.filter { !it.isDirectory && isImageFile(it.fileName) }
        // En un EPUB la portada suele llamarse «cover»; en un cómic es la primera página
        val header = (if (preferCover) images.firstOrNull { it.fileName.contains("cover", ignoreCase = true) } else null)
            ?: images.minWithOrNull(compareBy(NaturalOrder) { it.fileName })
            ?: return false
        zip.getInputStream(header).use { src -> out.outputStream().use { src.copyTo(it) } }
        return true
    }

    private fun fromSevenZip(file: File, out: File): Boolean = RandomAccessFile(file, "r").use { raf ->
        val archive = SevenZip.openInArchive(null, RandomAccessFileInStream(raf))
        try {
            val item = archive.simpleInterface.archiveItems
                .filter { !it.isFolder && isImageFile(it.path ?: "") }
                .minWithOrNull(compareBy(NaturalOrder) { it.path ?: "" })
                ?: return@use false
            out.outputStream().use { fos ->
                val result = item.extractSlow(ISequentialOutStream { data -> fos.write(data); data.size })
                check(result == ExtractOperationResult.OK) { "No se pudo extraer la portada: $result" }
            }
            true
        } finally {
            archive.close()
        }
    }

    private fun fromJUnrar(file: File, out: File): Boolean = Archive(file).use { archive ->
        val header = archive.fileHeaders
            .filter { !it.isDirectory && isImageFile(it.fileName) }
            .minWithOrNull(compareBy(NaturalOrder) { it.fileName })
            ?: return@use false
        out.outputStream().use { archive.extractFile(header, it) }
        true
    }

    private fun fromPdf(file: File, out: File): Boolean =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount == 0) return@use false
                renderer.openPage(0).use { page ->
                    val scale = PDF_COVER_WIDTH.toFloat() / page.width
                    val bitmap = Bitmap.createBitmap(
                        PDF_COVER_WIDTH,
                        (page.height * scale).toInt().coerceAtLeast(1),
                        Bitmap.Config.ARGB_8888
                    )
                    // Los PDF sin fondo se verían negros
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                    bitmap.recycle()
                }
                true
            }
        }

    private const val PDF_COVER_WIDTH = 600
}
