package com.comicreader.app.ui.viewmodels

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comicreader.app.core.library.FolderLabel
import com.comicreader.app.data.preferences.AppPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** Carpeta de la biblioteca que se revisa al abrir la app. */
data class LibraryFolder(val key: String, val name: String, val location: String)

/** Ajustes de la revisión de carpetas al abrir la app. */
@HiltViewModel
class LibraryFoldersViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: AppPreferences
) : ViewModel() {

    val scanOnStart: StateFlow<Boolean> =
        preferences.scanFoldersOnStart.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val folders: StateFlow<List<LibraryFolder>> = preferences.libraryFolders
        .map { set -> set.map(::describe).sortedBy { it.name.lowercase() } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setScanOnStart(enabled: Boolean) {
        viewModelScope.launch { preferences.setScanFoldersOnStart(enabled) }
    }

    /** Deja de revisarla; sus títulos se quedan en la biblioteca. */
    fun remove(folder: LibraryFolder) {
        viewModelScope.launch {
            preferences.removeLibraryFolder(folder.key)
            if (folder.key.startsWith("content://")) {
                runCatching {
                    context.contentResolver.releasePersistableUriPermission(
                        Uri.parse(folder.key), Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
        }
    }

    private fun describe(key: String): LibraryFolder =
        if (key.startsWith("content://")) {
            val docId = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(key)) }.getOrNull()
            LibraryFolder(
                key,
                docId?.let(FolderLabel::fromTreeDocumentId) ?: "Carpeta",
                docId?.substringAfter(':', "")?.ifEmpty { null } ?: "Elegida con el selector"
            )
        } else {
            val file = File(key)
            LibraryFolder(key, file.name.ifEmpty { key }, shortPath(key))
        }

    /** «/storage/emulated/0/Comics/Marvel» → «Comics/Marvel». */
    private fun shortPath(path: String): String {
        val internal = "/storage/emulated/0/"
        return when {
            path.startsWith(internal) -> path.removePrefix(internal)
            path.startsWith("/storage/") -> "Tarjeta: " + path.removePrefix("/storage/").substringAfter('/', path)
            else -> path
        }
    }
}
