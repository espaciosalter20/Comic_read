package com.comicreader.app.ui.screens

import android.app.Activity
import android.graphics.BitmapFactory
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import com.comicreader.app.MainActivity
import com.comicreader.app.core.color.PageColors
import com.comicreader.app.core.color.PageGlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.comicreader.app.core.reader.PageGestures
import com.comicreader.app.core.panels.PanelAlbum
import com.comicreader.app.core.reader.PanelCamera
import com.comicreader.app.data.models.*
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.GradientProgressBar
import com.comicreader.app.ui.theme.bevel
import com.comicreader.app.ui.viewmodels.ComicReaderViewModel
import com.comicreader.app.ui.viewmodels.FavoritePanelsViewModel
import com.comicreader.app.ui.viewmodels.ReadingScreenViewModel
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Lectura inmersiva: oculta la barra de estado (y la de navegación) mientras el
 * lector está abierto. Deslizar desde el borde las muestra un momento; al salir
 * del lector se restauran.
 */
@Composable
private fun HideSystemBarsWhileReading() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window ?: return@DisposableEffect onDispose {}
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/** La pantalla no se apaga sola mientras el lector está abierto, según los ajustes. */
@Composable
private fun KeepScreenOnWhileReading(viewModel: ReadingScreenViewModel = hiltViewModel()) {
    val keepOn by viewModel.keepScreenOn.collectAsState()
    val sleepWhenIdle by viewModel.sleepWhenIdle.collectAsState()
    val screenAwake = (LocalView.current.context as? MainActivity)?.screenAwake ?: return
    DisposableEffect(screenAwake, keepOn, sleepWhenIdle) {
        screenAwake.start(keepOn, sleepWhenIdle)
        onDispose { screenAwake.stop() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    viewModel: ComicReaderViewModel,
    onNavigateBack: () -> Unit,
    album: FavoritePanelsViewModel = hiltViewModel()
) {
    val readingState by viewModel.readingState.collectAsState()
    val readingSettings by viewModel.readingSettings.collectAsState()
    val colorScript by viewModel.colorScript.collectAsState()
    val panelSpotlight by viewModel.panelSpotlight.collectAsState()

    val savedPanels by album.panels.collectAsState()

    HideSystemBarsWhileReading()
    KeepScreenOnWhileReading()
    PanelMessages(album)

    val state = readingState ?: return
    
    var showControls by remember { mutableStateOf(true) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showGoToPage by remember { mutableStateOf(false) }
    var showPanelPicker by remember { mutableStateOf(false) }
    
    // Viñetas de esta página que ya están en el álbum
    val page = state.pages.getOrNull(state.currentPage)
    val savedOnPage = savedPanels.orEmpty().filter { it.comicId == state.comic.id && it.page == state.currentPage }
    // En lectura guiada se guarda la viñeta que se está viendo; si no, se elige en la página
    val guided = readingSettings.readingMode == ReadingMode.PANEL
    val guidedBox = when {
        !guided || page == null || page.width <= 0 || page.height <= 0 -> null
        page.panels.isNotEmpty() -> page.panels.getOrNull(state.currentPanel)?.box()
        !readingSettings.autoDetectPanels -> PanelCamera.fullPage(page.width.toFloat(), page.height.toFloat())
        else -> null // aún se están buscando las viñetas
    }
    
    // Auto-hide controls
    LaunchedEffect(showControls, showGoToPage) {
        if (showControls && !showGoToPage) {
            kotlinx.coroutines.delay(3000)
            showControls = false
        }
    }
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(readingSettings.backgroundColor))
    ) {
        // Color Script: el fondo se ilumina con los colores de la página o de la viñeta actual
        val glowColors = rememberGlowColors(
            page = page,
            panelIndex = state.currentPanel.takeIf { guided },
            enabled = colorScript && !state.isLoading
        )
        ColorScriptGlow(glowColors)

        when {
            state.isLoading -> {
                LoadingView(state.error ?: "Cargando...")
            }
            state.error != null && state.pages.isEmpty() -> {
                ErrorView(state.error!!, onRetry = { /* Retry logic */ })
            }
            else -> {
                when (readingSettings.readingMode) {
                    ReadingMode.PAGE -> PageModeReader(
                        state = state,
                        settings = readingSettings,
                        onTap = { showControls = !showControls },
                        onPageChange = { viewModel.goToPage(it) }
                    )
                    ReadingMode.PANEL -> PanelModeReader(
                        state = state,
                        settings = readingSettings,
                        spotlight = panelSpotlight,
                        glow = glowColors,
                        onNextPanel = { viewModel.nextPanel() },
                        onPreviousPanel = { viewModel.previousPanel() },
                        onEnsurePanels = { viewModel.ensurePanels(it) },
                        onTap = { showControls = !showControls }
                    )
                    ReadingMode.CONTINUOUS -> ContinuousModeReader(
                        state = state,
                        settings = readingSettings,
                        onTap = { showControls = !showControls },
                        onPageChange = { viewModel.goToPage(it) }
                    )
                    ReadingMode.WEBTOON -> WebtoonModeReader(
                        state = state,
                        settings = readingSettings,
                        onTap = { showControls = !showControls },
                        onPageChange = { viewModel.goToPage(it) }
                    )
                }
            }
        }
        
        // Controles flotantes: desaparecen mientras se lee y vuelven al tocar
        ReaderControls(
            state = state,
            settings = readingSettings,
            visible = showControls,
            onBack = onNavigateBack,
            onSettingsClick = { showSettingsSheet = true },
            onModeChange = { viewModel.setReadingMode(it) },
            onDirectionChange = { viewModel.setReadingDirection(it) },
            colorScript = colorScript,
            onColorScriptChange = { viewModel.setColorScript(it) },
            onPageChange = { viewModel.goToPage(it) },
            onGoToStart = { viewModel.goToStart() },
            onGoToPageClick = { showGoToPage = true },
            panelSaved = if (guided) guidedBox != null && savedOnPage.any { PanelAlbum.samePanel(it.box, guidedBox) }
                else savedOnPage.isNotEmpty(),
            onSavePanelClick = when {
                page == null || state.isLoading || savedPanels == null -> null
                !guided -> ({ showPanelPicker = true })
                guidedBox != null -> ({
                    album.toggle(state.comic, page, state.currentPage, state.currentPanel, guidedBox)
                })
                else -> null
            }
        )
        
        if (showPanelPicker && page != null) {
            LaunchedEffect(state.currentPage) { viewModel.detectPanelsForPage(state.currentPage) }
            PanelPickerDialog(
                page = page,
                detecting = page.panels.isEmpty() && readingSettings.autoDetectPanels,
                saved = savedOnPage,
                onToggle = { index, box -> album.toggle(state.comic, page, state.currentPage, index, box) },
                onDismiss = { showPanelPicker = false }
            )
        }
        
        if (showGoToPage) {
            GoToPageDialog(
                currentPage = state.currentPage,
                pageCount = state.pages.size,
                onDismiss = { showGoToPage = false },
                onGoToStart = {
                    viewModel.goToStart()
                    showGoToPage = false
                },
                onGoToPage = {
                    viewModel.goToPage(it)
                    showGoToPage = false
                }
            )
        }
        
        // Panel de ajustes
        if (showSettingsSheet) {
            SettingsBottomSheet(
                settings = readingSettings,
                onDismiss = { showSettingsSheet = false },
                onReadingModeChange = { viewModel.setReadingMode(it) },
                onDirectionChange = { viewModel.setReadingDirection(it) },
                onAutoDetectChange = { viewModel.setAutoDetectPanels(it) },
                spotlight = panelSpotlight,
                onSpotlightChange = { viewModel.setPanelSpotlight(it) }
            )
        }
    }
}

@Composable
fun PageModeReader(
    state: ReadingState,
    settings: ReadingSettings,
    onTap: () -> Unit,
    onPageChange: (Int) -> Unit
) {
    val pagerState = rememberPagerState(
        initialPage = state.currentPage,
        pageCount = { state.pages.size }
    )
    val scope = rememberCoroutineScope()
    
    // Paginador -> ViewModel, solo cuando la página se asienta (no a mitad del gesto,
    // que antes provocaba un animateScrollToPage que peleaba con el dedo).
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { onPageChange(it) }
    }
    
    // ViewModel -> paginador: saltos externos, como la barra de páginas
    LaunchedEffect(state.currentPage) {
        if (pagerState.settledPage != state.currentPage && !pagerState.isScrollInProgress) {
            pagerState.scrollToPage(state.currentPage)
        }
    }
    
    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        beyondViewportPageCount = 1,
        reverseLayout = settings.readingDirection == ReadingDirection.RIGHT_TO_LEFT
    ) { pageIndex ->
        val page = state.pages[pageIndex]
        ZoomableImage(
            imagePath = page.imagePath,
            contentDescription = "Página ${pageIndex + 1}",
            onTap = { x, width ->
                when (PageGestures.tapAction(x, width, settings.readingDirection)) {
                    PageGestures.TapAction.PREVIOUS_PAGE -> scope.launch {
                        if (pagerState.currentPage > 0) pagerState.animateScrollToPage(pagerState.currentPage - 1)
                    }
                    PageGestures.TapAction.NEXT_PAGE -> scope.launch {
                        if (pagerState.currentPage < state.pages.size - 1) pagerState.animateScrollToPage(pagerState.currentPage + 1)
                    }
                    PageGestures.TapAction.TOGGLE_CONTROLS -> onTap()
                }
            }
        )
    }
}

