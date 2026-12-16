package com.comicreader.app.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.comicreader.app.core.library.FolderLabel
import com.comicreader.app.data.preferences.LibraryLayout
import com.comicreader.app.data.preferences.LibrarySection
import com.comicreader.app.data.repository.StorageAccess
import com.comicreader.app.ui.theme.BevelOutlinedButton
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.GradientProgressBar
import com.comicreader.app.ui.theme.PrimaryButton
import com.comicreader.app.ui.theme.bevel
import com.comicreader.app.ui.viewmodels.ComicReaderViewModel
import com.comicreader.app.ui.viewmodels.MetadataViewModel
import com.comicreader.app.ui.viewmodels.OpdsViewModel
import com.comicreader.app.ui.viewmodels.SyncViewModel

/** Pasos del asistente, en orden. Los del medio son todos opcionales. */
private enum class SetupStep(val title: String) {
    WELCOME("Bienvenida"),
    LIBRARY("Tu biblioteca"),
    METADATA("Datos de tus cómics"),
    CATALOGS("Catálogos"),
    SYNC("Sincronización"),
    READING("Cómo lees"),
    DONE("Listo")
}

/**
 * Asistente de configuración: se abre en el primer arranque y se puede volver
 * a abrir desde Ajustes. Reúne en un recorrido todo lo configurable: carpetas
 * de la biblioteca y acceso a archivos, metadatos en línea (Metron, GCD,
 * AniList, Google Books), catálogos OPDS, sincronización con Google Drive y
 * preferencias de lectura. Cada ajuste se guarda en cuanto se toca.
 */
@Composable
fun SetupWizardScreen(
    viewModel: ComicReaderViewModel,
    metadataViewModel: MetadataViewModel,
    /** true si se abrió desde Ajustes (ya no es el primer arranque). */
    rerun: Boolean,
    onDone: () -> Unit,
    opdsViewModel: OpdsViewModel = hiltViewModel(),
    syncViewModel: SyncViewModel = hiltViewModel()
) {
    val steps = SetupStep.entries
    var index by rememberSaveable { mutableIntStateOf(0) }
    val step = steps[index]
    // Lo añadido en este recorrido, para enseñarlo en la lista y en el resumen
    var added by rememberSaveable { mutableStateOf(listOf<String>()) }

    val finish = {
        metadataViewModel.finishOnboarding()
        metadataViewModel.resetConnectState()
        opdsViewModel.dismissForm()
        onDone()
    }
    BackHandler(enabled = index > 0) { index-- }

    Scaffold(
        containerColor = ComicVerse.Fondo,
        topBar = {
            WizardTopBar(
                index = index,
                count = steps.size,
                showSkip = step != SetupStep.DONE,
                rerun = rerun,
                onSkip = finish
            )
        },
        bottomBar = {
            WizardBottomBar(
                step = step,
                onBack = { if (index > 0) index-- },
                onNext = { if (step == SetupStep.DONE) finish() else index++ }
            )
        }
    ) { padding ->
        AnimatedContent(
            targetState = index,
            transitionSpec = {
                val forward = targetState > initialState
                (slideInHorizontally(tween(260)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(200)) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(160)))
            },
            modifier = Modifier.padding(padding).fillMaxSize(),
            label = "paso del asistente"
        ) { i ->
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
            ) {
                when (steps[i]) {
                    SetupStep.WELCOME -> WelcomeStep(rerun)
                    SetupStep.LIBRARY -> LibraryStep(viewModel, added, onAdded = { added = added + it })
                    SetupStep.METADATA -> MetadataStep(metadataViewModel)
                    SetupStep.CATALOGS -> CatalogsStep(opdsViewModel)
                    SetupStep.SYNC -> SyncStep(syncViewModel)
                    SetupStep.READING -> ReadingStep(viewModel)
                    SetupStep.DONE -> DoneStep(viewModel, metadataViewModel, opdsViewModel, syncViewModel)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

// ---- Marco: barra superior e inferior ----

@Composable
private fun WizardTopBar(index: Int, count: Int, showSkip: Boolean, rerun: Boolean, onSkip: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 24.dp, end = 8.dp, top = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                // La bienvenida y el final no cuentan como pasos
                when (index) {
                    0 -> "Configuración"
                    count - 1 -> "Todo listo"
                    else -> "Paso $index de ${count - 2}"
                },
                style = MaterialTheme.typography.labelLarge,
                color = ComicVerse.TextoSecundario,
                modifier = Modifier.weight(1f)
            )
            if (showSkip) {
                TextButton(onClick = onSkip) {
                    Text(if (rerun) "Cerrar" else "Saltar todo", color = ComicVerse.TextoSecundario)
                }
            } else {
                Spacer(Modifier.height(48.dp))
            }
        }
        GradientProgressBar(
            fraction = index.toFloat() / (count - 1),
            modifier = Modifier.padding(end = 16.dp, top = 2.dp),
            height = 3.dp
        )
    }
}

