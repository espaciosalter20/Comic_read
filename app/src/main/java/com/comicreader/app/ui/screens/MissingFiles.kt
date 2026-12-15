package com.comicreader.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.comicreader.app.data.models.Comic
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.viewmodels.ComicReaderViewModel
import java.io.File

/**
 * Velo y etiqueta sobre la portada de un título cuyo archivo no está en su
 * sitio. Va dentro del Box de la portada.
 */
@Composable
fun BoxScope.MissingOverlay(comic: Comic, compact: Boolean = false) {
    if (!comic.isMissing) return
    Box(
        Modifier
            .matchParentSize()
            .background(ComicVerse.Fondo.copy(alpha = 0.6f))
    )
    Row(
        modifier = Modifier
            .align(if (compact) Alignment.Center else Alignment.TopStart)
            .padding(6.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xE6000000))
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            Icons.Default.LinkOff,
            contentDescription = "Archivo no encontrado",
            tint = ComicVerse.Fucsia,
            modifier = Modifier.size(14.dp)
        )
        if (!compact) {
            Text("No encontrado", style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}

/**
 * Diálogo y selector para el título que se intentó abrir sin que su archivo
 * esté en su sitio. Va en cada pantalla desde la que se abren títulos.
 */
@Composable
fun MissingComicPrompt(viewModel: ComicReaderViewModel) {
    val missingComic by viewModel.missingComic.collectAsState()
    val withFileAccess = rememberAllFilesAccess()
    var relinkTarget by remember { mutableStateOf<Comic?>(null) }
    val relinkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val target = relinkTarget
        relinkTarget = null
        if (uri != null && target != null) viewModel.relinkMissing(target, uri) else viewModel.dismissMissing()
    }
    val comic = missingComic ?: return
    if (relinkTarget != null) return
    MissingFileDialog(
        comic = comic,
        onSearch = { withFileAccess { granted -> if (granted) viewModel.relocateMissing() else viewModel.dismissMissing() } },
        onPick = {
            relinkTarget = comic
            withFileAccess { relinkLauncher.launch(SUPPORTED_MIME_TYPES) }
        },
        onRemove = {
            viewModel.dismissMissing()
            viewModel.removeComic(comic)
        },
        onDismiss = viewModel::dismissMissing
    )
}

/**
 * Se muestra al abrir un título cuyo archivo ya no está donde se guardó: se
 * puede buscar en el teléfono, elegirlo a mano o quitarlo. El progreso, la
 * portada y los datos se conservan al encontrarlo.
 */
@Composable
fun MissingFileDialog(
    comic: Comic,
    onSearch: () -> Unit,
    onPick: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val file = File(comic.filePath)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.LinkOff, contentDescription = null, tint = ComicVerse.Fucsia) },
        title = { Text("No encuentro este archivo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "«${file.name}» ya no está en ${file.parent ?: "su carpeta"}. " +
                        "Puede que lo hayas movido o renombrado, o que la tarjeta SD no esté puesta."
                )
                Text(
                    "Al encontrarlo se conservan tu progreso, la portada y los datos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicVerse.TextoSecundario
                )
                Column(Modifier.fillMaxWidth()) {
                    DialogAction(Icons.Default.ManageSearch, "Buscar en el teléfono", onSearch)
                    DialogAction(Icons.Default.FolderOpen, "Elegir el archivo…", onPick)
                    DialogAction(Icons.Default.Delete, "Quitar de la biblioteca", onRemove)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun DialogAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(
            label,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .padding(start = 10.dp)
                .weight(1f)
        )
    }
}
