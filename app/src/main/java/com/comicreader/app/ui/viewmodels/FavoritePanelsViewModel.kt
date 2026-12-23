package com.comicreader.app.ui.viewmodels

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comicreader.app.core.reader.PanelCamera
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.models.ComicPage
import com.comicreader.app.data.panels.FavoritePanel
import com.comicreader.app.data.panels.FavoritePanelRepository
import com.comicreader.app.data.panels.WallpaperTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Álbum de viñetas favoritas: guardar desde el lector, quitar y usar de fondo. */
@HiltViewModel
class FavoritePanelsViewModel @Inject constructor(
    private val repository: FavoritePanelRepository
) : ViewModel() {

    /** null mientras se leen por primera vez. */
    val panels: StateFlow<List<FavoritePanel>?> = repository.panels
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _messages = MutableSharedFlow<String>()
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun toggle(comic: Comic, page: ComicPage, pageIndex: Int, panelIndex: Int, box: PanelCamera.Box) {
        viewModelScope.launch {
            repository.toggle(comic, page, pageIndex, panelIndex, box)
                .onSuccess { saved -> _messages.emit(if (saved) "Viñeta guardada en tu álbum" else "Viñeta quitada del álbum") }
                .onFailure { _messages.emit("No se pudo guardar la viñeta") }
        }
    }

    fun remove(panel: FavoritePanel) {
        viewModelScope.launch { repository.remove(panel) }
    }

    suspend fun wallpaperPreview(panel: FavoritePanel, fill: Boolean, glow: Int): Bitmap? =
        repository.renderWallpaper(panel, fill, glow)

    fun setWallpaper(panel: FavoritePanel, fill: Boolean, glow: Int, target: WallpaperTarget) {
        viewModelScope.launch {
            repository.setWallpaper(panel, fill, glow, target)
                .onSuccess { _messages.emit("Fondo de pantalla cambiado") }
                .onFailure { _messages.emit(it.message ?: "No se pudo cambiar el fondo de pantalla") }
        }
    }
}