@Composable
private fun WizardBottomBar(step: SetupStep, onBack: () -> Unit, onNext: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (step != SetupStep.WELCOME && step != SetupStep.DONE) {
            BevelOutlinedButton(onClick = onBack) { Text("Atrás") }
        }
        Spacer(Modifier.weight(1f))
        PrimaryButton(onClick = onNext) {
            Text(
                when (step) {
                    SetupStep.WELCOME -> "Empezar"
                    SetupStep.DONE -> "Ir a mi biblioteca"
                    else -> "Siguiente"
                }
            )
            if (step != SetupStep.DONE) Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

// ---- Piezas comunes ----

@Composable
private fun StepTitle(title: String, intro: String) {
    Text(title, style = MaterialTheme.typography.headlineMedium, color = ComicVerse.Texto)
    Spacer(Modifier.height(8.dp))
    Text(intro, style = MaterialTheme.typography.bodyMedium, color = ComicVerse.TextoSecundario)
    Spacer(Modifier.height(20.dp))
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = ComicVerse.Fucsia,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp)
    )
}

/** Tarjeta oscura biselada, como las del resto de la app. */
@Composable
private fun InfoCard(
    icon: ImageVector,
    title: String,
    body: String?,
    tint: Color = ComicVerse.Fucsia,
    trailing: (@Composable () -> Unit)? = null
) {
    val shape = bevel(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ComicVerse.Tarjeta)
            .border(1.dp, ComicVerse.Borde, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = ComicVerse.Texto)
            body?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = ComicVerse.TextoSecundario) }
        }
        trailing?.invoke()
    }
}

@Composable
private fun SwitchRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = ComicVerse.Texto)
            Text(body, style = MaterialTheme.typography.bodySmall, color = ComicVerse.TextoSecundario)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ---- Pasos ----

