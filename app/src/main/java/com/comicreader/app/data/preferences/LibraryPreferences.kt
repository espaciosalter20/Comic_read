package com.comicreader.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.comicreader.app.data.models.ComicFormat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Cómo se muestra la biblioteca. */
enum class LibraryLayout {
    /** «La pila»: una portada grande delante y el resto apiladas detrás (por defecto). */
    PILE,
    /** Cuadrícula uniforme con portadas 2:3. */
    GRID,
    /** Lista compacta con miniatura, título y progreso. */
    LIST,
    /** Mosaico con la proporción real de cada portada; útil con PDF/EPUB de tamaños distintos. */
    MASONRY
}

/** Sección de la biblioteca: cómics (CBR, CBZ, ZIP, RAR, imágenes) o ebooks (PDF, EPUB). */
enum class LibrarySection(val label: String) {
    COMICS("Cómics"),
    EBOOKS("Ebooks"),
    ALL("Todo");

    fun matches(format: ComicFormat): Boolean = when (this) {
        COMICS -> !format.isEbook
        EBOOKS -> format.isEbook
        ALL -> true
    }
}

private val Context.libraryDataStore: DataStore<Preferences> by preferencesDataStore(name = "library")

@Singleton
class LibraryPreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val layoutKey = stringPreferencesKey("layout")

    val layout: Flow<LibraryLayout> = context.libraryDataStore.data.map { prefs ->
        prefs[layoutKey]?.let { runCatching { LibraryLayout.valueOf(it) }.getOrNull() } ?: LibraryLayout.PILE
    }

    suspend fun setLayout(layout: LibraryLayout) {
        context.libraryDataStore.edit { it[layoutKey] = layout.name }
    }

    private val sectionKey = stringPreferencesKey("section")

    /** Última sección elegida; por defecto, los cómics. */
    val section: Flow<LibrarySection> = context.libraryDataStore.data.map { prefs ->
        prefs[sectionKey]?.let { runCatching { LibrarySection.valueOf(it) }.getOrNull() } ?: LibrarySection.COMICS
    }

    suspend fun setSection(section: LibrarySection) {
        context.libraryDataStore.edit { it[sectionKey] = section.name }
    }
}
