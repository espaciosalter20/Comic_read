package com.comicreader.app.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.saveable.rememberSaveable
import com.comicreader.app.data.repository.StorageAccess
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.models.ComicFormat
import com.comicreader.app.data.repository.ImportProgress
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.GradientProgressBar
import com.comicreader.app.ui.theme.PrimaryButton
import java.io.File
import java.util.Locale

/** Filtro por tipo de archivo al seleccionar títulos para quitarlos. */
enum class FormatFilter(val label: String) {
    ALL("Todos"),
    PDF("PDF"),
    EPUB("EPUB"),
    COMICS("Cómics");

    fun matches(c: Comic): Boolean = when (this) {
        ALL -> true
        PDF -> c.format == ComicFormat.PDF
        EPUB -> c.format == ComicFormat.EPUB
        COMICS -> c.format != ComicFormat.PDF && c.format != ComicFormat.EPUB
    }
}

/**
 * Cabecera del modo selección: cuántos hay marcados, marcar todos y quitar.
 */
@Composable
fun SelectionHeader(
    selectedCount: Int,
    visibleCount: Int,
    allVisibleSelected: Boolean,
    formatFilter: FormatFilter,
    onFormatFilter: (FormatFilter) -> Unit,
    onToggleAll: () -> Unit,
    onRemove: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(ComicVerse.Fondo)
            .statusBarsPadding()
            .padding(start = 4.dp, end = 8.dp, top = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Salir de la selección")
            }
            Column(Modifier.weight(1f)) {
                Text(
                    when (selectedCount) {
                        0 -> "Selecciona títulos"
                        1 -> "1 seleccionado"
                        else -> "$selectedCount seleccionados"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Quitar no borra los archivos originales",
                    style = MaterialTheme.typography.labelMedium,
                    color = ComicVerse.TextoSecundario
                )
            }
            IconButton(onClick = onToggleAll, enabled = visibleCount > 0) {
                Icon(
                    if (allVisibleSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                    contentDescription = if (allVisibleSelected) "Desmarcar todos" else "Marcar todos"
                )
            }
            IconButton(onClick = onRemove, enabled = selectedCount > 0) {
                Icon(
                    Icons.Default.RemoveCircleOutline,
                    contentDescription = "Quitar de la biblioteca",
                    tint = if (selectedCount > 0) ComicVerse.Fucsia else ComicVerse.TextoSecundario
                )
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, top = 8.dp, bottom = 4.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FormatFilter.entries.forEach { f ->
                val selected = f == formatFilter
                FilterChip(
                    selected = selected,
                    onClick = { onFormatFilter(f) },
                    label = { Text(f.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.Transparent,
                        labelColor = ComicVerse.TextoSecundario,
                        selectedContainerColor = ComicVerse.ChipActivo,
                        selectedLabelColor = ComicVerse.Fucsia
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = ComicVerse.Borde,
                        selectedBorderColor = ComicVerse.Fucsia,
                        borderWidth = 1.5.dp,
                        selectedBorderWidth = 1.5.dp
                    )
                )
            }
        }
    }
}

/**
 * Lista con casillas para marcar títulos. Muestra el nombre del archivo y su
 * tamaño, que ayudan a reconocer los PDF que no son libros.
 */
@Composable
fun SelectionList(
    comics: List<Comic>,
    selected: Set<Long>,
    onToggle: (Comic) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(vertical = 8.dp)) {
        items(comics, key = { it.id }) { comic ->
            val checked = comic.id in selected
            val file = remember(comic.filePath) { File(comic.filePath) }
            ListItem(
                modifier = Modifier.clickable { onToggle(comic) },
                colors = ListItemDefaults.colors(
                    containerColor = if (checked) ComicVerse.ChipActivo else ComicVerse.Fondo
                ),
                leadingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { onToggle(comic) },
                            colors = CheckboxDefaults.colors(checkedColor = ComicVerse.Fucsia)
                        )
                        Box(
                            Modifier
                                .width(36.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(3.dp))
                                .background(ComicVerse.Tarjeta),
                            contentAlignment = Alignment.Center
                        ) {
                            if (comic.coverPath != null) {
                                AsyncImage(
                                    model = comic.coverPath,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    if (comic.format == ComicFormat.PDF) Icons.Default.PictureAsPdf else Icons.Default.Book,
                                    contentDescription = null,
                                    tint = ComicVerse.TextoSecundario,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                },
                headlineContent = { Text(comic.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                supportingContent = {
                    Text(
                        "${comic.format.name} · ${formatBytes(file.length())} · " +
                            if (file.parentFile?.name == "library") "${file.name} (copia en la app)"
                            else "${file.parentFile?.name}/${file.name}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ComicVerse.TextoSecundario,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }
}

/** Confirmación antes de quitar títulos. */
@Composable
fun RemoveTitlesDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count == 1) "¿Quitar 1 título?" else "¿Quitar $count títulos?") },
        text = {
            Text(
                "Se quitan de la biblioteca junto con su progreso. Los archivos originales " +
                    "no se borran, y no volverán a agregarse al importar su carpeta otra vez."
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Quitar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

/**
 * Pide «acceso a todos los archivos» (Ajustes en Android 11+; el permiso de
 * lectura normal antes), con una explicación previa. Con él, la biblioteca lee
 * cada archivo desde su carpeta, sin copiarlo.
 *
 * Devuelve una función: se le pasa qué hacer después, con true si hay acceso.
 * Si el usuario dice que no, no se vuelve a preguntar en esta sesión.
 */
@Composable
fun rememberAllFilesAccess(): ((Boolean) -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var showRationale by remember { mutableStateOf(false) }
    var declined by rememberSaveable { mutableStateOf(false) }
    val hasAccess = { StorageAccess.hasAllFilesAccess(context) }
    val finish = { granted: Boolean ->
        if (!granted) declined = true
        pending?.invoke(granted)
        pending = null
    }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        finish(hasAccess())
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        finish(granted)
    }
    if (showRationale) {
        AlertDialog(
            onDismissRequest = { showRationale = false; finish(false) },
            title = { Text("Leer tus archivos sin copiarlos") },
            text = {
                Text(
                    "Para leer cada cómic desde su carpeta, sin guardar una copia en la app, " +
                        "activa «Permitir acceso para gestionar todos los archivos» para ComicVerse. " +
                        "También permite importar Descargas completa. Solo se leen cómics y libros; " +
                        "nada se borra ni se modifica."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showRationale = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        runCatching { settingsLauncher.launch(intent) }.onFailure {
                            settingsLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                        }
                    }
                }) { Text("Ir a Ajustes") }
            },
            dismissButton = { TextButton(onClick = { showRationale = false; finish(false) }) { Text("Ahora no") } }
        )
    }
    return { onResult ->
        when {
            hasAccess() -> onResult(true)
            declined -> onResult(false)
            else -> {
                pending = onResult
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) showRationale = true
                else permissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
    }
}

/** Barra de avance de una importación de carpeta o de varios archivos. */
@Composable
fun ImportProgressBar(progress: ImportProgress, onCancel: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(ComicVerse.Fondo)
            .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    progress.label ?: if (progress.scanning) "Buscando cómics y libros…"
                    else "Importando ${progress.done + 1} de ${progress.total}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                progress.current?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = ComicVerse.TextoSecundario,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            TextButton(onClick = onCancel) { Text("Cancelar", color = ComicVerse.Fucsia) }
        }
        if (progress.scanning || progress.total == 0) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = ComicVerse.Fucsia,
                trackColor = ComicVerse.Pista
            )
        } else {
            GradientProgressBar(progress.done.toFloat() / progress.total, height = 3.dp)
        }
    }
}

/** Menú del botón «+»: un archivo o varios, o una carpeta entera. */
@Composable
fun AddMenu(onAddFiles: () -> Unit, onAddFolder: () -> Unit, onAddDownloads: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.Add, contentDescription = "Agregar a la biblioteca")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Agregar archivos") },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = null) },
                onClick = { expanded = false; onAddFiles() }
            )
            DropdownMenuItem(
                text = { Text("Agregar carpeta") },
                leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                onClick = { expanded = false; onAddFolder() }
            )
            DropdownMenuItem(
                text = { Text("Agregar Descargas") },
                leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                onClick = { expanded = false; onAddDownloads() }
            )
        }
    }
}

/** Botones de la biblioteca vacía. */
@Composable
fun EmptyLibraryActions(onAddFiles: () -> Unit, onAddFolder: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PrimaryButton(onClick = onAddFiles) {
            Icon(Icons.Default.FolderOpen, contentDescription = null)
            Text("Abrir archivos")
        }
        TextButton(onClick = onAddFolder) {
            Icon(Icons.Default.CreateNewFolder, contentDescription = null, tint = ComicVerse.Fucsia)
            Spacer(Modifier.width(8.dp))
            Text("Agregar una carpeta completa", color = ComicVerse.Fucsia)
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.getDefault(), "%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1L shl 20).toDouble())
    else -> String.format(Locale.getDefault(), "%d KB", bytes / 1024)
}
