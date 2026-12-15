package com.comicreader.app.data.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private val Context.syncDataStore: DataStore<Preferences> by preferencesDataStore(name = "sync")

/** Si la sincronización está activa, el id de este dispositivo y cuándo se sincronizó. */
@Singleton
class SyncPreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val enabledKey = booleanPreferencesKey("drive_enabled")
    private val deviceIdKey = stringPreferencesKey("device_id")
    private val lastSyncKey = longPreferencesKey("last_sync")

    val enabled: Flow<Boolean> = context.syncDataStore.data.map { it[enabledKey] ?: false }
    val lastSync: Flow<Long?> = context.syncDataStore.data.map { it[lastSyncKey] }

    suspend fun setEnabled(enabled: Boolean) {
        context.syncDataStore.edit { it[enabledKey] = enabled }
    }

    suspend fun setLastSync(time: Long) {
        context.syncDataStore.edit { it[lastSyncKey] = time }
    }

    /** Id aleatorio de esta instalación: da nombre a su archivo en Drive. */
    suspend fun deviceId(): String {
        context.syncDataStore.data.first()[deviceIdKey]?.let { return it }
        val id = UUID.randomUUID().toString().take(8)
        context.syncDataStore.edit { if (it[deviceIdKey] == null) it[deviceIdKey] = id }
        return context.syncDataStore.data.first()[deviceIdKey] ?: id
    }
}
