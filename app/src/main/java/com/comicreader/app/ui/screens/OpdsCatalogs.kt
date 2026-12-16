package com.comicreader.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.comicreader.app.data.remote.OpdsServer
import com.comicreader.app.ui.theme.BevelButtonShape
import com.comicreader.app.ui.theme.BevelOutlinedButton
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.bevel
import com.comicreader.app.ui.viewmodels.OpdsViewModel
import com.comicreader.app.ui.viewmodels.ServerFormState

/** Sección «Catálogos» de Explorar: servidores OPDS guardados y botón para añadir. */
@Composable
fun CatalogsSection(
    viewModel: OpdsViewModel,
    onOpen: (OpdsServer) -> Unit,
    /** false en el asistente inicial, que pone su propio título. */
    showHeader: Boolean = true,
    horizontalPadding: Dp = 20.dp
) {
    val servers by viewModel.servers.collectAsState()
    val form by viewModel.form.collectAsState()

    Column(Modifier.padding(top = if (showHeader) 22.dp else 0.dp)) {
        if (showHeader) {
            Text(
                "Catálogos",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = horizontalPadding)
            )
        }
        if (servers.isEmpty() && showHeader) {
            Text(
                "Conecta tu servidor Komga, Kavita, Calibre-Web u otro catálogo OPDS para explorarlo y descargar a tu biblioteca.",
                style = MaterialTheme.typography.bodySmall,
                color = ComicVerse.TextoSecundario,
                modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 8.dp)
            )
        }
        Column(
            Modifier.padding(horizontal = horizontalPadding, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            servers.forEach { server ->
                ServerCard(server, onClick = { onOpen(server) }, onEdit = { viewModel.startEditing(server) })
            }
            BevelOutlinedButton(onClick = viewModel::startAdding, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Text("Añadir catálogo")
            }
        }
    }

    form?.let { state ->
        ServerDialog(
            state = state,
            onSave = viewModel::saveServer,
            onDelete = { state.editing?.let(viewModel::removeServer) },
            onDismiss = viewModel::dismissForm
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ServerCard(server: OpdsServer, onClick: () -> Unit, onEdit: () -> Unit) {
    val shape = bevel(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ComicVerse.Tarjeta)
            .border(1.dp, ComicVerse.Borde, shape)
            .combinedClickable(onClick = onClick, onLongClick = onEdit)
            .padding(start = 18.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Cloud, contentDescription = null, tint = ComicVerse.Fucsia, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(server.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (server.hasCredentials) {
                    Icon(Icons.Default.Lock, contentDescription = "Con usuario", tint = ComicVerse.TextoSecundario, modifier = Modifier.size(12.dp))
                }
                Text(
                    hostOf(server.url),
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicVerse.TextoSecundario,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = onEdit) {
            Icon(Icons.Default.Edit, contentDescription = "Editar catálogo", tint = ComicVerse.TextoSecundario)
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = ComicVerse.TextoSecundario)
    }
}

private fun hostOf(url: String): String =
    runCatching { java.net.URI(url).let { u -> u.host + if (u.port > 0) ":${u.port}" else "" } }.getOrNull()
        ?.takeIf { !it.startsWith("null") } ?: url

/** Añadir o editar un catálogo. Al guardar se comprueba que responde. */
@Composable
private fun ServerDialog(
    state: ServerFormState,
    onSave: (name: String, url: String, user: String, pass: String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val editing = state.editing
    var name by rememberSaveable { mutableStateOf(editing?.name.orEmpty()) }
    var url by rememberSaveable { mutableStateOf(editing?.url.orEmpty()) }
    var user by rememberSaveable { mutableStateOf(editing?.username.orEmpty()) }
    var pass by remember { mutableStateOf(editing?.password.orEmpty()) }
    var showPass by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmDelete && editing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Quitar «${editing.name}»?") },
            text = { Text("Se borra la dirección y la contraseña de este teléfono. Lo que ya descargaste sigue en tu biblioteca.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Quitar") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } }
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (!state.checking) onDismiss() },
        title = { Text(if (editing == null) "Añadir catálogo" else "Editar catálogo") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Dirección") },
                    placeholder = { Text("http://192.168.1.10:25600") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Komga: http://IP:25600 · Calibre-Web: http://IP:8083 · " +
                        "Kavita: la URL OPDS de tu perfil. Si solo pones el servidor, se prueban las rutas habituales.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicVerse.TextoSecundario
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = user,
                    onValueChange = { user = it },
                    label = { Text("Usuario (si lo pide)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("Contraseña") },
                    singleLine = true,
                    enabled = user.isNotBlank(),
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(
                                if (showPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPass) "Ocultar" else "Mostrar"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Todo se guarda cifrado en este teléfono y solo se envía a ese servidor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicVerse.TextoSecundario
                )
                state.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                shape = BevelButtonShape,
                enabled = !state.checking && url.isNotBlank(),
                onClick = { onSave(name, url, user, pass) }
            ) {
                if (state.checking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text("Guardar")
            }
        },
        dismissButton = {
            Row {
                if (editing != null) {
                    TextButton(onClick = { confirmDelete = true }, enabled = !state.checking) { Text("Quitar") }
                }
                TextButton(onClick = onDismiss, enabled = !state.checking) { Text("Cancelar") }
            }
        }
    )
}
