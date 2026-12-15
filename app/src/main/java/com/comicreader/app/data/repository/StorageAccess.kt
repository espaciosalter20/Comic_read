package com.comicreader.app.data.repository

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import java.io.File

/**
 * Acceso directo a los archivos del teléfono por su ruta real. Con el permiso
 * de «acceso a todos los archivos» la biblioteca lee cada cómic desde donde
 * está, sin guardar una copia.
 */
object StorageAccess {

    fun hasAllFilesAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Convierte lo que devuelve el selector del sistema (una carpeta o un
     * archivo) en su ruta real. Devuelve null si no hay permiso o si el
     * proveedor no corresponde a un archivo del almacenamiento (p. ej. Drive).
     */
    fun fileFromUri(context: Context, uri: Uri): File? {
        if (!hasAllFilesAccess(context)) return null
        val file = runCatching { resolve(context, uri) }.getOrNull() ?: return null
        return file.takeIf { it.exists() && it.canRead() }
    }

    private fun resolve(context: Context, uri: Uri): File? {
        if (uri.scheme == "file") return uri.path?.let(::File)
        if (uri.scheme != "content") return null
        val isDocument = DocumentsContract.isDocumentUri(context, uri)
        val docId = if (isDocument) DocumentsContract.getDocumentId(uri) else DocumentsContract.getTreeDocumentId(uri)
        return when (uri.authority) {
            EXTERNAL_STORAGE -> {
                val volume = docId.substringBefore(':')
                val path = docId.substringAfter(':', "")
                val root = when (volume) {
                    "primary" -> Environment.getExternalStorageDirectory()
                    "home" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                    else -> File("/storage/$volume")
                }
                if (path.isEmpty()) root else File(root, path)
            }
            DOWNLOADS -> when {
                docId.startsWith("raw:") -> File(docId.removePrefix("raw:"))
                docId == "downloads" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                docId.startsWith("msf:") -> mediaStorePath(context, docId.removePrefix("msf:").toLongOrNull())
                else -> dataColumn(context, uri)
            }
            MEDIA -> mediaStorePath(context, docId.substringAfter(':').toLongOrNull())
            else -> null
        }
    }

    /** Ruta de un elemento de MediaStore (legible con acceso a todos los archivos). */
    @Suppress("DEPRECATION")
    private fun mediaStorePath(context: Context, id: Long?): File? {
        id ?: return null
        val uri = ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id)
        return context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
            ?.use { c -> if (c.moveToFirst() && !c.isNull(0)) File(c.getString(0)) else null }
    }

    /** Algunos proveedores aún exponen la ruta en la columna _data. */
    @Suppress("DEPRECATION")
    private fun dataColumn(context: Context, uri: Uri): File? =
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
            ?.use { c -> if (c.moveToFirst() && !c.isNull(0)) File(c.getString(0)) else null }

    /**
     * Raíces donde buscar originales: el almacenamiento interno compartido y
     * las tarjetas SD montadas.
     */
    fun storageRoots(): List<File> {
        val primary = Environment.getExternalStorageDirectory()
        val others = File("/storage").listFiles()
            ?.filter { it.isDirectory && it.canRead() && it.name != "emulated" && it.name != "self" }
            .orEmpty()
        return listOf(primary) + others
    }

    /** Carpetas que no se recorren: ocultas y las privadas de otras apps. */
    fun isSkippedDir(dir: File): Boolean = dir.name.startsWith('.') || dir.name == "Android"

    private const val EXTERNAL_STORAGE = "com.android.externalstorage.documents"
    private const val DOWNLOADS = "com.android.providers.downloads.documents"
    private const val MEDIA = "com.android.providers.media.documents"
}
