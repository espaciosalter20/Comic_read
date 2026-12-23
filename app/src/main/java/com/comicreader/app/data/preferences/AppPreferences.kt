package com.comicreader.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.appDataStore: DataStore<Preferences> by preferencesDataStore(name = "app")

/** Ajustes generales: primer arranque, búsqueda automática de metadatos y Color Script. */
@Singleton
class AppPreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val onboardingDoneKey = booleanPreferencesKey("onboarding_done")
    private val autoMetadataKey = booleanPreferencesKey("auto_metadata")
    private val colorScriptKey = booleanPreferencesKey("color_script")
    private val panelSpotlightKey = booleanPreferencesKey("panel_spotlight")
    private val keepScreenOnKey = booleanPreferencesKey("keep_screen_on")
    private val sleepWhenIdleKey = booleanPreferencesKey("sleep_when_idle")
    private val libraryFoldersKey = stringSetPreferencesKey("library_folders")
    private val libraryFoldersSeededKey = booleanPreferencesKey("library_folders_seeded")
    private val scanFoldersOnStartKey = booleanPreferencesKey("scan_folders_on_start")

    val onboardingDone: Flow<Boolean> = context.appDataStore.data.map { it[onboardingDoneKey] ?: false }
    val autoMetadata: Flow<Boolean> = context.appDataStore.data.map { it[autoMetadataKey] ?: true }

    /** Modo Color Script del lector: el fondo se ilumina con los colores de cada página. */
    val colorScript: Flow<Boolean> = context.appDataStore.data.map { it[colorScriptKey] ?: true }

    suspend fun setColorScript(enabled: Boolean) {
        context.appDataStore.edit { it[colorScriptKey] = enabled }
    }

    /** Lectura guiada: oscurecer el resto de la página alrededor de la viñeta. */
    val panelSpotlight: Flow<Boolean> = context.appDataStore.data.map { it[panelSpotlightKey] ?: true }

    suspend fun setPanelSpotlight(enabled: Boolean) {
        context.appDataStore.edit { it[panelSpotlightKey] = enabled }
    }

    /** La pantalla no se apaga sola mientras se lee. */
    val keepScreenOn: Flow<Boolean> = context.appDataStore.data.map { it[keepScreenOnKey] ?: true }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.appDataStore.edit { it[keepScreenOnKey] = enabled }
    }

    /** Aunque se mantenga encendida, dejar que se apague tras un rato sin tocarla. */
    val sleepWhenIdle: Flow<Boolean> = context.appDataStore.data.map { it[sleepWhenIdleKey] ?: true }

    suspend fun setSleepWhenIdle(enabled: Boolean) {
        context.appDataStore.edit { it[sleepWhenIdleKey] = enabled }
    }

    suspend fun setOnboardingDone() {
        context.appDataStore.edit { it[onboardingDoneKey] = true }
    }

    suspend fun setAutoMetadata(enabled: Boolean) {
        context.appDataStore.edit { it[autoMetadataKey] = enabled }
    }

    /**
     * Carpetas de la biblioteca: las que se agregaron con «Agregar carpeta» o
     * «Agregar Descargas». Cada una es una ruta real («/storage/…») o, sin
     * acceso a todos los archivos, la dirección content:// que dio el selector.
     */
    val libraryFolders: Flow<Set<String>> = context.appDataStore.data.map { it[libraryFoldersKey] ?: emptySet() }

    suspend fun addLibraryFolder(folder: String) {
        context.appDataStore.edit { it[libraryFoldersKey] = (it[libraryFoldersKey] ?: emptySet()) + folder }
    }

    suspend fun removeLibraryFolder(folder: String) {
        context.appDataStore.edit { it[libraryFoldersKey] = (it[libraryFoldersKey] ?: emptySet()) - folder }
    }

    /** true cuando ya se dedujeron las carpetas de una biblioteca anterior a esta función. */
    val libraryFoldersSeeded: Flow<Boolean> = context.appDataStore.data.map { it[libraryFoldersSeededKey] ?: false }

    /** Marca como deducidas y suma [folders] a las carpetas (sin quitar ninguna). */
    suspend fun seedLibraryFolders(folders: Collection<String>) {
        context.appDataStore.edit {
            it[libraryFoldersKey] = (it[libraryFoldersKey] ?: emptySet()) + folders
            it[libraryFoldersSeededKey] = true
        }
    }

    /** Al abrir la app, buscar archivos nuevos en las carpetas de la biblioteca. */
    val scanFoldersOnStart: Flow<Boolean> = context.appDataStore.data.map { it[scanFoldersOnStartKey] ?: true }

    suspend fun setScanFoldersOnStart(enabled: Boolean) {
        context.appDataStore.edit { it[scanFoldersOnStartKey] = enabled }
    }
}