@Composable
private fun WelcomeStep(rerun: Boolean) {
    Spacer(Modifier.height(16.dp))
    Text(
        if (rerun) "Ajustemos ComicVerse" else "¡Bienvenido a ComicVerse!",
        style = MaterialTheme.typography.headlineLarge,
        color = ComicVerse.Texto
    )
    Spacer(Modifier.height(12.dp))
    Text(
        "En un par de minutos dejamos todo a tu gusto. Cada paso es opcional: puedes saltarlo y cambiarlo cuando quieras en Ajustes.",
        style = MaterialTheme.typography.bodyLarge,
        color = ComicVerse.TextoSecundario
    )
    Spacer(Modifier.height(28.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        InfoCard(Icons.Default.FolderOpen, "Tu biblioteca", "Las carpetas donde guardas tus cómics y libros.")
        InfoCard(Icons.Default.AutoAwesome, "Datos de tus cómics", "Portadas, autores y sinopsis desde bases de datos de cómics.")
        InfoCard(Icons.Default.Cloud, "Catálogos", "Tu servidor Komga, Kavita o Calibre-Web.")
        InfoCard(Icons.Default.Sync, "Sincronización", "Seguir leyendo donde te quedaste en otro dispositivo.")
        InfoCard(Icons.Default.AutoStories, "Cómo lees", "Vista de la biblioteca y efectos del lector.")
    }
}

@Composable
private fun LibraryStep(viewModel: ComicReaderViewModel, added: List<String>, onAdded: (String) -> Unit) {
    val context = LocalContext.current
    val libraryState by viewModel.libraryState.collectAsState()
    val progress by viewModel.importProgress.collectAsState()
    var hasAccess by remember { mutableStateOf(StorageAccess.hasAllFilesAccess(context)) }

    // Permiso: aquí se pide directamente, la tarjeta ya explica para qué es
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        hasAccess = StorageAccess.hasAllFilesAccess(context)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasAccess = granted || StorageAccess.hasAllFilesAccess(context)
    }
    val requestAccess: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
            runCatching { settingsLauncher.launch(intent) }.onFailure {
                settingsLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            permissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            viewModel.importFolder(uri)
            onAdded(runCatching { FolderLabel.fromTreeDocumentId(DocumentsContract.getTreeDocumentId(uri)) }.getOrDefault("Carpeta"))
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importFilesQuietly(uris)
            onAdded(if (uris.size == 1) "1 archivo suelto" else "${uris.size} archivos sueltos")
        }
    }

    StepTitle(
        "Tu biblioteca",
        "Elige las carpetas donde tienes tus cómics (CBZ, CBR, ZIP, RAR) y libros (PDF, EPUB). Se buscan también en sus subcarpetas y las series se agrupan solas."
    )

    if (hasAccess) {
        InfoCard(
            Icons.Default.CheckCircle,
            "Acceso a tus archivos activado",
            "Cada título se lee desde su carpeta, sin copiarlo dentro de la app.",
            tint = Color(0xFF4ADE80)
        )
    } else {
        InfoCard(
            Icons.Default.Lock,
            "Leer sin copiar (recomendado)",
            "Con «acceso a todos los archivos» los cómics se leen desde su sitio y puedes importar Descargas completa. Solo se leen cómics y libros; nada se borra. Sin este permiso, se guarda una copia en la app.",
            trailing = { TextButton(onClick = requestAccess) { Text("Dar acceso", color = ComicVerse.Fucsia) } }
        )
    }

    SectionLabel("Añadir")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BevelOutlinedButton(onClick = { folderPicker.launch(null) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(20.dp))
            Text("Agregar una carpeta")
        }
        if (hasAccess) {
            BevelOutlinedButton(
                onClick = { viewModel.importDownloads(); onAdded("Descargas") },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                Text("Agregar Descargas")
            }
        }
        BevelOutlinedButton(onClick = { filePicker.launch(SUPPORTED_MIME_TYPES) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = null, modifier = Modifier.size(20.dp))
            Text("Agregar archivos sueltos")
        }
    }
    Text(
        "Puedes añadir varias carpetas: se importan una tras otra.",
        style = MaterialTheme.typography.bodySmall,
        color = ComicVerse.TextoSecundario,
        modifier = Modifier.padding(top = 8.dp)
    )

    AnimatedVisibility(progress != null) {
        progress?.let {
            Box(Modifier.padding(top = 16.dp).clip(bevel(10.dp))) {
                ImportProgressBar(it, onCancel = viewModel::cancelImport)
            }
        }
    }

    if (added.isNotEmpty()) {
        SectionLabel("Añadido")
        added.forEach { name ->
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Folder, contentDescription = null, tint = ComicVerse.Morado, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    val total = libraryState.comics.size
    if (total > 0) {
        Text(
            if (total == 1) "Tu biblioteca tiene 1 título." else "Tu biblioteca tiene $total títulos.",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = ComicVerse.Texto,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
}

@Composable
private fun MetadataStep(viewModel: MetadataViewModel) {
    val auto by viewModel.autoMetadata.collectAsState()
    val user by viewModel.metronUser.collectAsState()
    val connect by viewModel.connect.collectAsState()
    val googleKey by viewModel.googleBooksKey.collectAsState()
    var showGoogle by rememberSaveable { mutableStateOf(googleKey != null) }

    StepTitle(
        "Datos de tus cómics",
        "Cuando un archivo no trae su ficha (serie, número, autores, sinopsis), ComicVerse puede buscarla en bases de datos de cómics."
    )
    SwitchRow(
        "Buscar datos automáticamente",
        "En segundo plano, al añadir títulos sin ComicInfo.xml.",
        checked = auto,
        onChange = viewModel::setAutoMetadata
    )

    SectionLabel("Sin cuenta, ya listas")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        InfoCard(Icons.Default.Public, "Grand Comics Database", "Ediciones en español y de todo el mundo.")
        InfoCard(Icons.Default.ImportContacts, "AniList", "Manga y webtoon.")
        InfoCard(Icons.AutoMirrored.Filled.MenuBook, "Open Library y Google Books", "Libros EPUB y PDF.")
    }

    SectionLabel("Metron · cómic estadounidense (cuenta gratuita)")
    MetronAccountForm(
        connectedUser = user,
        connect = connect,
        onConnect = viewModel::connectMetron,
        onDisconnect = viewModel::disconnectMetron
    )

    Spacer(Modifier.height(12.dp))
    if (!showGoogle) {
        TextButton(onClick = { showGoogle = true }, contentPadding = PaddingValues(0.dp)) {
            Text("Tengo una clave de Google Books", color = ComicVerse.Fucsia)
        }
    } else {
        SectionLabel("Google Books (opcional)")
        Text(
            "Funciona sin clave; con una clave gratuita de Google Cloud la cuota diaria es solo tuya.",
            style = MaterialTheme.typography.bodySmall,
            color = ComicVerse.TextoSecundario,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        GoogleBooksKeyField(saved = googleKey, onSave = viewModel::saveGoogleBooksKey)
    }
}

@Composable
private fun CatalogsStep(viewModel: OpdsViewModel) {
    StepTitle(
        "Catálogos",
        "Si tienes tus cómics en un servidor (Komga, Kavita, Calibre-Web u otro catálogo OPDS), conéctalo para explorarlo en «Explorar» y descargar a tu biblioteca."
    )
    CatalogsSection(
        viewModel = viewModel,
        onOpen = viewModel::startEditing,
        showHeader = false,
        horizontalPadding = 0.dp
    )
    Text(
        "¿No tienes servidor? Salta este paso.",
        style = MaterialTheme.typography.bodySmall,
        color = ComicVerse.TextoSecundario
    )
}

@Composable
private fun SyncStep(viewModel: SyncViewModel) {
    StepTitle(
        "Sincronización",
        "Lleva tu progreso de lectura entre el teléfono, la tablet y otros dispositivos."
    )
    SyncSettingsSection(viewModel = viewModel, showHeader = false)
}

@Composable
private fun ReadingStep(viewModel: ComicReaderViewModel) {
    val libraryState by viewModel.libraryState.collectAsState()
    val colorScript by viewModel.colorScript.collectAsState()
    val spotlight by viewModel.panelSpotlight.collectAsState()

    StepTitle("Cómo lees", "Cómo se ve tu biblioteca y qué efectos usa el lector.")

    SectionLabel("Vista de la biblioteca")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            Triple(LibraryLayout.PILE, Icons.Default.Layers, "La pila" to "Una portada grande delante y las demás apiladas, por serie."),
            Triple(LibraryLayout.GRID, Icons.Default.GridView, "Cuadrícula" to "Todas las portadas a la vista."),
            Triple(LibraryLayout.LIST, Icons.AutoMirrored.Filled.ViewList, "Lista" to "Compacta, con título y progreso.")
        ).forEach { (layout, icon, text) ->
            val selected = libraryState.layout == layout ||
                (layout == LibraryLayout.GRID && libraryState.layout == LibraryLayout.MASONRY)
            ChoiceCard(icon, text.first, text.second, selected) { viewModel.setLibraryLayout(layout) }
        }
    }

    SectionLabel("Al abrir la biblioteca, mostrar")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LibrarySection.entries.forEach { section ->
            FilterChip(
                selected = libraryState.section == section,
                onClick = { viewModel.setLibrarySection(section) },
                label = { Text(section.label) },
                shape = bevel(8.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = ComicVerse.ChipActivo,
                    selectedLabelColor = ComicVerse.Fucsia
                )
            )
        }
    }

    SectionLabel("Lector")
    SwitchRow(
        "Color Script",
        "El fondo se ilumina con los colores de cada página.",
        checked = colorScript,
        onChange = viewModel::setColorScript
    )
    SwitchRow(
        "Resaltar la viñeta en lectura guiada",
        "Oscurece el resto de la página al leer viñeta a viñeta.",
        checked = spotlight,
        onChange = viewModel::setPanelSpotlight
    )
}

