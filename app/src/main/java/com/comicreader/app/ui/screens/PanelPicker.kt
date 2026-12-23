package com.comicreader.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.comicreader.app.core.panels.PanelAlbum
import com.comicreader.app.core.reader.PanelCamera
import com.comicreader.app.data.models.ComicPage
import com.comicreader.app.data.models.Panel
import com.comicreader.app.data.panels.FavoritePanel
import com.comicreader.app.ui.theme.BevelOutlinedButton
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.PrimaryButton
import com.comicreader.app.ui.viewmodels.FavoritePanelsViewModel

/** Rectángulo de una viñeta en píxeles de su página. */
internal fun Panel.box() = PanelCamera.Box(bounds.left, bounds.top, bounds.right, bounds.bottom)

/** Muestra los avisos del álbum (guardada, quitada, fondo cambiado). */
@Composable
internal fun PanelMessages(viewModel: FavoritePanelsViewModel) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
}

/**
 * Elegir qué viñeta guardar cuando se lee la página entera: se ve la página con
 * sus viñetas marcadas y al tocar una se guarda (o se quita, si ya estaba).
 */
@Composable
internal fun PanelPickerDialog(
    page: ComicPage,
    /** true mientras se buscan las viñetas de esta página. */
    detecting: Boolean,
    saved: List<FavoritePanel>,
    onToggle: (panelIndex: Int, box: PanelCamera.Box) -> Unit,
    onDismiss: () -> Unit
) {
    val fullPage = PanelCamera.fullPage(page.width.toFloat(), page.height.toFloat())
    // Una sola «viñeta» que ocupa la página: para eso está el botón de página entera
    val boxes = page.panels.map { it.box() }.takeUnless { it.size == 1 }.orEmpty()
    val currentBoxes by rememberUpdatedState(boxes)
    val currentToggle by rememberUpdatedState(onToggle)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxSize()
                .background(ComicVerse.Fondo)
                .safeDrawingPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Guardar viñeta", style = MaterialTheme.typography.headlineSmall, color = ComicVerse.Texto)
            Text(
                when {
                    detecting -> "Buscando las viñetas de esta página…"
                    boxes.isEmpty() -> "No encontré viñetas separadas en esta página. Puedes guardarla entera."
                    else -> "Toca las viñetas que quieras en tu álbum. Toca otra vez para quitarlas."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = ComicVerse.TextoSecundario
            )
            AsyncImage(
                model = page.imagePath,
                contentDescription = "Página con sus viñetas marcadas",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(page.imagePath) {
                        detectTapGestures { tap ->
                            val fit = PanelCamera.fit(
                                page.width.toFloat(), page.height.toFloat(),
                                size.width.toFloat(), size.height.toFloat()
                            )
                            val index = PanelAlbum.panelAt(
                                currentBoxes,
                                (tap.x - fit.left) / fit.scale,
                                (tap.y - fit.top) / fit.scale
                            )
                            if (index >= 0) currentToggle(index, currentBoxes[index])
                        }
                    }
                    .drawWithContent {
                        drawContent()
                        val fit = PanelCamera.fit(page.width.toFloat(), page.height.toFloat(), size.width, size.height)
                        boxes.forEach { box ->
                            val isSaved = saved.any { PanelAlbum.samePanel(it.box, box) }
                            val topLeft = Offset(fit.left + box.left * fit.scale, fit.top + box.top * fit.scale)
                            val area = Size(box.width * fit.scale, box.height * fit.scale)
                            if (isSaved) drawRect(ComicVerse.Fucsia.copy(alpha = 0.35f), topLeft, area)
                            drawRect(
                                if (isSaved) ComicVerse.Fucsia else ComicVerse.Morado,
                                topLeft,
                                area,
                                style = Stroke((if (isSaved) 4.dp else 2.dp).toPx())
                            )
                        }
                    }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val pageSaved = saved.any { PanelAlbum.samePanel(it.box, fullPage) }
                BevelOutlinedButton(
                    onClick = { onToggle(0, fullPage) },
                    enabled = page.width > 0 && page.height > 0,
                    modifier = Modifier.weight(1f)
                ) { Text(if (pageSaved) "Quitar página" else "Página entera", maxLines = 1) }
                PrimaryButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Listo") }
            }
        }
    }
}
