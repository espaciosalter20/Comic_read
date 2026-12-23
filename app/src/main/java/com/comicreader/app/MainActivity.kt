package com.comicreader.app

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import android.net.Uri
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import com.comicreader.app.ui.ScreenAwake
import com.comicreader.app.ui.screens.ExploreScreen
import com.comicreader.app.ui.screens.OpdsBrowserScreen
import com.comicreader.app.ui.screens.MainNavigationBar
import com.comicreader.app.ui.screens.MainTab
import com.comicreader.app.ui.screens.SearchPill
import androidx.navigation.compose.rememberNavController
import com.comicreader.app.ui.screens.LibraryScreen
import com.comicreader.app.ui.screens.SetupWizardScreen
import com.comicreader.app.ui.screens.SettingsScreen
import com.comicreader.app.ui.screens.PanelAlbumScreen
import com.comicreader.app.ui.screens.ReaderScreen
import com.comicreader.app.ui.theme.ComicReaderTheme
import com.comicreader.app.ui.viewmodels.ComicReaderViewModel
import com.comicreader.app.ui.viewmodels.MetadataViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    
    private val viewModel: ComicReaderViewModel by viewModels()
    private val metadataViewModel: MetadataViewModel by viewModels()

    /** Pantalla encendida mientras el lector está abierto. */
    val screenAwake by lazy { ScreenAwake(window) }

    override fun onUserInteraction() {
        super.onUserInteraction()
        screenAwake.onInteraction()
    }

    override fun onResume() {
        super.onResume()
        // Al volver a encender el teléfono con el lector abierto
        screenAwake.onInteraction()
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        setContent {
            ComicReaderTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    ComicReaderApp(viewModel, metadataViewModel)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComicReaderApp(viewModel: ComicReaderViewModel, metadataViewModel: MetadataViewModel) {
    val navController = rememberNavController()
    val context = LocalContext.current
    // null mientras se lee la preferencia: no se pinta nada para no parpadear
    val onboardingDone by metadataViewModel.onboardingDone.collectAsState()
    
    // Observar eventos de UI
    LaunchedEffect(Unit) {
        viewModel.uiEvents.collect { event ->
            when (event) {
                is com.comicreader.app.ui.viewmodels.UiEvent.NavigateToReader -> {
                    navController.navigate("reader") { launchSingleTop = true }
                }
                is com.comicreader.app.ui.viewmodels.UiEvent.OpenEpubReader ->
                    context.startActivity(com.comicreader.app.ui.epub.EpubReaderActivity.intent(context))
                is com.comicreader.app.ui.viewmodels.UiEvent.NavigateBack -> {
                    navController.popBackStack()
                }
                is com.comicreader.app.ui.viewmodels.UiEvent.ShowError ->
                    Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
                is com.comicreader.app.ui.viewmodels.UiEvent.ShowMessage ->
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
            }
        }
    }
    
    val done = onboardingDone ?: return
    val backStack by navController.currentBackStackEntryAsState()
    val currentTab = MainTab.fromRoute(backStack?.destination?.route)
    val selectTab: (MainTab) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo("library") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Búsqueda en la biblioteca: la lupa de la barra inferior abre una píldora flotante
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val closeSearch = { searchOpen = false; searchQuery = "" }
    val searchVisible = searchOpen && currentTab == MainTab.LIBRARY
    BackHandler(enabled = searchVisible) { closeSearch() }
    // Al salir de la biblioteca (otra pestaña o el lector), la búsqueda se cierra
    LaunchedEffect(currentTab) { if (currentTab != MainTab.LIBRARY && currentTab != null) closeSearch() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            // La barra inferior solo en las pestañas principales; el lector va a pantalla completa
            if (currentTab != null) {
                AnimatedContent(
                    targetState = searchVisible,
                    transitionSpec = {
                        (fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 }) togetherWith
                            (fadeOut(tween(120)) + slideOutVertically(tween(180)) { it / 2 })
                    },
                    label = "barra o búsqueda"
                ) { searching ->
                    if (searching) {
                        SearchPill(query = searchQuery, onQuery = { searchQuery = it }, onClose = closeSearch)
                    } else {
                        MainNavigationBar(
                            current = currentTab,
                            onSelect = selectTab,
                            onSearch = {
                                if (currentTab != MainTab.LIBRARY) selectTab(MainTab.LIBRARY)
                                searchOpen = true
                            }
                        )
                    }
                }
            }
        }
    ) { padding ->
    NavHost(
        navController = navController,
        startDestination = if (done) "library" else "setup",
        modifier = Modifier.padding(padding).consumeWindowInsets(padding)
    ) {
        // Asistente de configuración: primer arranque…
        composable("setup") {
            SetupWizardScreen(
                viewModel = viewModel,
                metadataViewModel = metadataViewModel,
                rerun = false,
                onDone = {
                    navController.navigate("library") {
                        popUpTo("setup") { inclusive = true }
                    }
                }
            )
        }

        // …y otra vez cuando se quiera, desde Ajustes
        composable("setup_again") {
            SetupWizardScreen(
                viewModel = viewModel,
                metadataViewModel = metadataViewModel,
                rerun = true,
                onDone = { navController.popBackStack() }
            )
        }

        composable("library") {
            LibraryScreen(
                viewModel = viewModel,
                metadataViewModel = metadataViewModel,
                onNavigateToReader = {
                    navController.navigate("reader") { launchSingleTop = true }
                },
                onOpenSettings = { selectTab(MainTab.SETTINGS) },
                query = if (searchVisible) searchQuery else "",
                onClearSearch = closeSearch
            )
        }

        composable("explore") {
            ExploreScreen(
                viewModel = viewModel,
                onOpenCatalog = { server -> navController.navigate("opds/${server.id}") },
                onSearchCatalog = { server, query ->
                    navController.navigate("opds/${server.id}?q=${Uri.encode(query)}")
                },
                onOpenPanels = { navController.navigate("panels") { launchSingleTop = true } }
            )
        }

        // Álbum de viñetas favoritas
        composable("panels") {
            PanelAlbumScreen(viewModel = viewModel, onBack = { navController.popBackStack() })
        }

        composable(
            "opds/{serverId}?q={q}",
            arguments = listOf(navArgument("q") { type = NavType.StringType; nullable = true; defaultValue = null })
        ) { entry ->
            OpdsBrowserScreen(
                serverId = entry.arguments?.getString("serverId").orEmpty(),
                initialQuery = entry.arguments?.getString("q"),
                onExit = { navController.popBackStack() },
                onOpenComic = { comic -> viewModel.openComic(comic) }
            )
        }

        composable("settings") {
            // Es una pestaña: sin flecha de volver
            SettingsScreen(
                viewModel = metadataViewModel,
                onBack = null,
                onOpenSetup = { navController.navigate("setup_again") { launchSingleTop = true } }
            )
        }
        
        composable("reader") {
            ReaderScreen(
                viewModel = viewModel,
                onNavigateBack = {
                    viewModel.closeComic()
                    navController.popBackStack()
                }
            )
        }
    }
    }
}