@Composable
private fun ChoiceCard(icon: ImageVector, title: String, body: String, selected: Boolean, onClick: () -> Unit) {
    val shape = bevel(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) ComicVerse.ChipActivo else ComicVerse.Tarjeta)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) ComicVerse.Fucsia else ComicVerse.Borde, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) ComicVerse.Fucsia else ComicVerse.TextoSecundario)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = ComicVerse.Texto)
            Text(body, style = MaterialTheme.typography.bodySmall, color = ComicVerse.TextoSecundario)
        }
        if (selected) Icon(Icons.Default.Check, contentDescription = "Elegida", tint = ComicVerse.Fucsia)
    }
}

@Composable
private fun DoneStep(
    viewModel: ComicReaderViewModel,
    metadataViewModel: MetadataViewModel,
    opdsViewModel: OpdsViewModel,
    syncViewModel: SyncViewModel
) {
    val libraryState by viewModel.libraryState.collectAsState()
    val progress by viewModel.importProgress.collectAsState()
    val auto by metadataViewModel.autoMetadata.collectAsState()
    val metron by metadataViewModel.metronUser.collectAsState()
    val servers by opdsViewModel.servers.collectAsState()
    val syncOn by syncViewModel.enabled.collectAsState()

    Spacer(Modifier.height(16.dp))
    Text("¡A leer!", style = MaterialTheme.typography.headlineLarge, color = ComicVerse.Texto)
    Spacer(Modifier.height(8.dp))
    Text(
        "Así quedó todo. Puedes cambiarlo cuando quieras en Ajustes, o volver a abrir este asistente desde allí.",
        style = MaterialTheme.typography.bodyMedium,
        color = ComicVerse.TextoSecundario
    )
    Spacer(Modifier.height(20.dp))

    val total = libraryState.comics.size
    val ok = Color(0xFF4ADE80)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        InfoCard(
            Icons.Default.FolderOpen,
            "Biblioteca",
            when {
                progress != null -> "Importando… seguirá en segundo plano."
                total == 0 -> "Aún vacía: añade títulos con «+» en la biblioteca."
                total == 1 -> "1 título"
                else -> "$total títulos"
            },
            tint = if (total > 0) ok else ComicVerse.TextoSecundario
        )
        InfoCard(
            Icons.Default.AutoAwesome,
            "Datos de tus cómics",
            buildString {
                append(if (auto) "Búsqueda automática activada" else "Búsqueda automática desactivada")
                append(" · ")
                append(metron?.let { "Metron: $it" } ?: "sin cuenta de Metron")
            },
            tint = if (auto) ok else ComicVerse.TextoSecundario
        )
        InfoCard(
            Icons.Default.Cloud,
            "Catálogos",
            when (servers.size) {
                0 -> "Ninguno"
                1 -> servers.first().name
                else -> "${servers.size} catálogos"
            },
            tint = if (servers.isNotEmpty()) ok else ComicVerse.TextoSecundario
        )
        InfoCard(
            Icons.Default.Sync,
            "Sincronización",
            if (syncOn == true) "Activada con Google Drive" else "Desactivada",
            tint = if (syncOn == true) ok else ComicVerse.TextoSecundario
        )
        InfoCard(
            Icons.Default.AutoStories,
            "Cómo lees",
            when (libraryState.layout) {
                LibraryLayout.PILE -> "Vista pila"
                LibraryLayout.GRID, LibraryLayout.MASONRY -> "Vista cuadrícula"
                LibraryLayout.LIST -> "Vista lista"
            } + " · se abre en ${libraryState.section.label}",
            tint = ok
        )
    }
}
