package com.comicreader.app.core.opds

import java.net.URI
import java.net.URLDecoder

/** Nombres, extensiones y direcciones para descargar de un catálogo OPDS. */
object OpdsFiles {

    private val MIME_EXT = mapOf(
        "application/vnd.comicbook+zip" to "cbz",
        "application/x-cbz" to "cbz",
        "application/vnd.comicbook-rar" to "cbr",
        "application/x-cbr" to "cbr",
        "application/x-cb7" to "cb7",
        "application/epub+zip" to "epub",
        "application/pdf" to "pdf",
        "application/zip" to "cbz",
        "application/x-zip-compressed" to "cbz",
        "application/x-rar-compressed" to "cbr",
        "application/vnd.rar" to "cbr"
    )

    /** Extensiones que la app sabe abrir. */
    val SUPPORTED = setOf("cbz", "cbr", "zip", "rar", "pdf", "epub")

    /** Orden de preferencia al elegir el formato principal. */
    private val PREFERENCE = listOf("cbz", "cbr", "zip", "rar", "epub", "pdf")

    fun extensionFor(mimeType: String?, href: String?): String? {
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase()
        val fromHref = href?.let(::extensionInUrl)
        // Si la URL ya trae una extensión conocida, manda (Komga sirve .cbr como application/zip a veces)
        if (fromHref != null && fromHref in SUPPORTED) return fromHref
        return MIME_EXT[mime] ?: fromHref
    }

    fun labelFor(extension: String?, mimeType: String?): String =
        extension?.uppercase() ?: mimeType?.substringAfterLast('/')?.substringBefore(';')?.uppercase() ?: "Archivo"

    fun isSupported(acquisition: OpdsAcquisition): Boolean = acquisition.extension in SUPPORTED

    /** Formatos ordenados: los que la app lee primero, por preferencia. */
    fun sorted(acquisitions: List<OpdsAcquisition>): List<OpdsAcquisition> =
        acquisitions.sortedBy { a -> PREFERENCE.indexOf(a.extension).let { if (it < 0) PREFERENCE.size else it } }

    /** «12.3 MB» (dcterms:extent) a bytes. */
    fun parseExtent(value: String?): Long? {
        val m = Regex("([0-9]+(?:[.,][0-9]+)?)\\s*([KMG]i?B|bytes?)", RegexOption.IGNORE_CASE)
            .find(value ?: return null) ?: return null
        val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val mult = when (m.groupValues[2].uppercase().first()) {
            'K' -> 1024.0
            'M' -> 1024.0 * 1024
            'G' -> 1024.0 * 1024 * 1024
            else -> 1.0
        }
        return (n * mult).toLong()
    }

    /**
     * Nombre del archivo descargado: el de Content-Disposition, si no el final
     * de la URL, y si no el título. Siempre termina en [extension] si se sabe.
     */
    fun fileName(contentDisposition: String?, url: String, title: String, extension: String?): String {
        val fromHeader = contentDisposition?.let(::nameFromDisposition)
        val fromUrl = runCatching { URI(url).rawPath }.getOrNull()
            ?.substringAfterLast('/')
            ?.let { runCatching { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrDefault(it) }
            ?.takeIf { extensionInUrl(it) in SUPPORTED }
        val raw = fromHeader ?: fromUrl ?: title
        var name = sanitize(raw).trim().trim('.').ifEmpty { "descarga" }
        val currentExt = name.substringAfterLast('.', "").lowercase()
        if (extension != null && currentExt != extension && !(currentExt in SUPPORTED && fromHeader != null)) {
            name = "$name.$extension"
        }
        return name.take(MAX_NAME)
    }

    private fun nameFromDisposition(header: String): String? {
        // RFC 5987: filename*=UTF-8''nombre%20codificado
        Regex("filename\\*\\s*=\\s*([^']*)'[^']*'([^;]+)", RegexOption.IGNORE_CASE).find(header)?.let { m ->
            val charset = m.groupValues[1].ifBlank { "UTF-8" }
            return runCatching { URLDecoder.decode(m.groupValues[2].trim().replace("+", "%2B"), charset) }.getOrNull()
        }
        Regex("filename\\s*=\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(header)?.let { return it.groupValues[1] }
        Regex("filename\\s*=\\s*([^;]+)", RegexOption.IGNORE_CASE).find(header)?.let { return it.groupValues[1].trim() }
        return null
    }

    private fun extensionInUrl(href: String): String? {
        val path = runCatching { URI(href.replace(" ", "%20")).path }.getOrNull() ?: href
        val last = path.substringAfterLast('/')
        return last.substringAfterLast('.', "").lowercase().takeIf { it.isNotEmpty() && it.length <= 5 }
    }

    /** Nombre válido como archivo o carpeta en Android. */
    fun sanitize(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), "_").replace(Regex("\\s+"), " ").trim()

    /**
     * Direcciones a probar para lo que escribió el usuario: tal cual (con
     * http:// si no trae esquema) y, si no responde un catálogo, las rutas
     * habituales de Komga, Calibre-Web y el servidor de Calibre.
     */
    fun candidateUrls(input: String): List<String> {
        var url = input.trim()
        if (url.isEmpty()) return emptyList()
        if (!url.contains("://")) url = "http://$url"
        val base = url.trimEnd('/')
        val path = runCatching { URI(base).path }.getOrNull().orEmpty()
        val out = mutableListOf(url)
        if (path.isEmpty() || path == "/") {
            out += listOf("$base/opds/v1.2/catalog", "$base/opds", "$base/opds-catalog")
        }
        return out.distinct()
    }

    private const val MAX_NAME = 180
}