/**
 * Lectura guiada: la cámara va de una viñeta a la siguiente con un zoom
 * animado. Al entrar en una página se ve primero entera y la cámara se acerca a
 * su primera viñeta (o a la última si se retrocede). Tocar los lados o deslizar
 * avanza y retrocede; mantener pulsado muestra la página entera.
 */
@Composable
private fun PanelModeReader(
    state: ReadingState,
    settings: ReadingSettings,
    spotlight: Boolean,
    glow: GlowColors,
    onNextPanel: () -> Unit,
    onPreviousPanel: () -> Unit,
    onEnsurePanels: (Int) -> Unit,
    onTap: () -> Unit
) {
    val page = state.pages.getOrNull(state.currentPage) ?: return
    val panelsPending = page.panels.isEmpty()
    
    // Detección bajo demanda: esta página y sus vecinas
    LaunchedEffect(state.currentPage, panelsPending, settings.autoDetectPanels) {
        onEnsurePanels(state.currentPage)
    }
    
    val imageW = page.width.toFloat()
    val imageH = page.height.toFloat()
    val fullPage = PanelCamera.fullPage(imageW, imageH)
    val panel = page.panels.getOrNull(state.currentPanel)
    
    // Vista de página entera a petición (mantener pulsado); se quita al moverse
    var overview by remember { mutableStateOf(false) }
    LaunchedEffect(state.currentPage, state.currentPanel) { overview = false }
    
    val target = if (overview || panel == null) fullPage
        else PanelCamera.Box(panel.bounds.left, panel.bounds.top, panel.bounds.right, panel.bounds.bottom)
    
    // La cámara interpola el encuadre (en píxeles de la imagen) de [from] a [to]
    val progress = remember { Animatable(1f) }
    var from by remember { mutableStateOf(fullPage) }
    var to by remember { mutableStateOf(fullPage) }
    var shownPage by remember { mutableStateOf<String?>(null) }
    fun currentBox() = from.lerp(to, progress.value)
    
    LaunchedEffect(page.imagePath, target) {
        val pageChanged = shownPage != page.imagePath
        // En una página nueva se parte de la página entera; si no, de donde esté la cámara
        from = if (pageChanged) fullPage else currentBox()
        to = target
        shownPage = page.imagePath
        progress.snapTo(0f)
        progress.animateTo(
            1f,
            tween(durationMillis = if (pageChanged) 700 else 450, easing = FastOutSlowInEasing)
        )
    }
    
    // Oscurece lo que queda fuera de la viñeta (no cuando se ve la página entera)
    val dim by animateFloatAsState(
        targetValue = if (spotlight && target != fullPage) SPOTLIGHT_DIM else 0f,
        animationSpec = tween(350),
        label = "panelSpotlight"
    )
    
    val currentOnTap by rememberUpdatedState(onTap)
    val currentNext by rememberUpdatedState(onNextPanel)
    val currentPrevious by rememberUpdatedState(onPreviousPanel)
    val direction by rememberUpdatedState(settings.readingDirection)
    val swipeThreshold = with(LocalDensity.current) { 48.dp.toPx() }
    
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { offset ->
                        when (PageGestures.tapAction(offset.x, size.width.toFloat(), direction)) {
                            PageGestures.TapAction.PREVIOUS_PAGE -> currentPrevious()
                            PageGestures.TapAction.NEXT_PAGE -> currentNext()
                            PageGestures.TapAction.TOGGLE_CONTROLS -> currentOnTap()
                        }
                    },
                    onLongPress = { overview = !overview }
                )
            }
            .pointerInput(Unit) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        if (abs(total) > swipeThreshold) {
                            // Deslizar hacia la izquierda avanza (en manga, hacia la derecha)
                            val forward = (total < 0) == (direction == ReadingDirection.LEFT_TO_RIGHT)
                            if (forward) currentNext() else currentPrevious()
                        }
                    }
                ) { change, dragAmount ->
                    change.consume()
                    total += dragAmount
                }
            }
    ) {
        val viewW = constraints.maxWidth.toFloat()
        val viewH = constraints.maxHeight.toFloat()
        val fit = PanelCamera.fit(imageW, imageH, viewW, viewH)
        // Resolución suficiente para ampliar sin que se vea borroso
        val decodeSide = (maxOf(viewW, viewH) * 2.5f).toInt().coerceIn(1, 4096)
        
        key(page.imagePath) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(page.imagePath)
                    .size(decodeSide, decodeSide)
                    .crossfade(true)
                    .build(),
                contentDescription = "Página ${state.currentPage + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (imageW > 0f && imageH > 0f) {
                            val viewport = PanelCamera.focus(imageW, imageH, viewW, viewH, currentBox())
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = viewport.scale
                            scaleY = viewport.scale
                            translationX = viewport.translationX
                            translationY = viewport.translationY
                        }
                    }
            )
        }
        
        if (imageW > 0f && imageH > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        if (dim <= 0f) return@drawBehind
                        val box = currentBox()
                        val viewport = PanelCamera.focus(imageW, imageH, viewW, viewH, box)
                        val r = PanelCamera.toScreen(box, fit, viewport)
                        val shade = Color.Black.copy(alpha = dim)
                        val w = size.width
                        val h = size.height
                        drawRect(shade, Offset.Zero, androidx.compose.ui.geometry.Size(w, r.top.coerceIn(0f, h)))
                        drawRect(shade, Offset(0f, r.bottom.coerceIn(0f, h)),
                            androidx.compose.ui.geometry.Size(w, (h - r.bottom).coerceAtLeast(0f)))
                        val top = r.top.coerceIn(0f, h)
                        val bandH = (r.bottom.coerceIn(0f, h) - top).coerceAtLeast(0f)
                        drawRect(shade, Offset(0f, top),
                            androidx.compose.ui.geometry.Size(r.left.coerceIn(0f, w), bandH))
                        drawRect(shade, Offset(r.right.coerceIn(0f, w), top),
                            androidx.compose.ui.geometry.Size((w - r.right).coerceAtLeast(0f), bandH))
                        // Color Script ilumina lo oscurecido: detrás de la página no se vería
                        clipRect(
                            r.left.coerceIn(0f, w), top, r.right.coerceIn(0f, w), top + bandH,
                            clipOp = ClipOp.Difference
                        ) {
                            drawGlow(glow, 0.4f * dim / SPOTLIGHT_DIM)
                        }
                    }
            )
        }
        
        // Indicador de viñeta actual
        if (panel != null && page.panels.size > 1) {
            PanelIndicator(
                currentPanel = state.currentPanel,
                totalPanels = page.panels.size,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

@Composable
fun ContinuousModeReader(
    state: ReadingState,
    settings: ReadingSettings,
    onTap: () -> Unit,
    onPageChange: (Int) -> Unit
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.currentPage)
    FollowCurrentPage(listState, state.currentPage, onPageChange)
    
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onTap() }
    ) {
        items(state.pages.size) { pageIndex ->
            val page = state.pages[pageIndex]
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(page.imagePath)
                    .crossfade(true)
                    .build(),
                contentDescription = "Página ${pageIndex + 1}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun WebtoonModeReader(
    state: ReadingState,
    settings: ReadingSettings,
    onTap: () -> Unit,
    onPageChange: (Int) -> Unit
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.currentPage)
    FollowCurrentPage(listState, state.currentPage, onPageChange)
    
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onTap() },
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        items(state.pages.size) { pageIndex ->
            val page = state.pages[pageIndex]
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(page.imagePath)
                    .crossfade(true)
                    .build(),
                contentDescription = "Página ${pageIndex + 1}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Lectura en tira (continuo y webtoon): avisa de la página que está arriba al
 * desplazarse, y salta a la página pedida desde fuera (barra, «Ir a página»,
 * «Al principio»).
 */
@Composable
private fun FollowCurrentPage(
    listState: androidx.compose.foundation.lazy.LazyListState,
    currentPage: Int,
    onPageChange: (Int) -> Unit
) {
    val currentOnPageChange by rememberUpdatedState(onPageChange)
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect { currentOnPageChange(it) }
    }
    LaunchedEffect(currentPage) {
        if (listState.firstVisibleItemIndex != currentPage && !listState.isScrollInProgress) {
            listState.scrollToItem(currentPage)
        }
    }
}

