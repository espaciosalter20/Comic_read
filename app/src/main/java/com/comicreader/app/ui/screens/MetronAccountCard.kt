package com.comicreader.app.ui.screens

import com.comicreader.app.ui.theme.BevelButtonShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.comicreader.app.ui.viewmodels.ConnectResult

/** Formulario de cuenta de Metron, compartido por el primer arranque y Ajustes. */
@Composable
fun MetronAccountForm(
    connectedUser: String?,
    connect: ConnectResult,
    onConnect: (String, String) -> Unit,
    onDisconnect: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    if (connectedUser != null) {
        Text("Conectado como $connectedUser", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(shape = BevelButtonShape, onClick = onDisconnect) { Text("Desconectar") }
        return
    }
    var user by rememberSaveable { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    OutlinedTextField(
        value = user,
        onValueChange = { user = it },
        label = { Text("Usuario de Metron") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = pass,
        onValueChange = { pass = it },
        label = { Text("Contraseña") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth()
    )
    Text(
        "Se guarda cifrada en este teléfono y solo se envía a metron.cloud.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
    )
    if (connect is ConnectResult.Failed) {
        Text(connect.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(shape = BevelButtonShape, onClick = { onConnect(user, pass) }, enabled = connect !is ConnectResult.Checking) {
            if (connect is ConnectResult.Checking) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text("Conectar")
            }
        }
        TextButton(onClick = { uriHandler.openUri("https://metron.cloud/accounts/signup/") }) {
            Text("Crear cuenta gratis")
        }
    }
}
