package com.comicreader.app.ui.screens

import com.comicreader.app.ui.theme.BevelButtonShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.comicreader.app.ui.viewmodels.ConnectResult
import com.comicreader.app.ui.viewmodels.MetadataViewModel

/**
 * Primer arranque: un único paso opcional para conectar Metron. Se puede
 * saltar; luego se configura en Ajustes. AniList (manga) no necesita cuenta.
 */
@Composable
fun OnboardingScreen(viewModel: MetadataViewModel, onDone: () -> Unit) {
    val user by viewModel.metronUser.collectAsState()
    val connect by viewModel.connect.collectAsState()

    fun finish() {
        viewModel.finishOnboarding()
        viewModel.resetConnectState()
        onDone()
    }

    Scaffold { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp)
        ) {
            Text("Bienvenido a ComicVerse", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            Text(
                "Cuando un archivo no trae sus datos (serie, número, autores, sinopsis), ComicVerse puede buscarlos en internet.",
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Manga y webtoon: AniList, sin cuenta.\nLibros EPUB y PDF: Open Library y Google Books, sin cuenta.\nCómic occidental: Metron, con una cuenta gratuita.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            Text("Conectar Metron (opcional)", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            MetronAccountForm(
                connectedUser = user,
                connect = connect,
                onConnect = viewModel::connectMetron,
                onDisconnect = viewModel::disconnectMetron
            )
            Spacer(Modifier.height(32.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (user == null) {
                    TextButton(onClick = { finish() }) { Text("Saltar") }
                    Spacer(Modifier.width(8.dp))
                }
                Button(shape = BevelButtonShape, onClick = { finish() }, enabled = user != null || connect !is ConnectResult.Checking) {
                    Text(if (user != null) "Empezar" else "Continuar sin Metron")
                }
            }
        }
    }
}