/**
 * Página ampliable. Sin zoom, un dedo no se queda con el arrastre: lo deja pasar
 * al HorizontalPager para que se pueda cambiar de página. Con pellizco o con la
 * página ampliada sí lo usa, salvo cuando se empuja contra el borde lateral.
 */
@Composable
fun ZoomableImage(
    imagePath: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    onTap: (x: Float, width: Float) -> Unit = { _, _ -> }
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    // pointerInput(Unit) no se reinicia: así siempre usa el onTap más reciente
    val currentOnTap by rememberUpdatedState(onTap)
    
    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (PageGestures.imageHandlesGesture(pressed, scale)) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val width = size.width.toFloat()
                            val height = size.height.toFloat()
                            val pushingEdge = pressed < 2 &&
                                abs(pan.x) > abs(pan.y) &&
                                PageGestures.atHorizontalEdge(offset.x, pan.x, width, scale)
                            if (!pushingEdge) {
                                val newScale = PageGestures.clampScale(scale * zoom)
                                scale = newScale
                                offset = Offset(
                                    PageGestures.clampOffset(offset.x + pan.x, width, newScale),
                                    PageGestures.clampOffset(offset.y + pan.y, height, newScale)
                                )
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { currentOnTap(it.x, size.width.toFloat()) },
                    onDoubleTap = {
                        scale = PageGestures.doubleTapScale(scale)
                        offset = Offset.Zero
                    }
                )
            }
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(imagePath)
                .crossfade(true)
                .build(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
        )
    }
}

