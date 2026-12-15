package com.comicreader.app.ui.viewmodels

import android.app.PendingIntent
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comicreader.app.data.sync.GoogleDriveAuth
import com.comicreader.app.data.sync.ProgressSync
import com.comicreader.app.data.sync.SyncStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Ajustes de la sincronización del progreso con Google Drive. */
@HiltViewModel
class SyncViewModel @Inject constructor(
    private val sync: ProgressSync,
    private val auth: GoogleDriveAuth
) : ViewModel() {

    val enabled: StateFlow<Boolean?> = sync.enabled.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val lastSync: StateFlow<Long?> = sync.lastSync.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val status: StateFlow<SyncStatus> = sync.status

    /** Pantalla de Google pendiente de lanzar (elegir cuenta / dar permiso). */
    private val _consent = MutableStateFlow<PendingIntent?>(null)
    val consent: StateFlow<PendingIntent?> = _consent.asStateFlow()

    private val _connectError = MutableStateFlow<String?>(null)
    val connectError: StateFlow<String?> = _connectError.asStateFlow()

    private val _connecting = MutableStateFlow(false)
    val connecting: StateFlow<Boolean> = _connecting.asStateFlow()

    fun connect() {
        _connectError.value = null
        _connecting.value = true
        viewModelScope.launch { handle(auth.authorize()) }
    }

    /** La pantalla de Google ya se lanzó. */
    fun consentLaunched() {
        _consent.value = null
    }

    fun onConsentResult(data: Intent?) {
        viewModelScope.launch { handle(auth.fromIntent(data)) }
    }

    fun syncNow() {
        viewModelScope.launch { sync.sync() }
    }

    fun disconnect() {
        viewModelScope.launch { sync.disable() }
    }

    private suspend fun handle(outcome: GoogleDriveAuth.Outcome) {
        when (outcome) {
            is GoogleDriveAuth.Outcome.Granted -> {
                _connecting.value = false
                sync.enable(outcome.token)
            }
            is GoogleDriveAuth.Outcome.NeedsUser -> _consent.value = outcome.intent
            is GoogleDriveAuth.Outcome.Failed -> {
                _connecting.value = false
                _connectError.value = outcome.message
            }
        }
    }
}
