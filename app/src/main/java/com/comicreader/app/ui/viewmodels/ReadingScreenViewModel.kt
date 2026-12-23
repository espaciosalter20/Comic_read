package com.comicreader.app.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comicreader.app.data.preferences.AppPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Ajustes de la pantalla mientras se lee. */
@HiltViewModel
class ReadingScreenViewModel @Inject constructor(
    private val preferences: AppPreferences
) : ViewModel() {

    val keepScreenOn: StateFlow<Boolean> = preferences.keepScreenOn
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val sleepWhenIdle: StateFlow<Boolean> = preferences.sleepWhenIdle
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { preferences.setKeepScreenOn(enabled) }
    }

    fun setSleepWhenIdle(enabled: Boolean) {
        viewModelScope.launch { preferences.setSleepWhenIdle(enabled) }
    }
}