/** Cuánto se oscurece la página alrededor de la viñeta en la lectura guiada. */
private const val SPOTLIGHT_DIM = 0.78f

private val FloatingShape = bevel(16.dp)

internal fun Modifier.floatingPanel() = this
    .clip(FloatingShape)
    .background(ComicVerse.Flotante)
    .border(1.dp, ComicVerse.Texto.copy(alpha = 0.1f), FloatingShape)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderControls(
    state: ReadingState,
    settings: ReadingSettings,
    visible: Boolean,
    onBack: () -> Unit,
    onSettingsClick: () -> Unit,
    onModeChange: (ReadingMode) -> Unit,
    onDirectionChange: (ReadingDirection) -> Unit,
    colorScript: Boolean,
    onColorScriptChange: (Boolean) -> Unit,
    onPageChange: (Int) -> Unit,
    onGoToStart: () -> Unit,
    onGoToPageClick: () -> Unit,
    panelSaved: Boolean,
    /** null mientras no se puede guardar (cargando o buscando viñetas). */
    onSavePanelClick: (() -> Unit)?
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(12.dp)
    ) {
        // Barra superior flotante
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { -it / 3 },
            exit = fadeOut(tween(220)) + slideOutVertically(tween(220)) { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .floatingPanel()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = ComicVerse.Texto)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        state.comic.title,
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 22.sp),
                        color = ComicVerse.Texto,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Pág. ${state.currentPage + 1} de ${state.pages.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = ComicVerse.TextoSecundario
                    )
                }
                IconButton(onClick = { onSavePanelClick?.invoke() }, enabled = onSavePanelClick != null) {
                    Icon(
                        if (panelSaved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        when {
                            settings.readingMode != ReadingMode.PANEL -> "Elegir viñetas para el álbum"
                            panelSaved -> "Quitar la viñeta del álbum"
                            else -> "Guardar la viñeta en el álbum"
                        },
                        tint = when {
                            onSavePanelClick == null -> ComicVerse.TextoSecundario
                            panelSaved -> ComicVerse.Fucsia
                            else -> ComicVerse.Texto
                        }
                    )
                }
                if (state.pages.size > 1) {
                    IconButton(onClick = onGoToPageClick) {
                        Icon(Icons.Default.Pageview, "Ir a página", tint = ComicVerse.Texto)
                    }
                }
                IconButton(onClick = onSettingsClick) {
                    Icon(Icons.Default.Tune, "Ajustes de lectura", tint = ComicVerse.Texto)
                }
            }
        }

        // Panel inferior flotante: progreso y modos
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 3 },
            exit = fadeOut(tween(220)) + slideOutVertically(tween(220)) { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .floatingPanel()
                    .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 6.dp)
            ) {
                if (state.pages.size > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onGoToStart, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Default.FirstPage,
                                "Volver al principio",
                                tint = if (state.currentPage == 0 && state.currentPanel == 0)
                                    ComicVerse.TextoSecundario else ComicVerse.Texto
                            )
                        }
                        // Número de página: al tocarlo se escribe la página a la que ir
                        Text(
                            "${state.currentPage + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = ComicVerse.Texto,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier
                                .widthIn(min = 36.dp)
                                .clip(bevel(6.dp))
                                .border(1.dp, ComicVerse.Fucsia.copy(alpha = 0.6f), bevel(6.dp))
                                .clickable(
                                    role = androidx.compose.ui.semantics.Role.Button,
                                    onClickLabel = "Ir a página",
                                    onClick = onGoToPageClick
                                )
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                        Slider(
                            value = state.currentPage.toFloat(),
                            onValueChange = { onPageChange(it.roundToInt()) },
                            valueRange = 0f..(state.pages.size - 1).toFloat(),
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            thumb = {
                                Box(
                                    Modifier
                                        .size(18.dp)
                                        .background(ComicVerse.Fucsia.copy(alpha = 0.25f), CircleShape)
                                        .padding(3.dp)
                                        .background(ComicVerse.Fucsia, CircleShape)
                                )
                            },
                            track = { sliderState ->
                                val range = sliderState.valueRange
                                val span = range.endInclusive - range.start
                                val fraction = if (span > 0f) (sliderState.value - range.start) / span else 0f
                                GradientProgressBar(fraction)
                            }
                        )
                        Text(
                            "${state.pages.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = ComicVerse.TextoSecundario
                        )
                    }
                }

                // Info del panel si está en modo panel
                if (settings.readingMode == ReadingMode.PANEL) {
                    val currentPage = state.pages.getOrNull(state.currentPage)
                    if (currentPage != null && currentPage.panels.isNotEmpty()) {
                        Text(
                            "Viñeta ${state.currentPanel + 1} de ${currentPage.panels.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = ComicVerse.TextoSecundario,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        )
                    }
                }

                Row(Modifier.fillMaxWidth()) {
                    val nextMode = when (settings.readingMode) {
                        ReadingMode.PAGE -> ReadingMode.CONTINUOUS
                        ReadingMode.PANEL -> ReadingMode.PAGE
                        ReadingMode.CONTINUOUS -> ReadingMode.WEBTOON
                        ReadingMode.WEBTOON -> ReadingMode.PAGE
                    }
                    ControlButton(
                        icon = when (settings.readingMode) {
                            ReadingMode.PAGE -> Icons.Default.Fullscreen
                            ReadingMode.PANEL -> Icons.Default.Fullscreen
                            ReadingMode.CONTINUOUS -> Icons.Default.ViewAgenda
                            ReadingMode.WEBTOON -> Icons.Default.ViewDay
                        },
                        label = when (settings.readingMode) {
                            ReadingMode.PAGE, ReadingMode.PANEL -> "Página"
                            ReadingMode.CONTINUOUS -> "Continuo"
                            ReadingMode.WEBTOON -> "Webtoon"
                        },
                        onClick = { onModeChange(nextMode) },
                        modifier = Modifier.weight(1f)
                    )
                    ControlButton(
                        icon = Icons.Default.GridView,
                        label = "Viñeta a viñeta",
                        selected = settings.readingMode == ReadingMode.PANEL,
                        onClick = {
                            onModeChange(if (settings.readingMode == ReadingMode.PANEL) ReadingMode.PAGE else ReadingMode.PANEL)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    val rtl = settings.readingDirection == ReadingDirection.RIGHT_TO_LEFT
                    ControlButton(
                        icon = if (rtl) Icons.AutoMirrored.Filled.ArrowBack else Icons.AutoMirrored.Filled.ArrowForward,
                        label = if (rtl) "Der. → izq." else "Izq. → der.",
                        onClick = {
                            onDirectionChange(if (rtl) ReadingDirection.LEFT_TO_RIGHT else ReadingDirection.RIGHT_TO_LEFT)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    ControlButton(
                        icon = Icons.Default.WbSunny,
                        label = "Color Script",
                        selected = colorScript,
                        onClick = { onColorScriptChange(!colorScript) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** Los dos colores del brillo de Color Script; se leen al dibujar, sin recomponer. */
@Stable
private class GlowColors(private val topState: State<Color>, private val bottomState: State<Color>) {
    val top get() = topState.value
    val bottom get() = bottomState.value
}

/**
 * Colores de Color Script para la página, o para su viñeta [panelIndex] en la
 * lectura guiada. Cambian suavemente, al ritmo de la cámara.
 */
@Composable
private fun rememberGlowColors(page: ComicPage?, panelIndex: Int?, enabled: Boolean): GlowColors {
    val pageGlow by produceState<PageGlow?>(null, page?.imagePath, enabled) {
        if (enabled && page != null) {
            value = withContext(Dispatchers.Default) { PageColors.glowFor(page.imagePath, page.bitmap) } ?: value
        }
    }
    // Las viñetas de la página: se borran al cambiar de página para no usar las de la anterior
    val byPanel = panelIndex != null
    var panelGlows by remember(page?.imagePath, page?.panels, byPanel, enabled) {
        mutableStateOf<List<PageGlow>?>(null)
    }
    LaunchedEffect(page?.imagePath, page?.panels, byPanel, enabled) {
        if (enabled && byPanel && page != null && page.panels.isNotEmpty()) {
            panelGlows = withContext(Dispatchers.Default) {
                PageColors.panelGlows(page.imagePath, page.width, page.height, page.panels.map { it.box() })
            }
        }
    }
    val glow = panelIndex?.let { panelGlows?.getOrNull(it) } ?: pageGlow
    val spec = tween<Color>(if (byPanel) 450 else 700)
    val top = animateColorAsState(
        glow?.takeIf { enabled }?.let { ComicVerse.glow(it.top) } ?: Color.Transparent, spec, label = "glowTop"
    )
    val bottom = animateColorAsState(
        glow?.takeIf { enabled }?.let { ComicVerse.glow(it.bottom) } ?: Color.Transparent, spec, label = "glowBottom"
    )
    return remember(top, bottom) { GlowColors(top, bottom) }
}

/** Pinta el brillo: un color desde el borde de arriba y otro desde el de abajo. */
private fun DrawScope.drawGlow(colors: GlowColors, strength: Float) {
    val r = size.maxDimension * 0.75f
    for ((color, y) in listOf(colors.top to 0f, colors.bottom to size.height)) {
        drawRect(
            Brush.radialGradient(
                listOf(color.copy(alpha = color.alpha * strength), color.copy(alpha = 0f)),
                center = Offset(size.width / 2f, y),
                radius = r
            )
        )
    }
}

/**
 * Modo Color Script: un brillo ambiental detrás de la página con sus colores
 * (el de la parte de arriba y el de la de abajo), que cambia suavemente al pasar
 * de página o, en la lectura guiada, de viñeta.
 */
@Composable
private fun ColorScriptGlow(colors: GlowColors) {
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawGlow(colors, 0.55f) }
    )
}

@Composable
internal fun ControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false
) {
    val color = if (selected) ComicVerse.Fucsia else ComicVerse.Texto
    Column(
        modifier = modifier
            .clip(bevel(8.dp))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = color,
            maxLines = 1
        )
    }
}

/**
 * «Ir a página»: se escribe el número (desde 1) y se salta. También ofrece
 * volver al principio.
 */
@Composable
private fun GoToPageDialog(
    currentPage: Int,
    pageCount: Int,
    onDismiss: () -> Unit,
    onGoToStart: () -> Unit,
    onGoToPage: (Int) -> Unit
) {
    var text by remember { mutableStateOf("${currentPage + 1}") }
    val target = com.comicreader.app.core.reader.PageJump.parse(text, pageCount)
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ComicVerse.Tarjeta,
        title = { Text("Ir a página", color = ComicVerse.Texto) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = com.comicreader.app.core.reader.PageJump.sanitize(it, pageCount) },
                    singleLine = true,
                    label = { Text("Página (1 a $pageCount)") },
                    isError = text.isNotEmpty() && target == null,
                    supportingText = if (text.isNotEmpty() && target == null) {
                        { Text("Escribe un número entre 1 y $pageCount") }
                    } else null,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                        imeAction = androidx.compose.ui.text.input.ImeAction.Go
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onGo = { target?.let(onGoToPage) }
                    ),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                )
                TextButton(onClick = onGoToStart) {
                    Icon(Icons.Default.FirstPage, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Volver al principio")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { target?.let(onGoToPage) }, enabled = target != null) {
                Text("Ir")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    settings: ReadingSettings,
    onDismiss: () -> Unit,
    onReadingModeChange: (ReadingMode) -> Unit,
    onDirectionChange: (ReadingDirection) -> Unit,
    onAutoDetectChange: (Boolean) -> Unit,
    spotlight: Boolean,
    onSpotlightChange: (Boolean) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                "Ajustes de lectura",
                style = MaterialTheme.typography.titleLarge
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Modo de lectura
            Text("Modo de lectura", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReadingMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.readingMode == mode,
                        onClick = { onReadingModeChange(mode) },
                        label = { Text(mode.name) }
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Dirección de lectura
            Text("Dirección de lectura", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = settings.readingDirection == ReadingDirection.LEFT_TO_RIGHT,
                    onClick = { onDirectionChange(ReadingDirection.LEFT_TO_RIGHT) },
                    label = { Text("Occidental →") }
                )
                FilterChip(
                    selected = settings.readingDirection == ReadingDirection.RIGHT_TO_LEFT,
                    onClick = { onDirectionChange(ReadingDirection.RIGHT_TO_LEFT) },
                    label = { Text("← Manga") }
                )
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Detección automática de paneles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Detectar paneles automáticamente")
                Switch(
                    checked = settings.autoDetectPanels,
                    onCheckedChange = onAutoDetectChange
                )
            }
            
            // Lectura guiada: foco en la viñeta
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Oscurecer fuera de la viñeta")
                    Text(
                        "En la lectura viñeta a viñeta. Mantén pulsado para ver la página entera.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = spotlight,
                    onCheckedChange = onSpotlightChange
                )
            }
            
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
fun PanelIndicator(
    currentPanel: Int,
    totalPanels: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .padding(16.dp)
            .background(
                Color.Black.copy(alpha = 0.5f),
                shape = MaterialTheme.shapes.medium
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        repeat(totalPanels) { index ->
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(
                        if (index == currentPanel) Color.White else Color.White.copy(alpha = 0.4f),
                        shape = MaterialTheme.shapes.small
                    )
            )
        }
    }
}

@Composable
fun LoadingView(message: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Color.White)
            Spacer(modifier = Modifier.height(16.dp))
            Text(message, color = Color.White)
        }
    }
}

@Composable
fun ErrorView(message: String, onRetry: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Default.Error,
                contentDescription = null,
                tint = Color.Red,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(message, color = Color.White)
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onRetry) {
                Text("Reintentar")
            }
        }
    }
}
