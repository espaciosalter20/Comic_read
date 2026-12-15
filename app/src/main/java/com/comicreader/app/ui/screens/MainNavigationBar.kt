package com.comicreader.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.comicreader.app.ui.theme.ComicVerse

/** Pestañas principales de la app. */
enum class MainTab(val route: String, val label: String, val icon: ImageVector) {
    LIBRARY("library", "Biblioteca", Icons.AutoMirrored.Filled.LibraryBooks),
    EXPLORE("explore", "Explorar", Icons.Default.Explore),
    SETTINGS("settings", "Ajustes", Icons.Default.Settings);

    companion object {
        fun fromRoute(route: String?): MainTab? = entries.firstOrNull { it.route == route }
    }
}

/**
 * Barra inferior Biblioteca / Buscar / Explorar / Ajustes. «Buscar» no es una
 * pestaña: abre la píldora de búsqueda sobre la biblioteca.
 */
@Composable
fun MainNavigationBar(current: MainTab, onSelect: (MainTab) -> Unit, onSearch: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(ComicVerse.Fondo)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(color = Color(0xFF221A2E))
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavItem(MainTab.LIBRARY.label, MainTab.LIBRARY.icon, current == MainTab.LIBRARY) { onSelect(MainTab.LIBRARY) }
            NavItem("Buscar", Icons.Default.Search, selected = false, role = Role.Button, onClick = onSearch)
            NavItem(MainTab.EXPLORE.label, MainTab.EXPLORE.icon, current == MainTab.EXPLORE) { onSelect(MainTab.EXPLORE) }
            NavItem(MainTab.SETTINGS.label, MainTab.SETTINGS.icon, current == MainTab.SETTINGS) { onSelect(MainTab.SETTINGS) }
        }
    }
}

@Composable
private fun NavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    role: Role = Role.Tab,
    onClick: () -> Unit
) {
    val color = if (selected) ComicVerse.Fucsia else ComicVerse.TextoSecundario
    Column(
        Modifier
            .widthIn(min = 72.dp)
            .fillMaxHeight()
            .clickable(role = role, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = color
        )
    }
}
