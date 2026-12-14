package com.comicreader.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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

    val onboardingDone: Flow<Boolean> = context.appDataStore.data.map { it[onboardingDoneKey] ?: false }
    val autoMetadata: Flow<Boolean> = context.appDataStore.data.map { it[autoMetadataKey] ?: true }

    /** Modo Color Script del lector: el fondo se ilumina con los colores de cada página. */
    val colorScript: Flow<Boolean> = context.appDataStore.data.map { it[colorScriptKey] ?: true }

    suspend fun setColorScript(enabled: Boolean) {
        context.appDataStore.edit { it[colorScriptKey] = enabled }
    }

    suspend fun setOnboardingDone() {
        context.appDataStore.edit { it[onboardingDoneKey] = true }
    }

    suspend fun setAutoMetadata(enabled: Boolean) {
        context.appDataStore.edit { it[autoMetadataKey] = enabled }
    }
}
