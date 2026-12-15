package com.comicreader.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.models.ComicFormat
import com.comicreader.app.ui.theme.BevelOutlinedButton
import com.comicreader.app.ui.theme.Bangers
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.GradientProgressBar
import com.comicreader.app.ui.theme.PrimaryButton
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor

/*
 * Biblioteca «La pila»: la portada elegida domina delante y el resto queda
 * apilado detrás, asomando. Al pasar al siguiente, el cómic de delante sale de
 * lado y vuelve al montón mientras el siguiente se levanta de la pila y baja al
 * frente (sacar y volver a poner).
 */

/** Cuántos cómics asoman detrás del de delante. */
private const val VISIBLE_BEHIND = 5
private const val PILE_MS = 700
private val PileEasing = CubicBezierEasing(0.2f, 0.75f, 0.25f, 1f)

/** Postura de una portada, en dp y grados. */
private data class Pose(val x: Float, val y: Float, val scale: Float, val rot: Float)

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun lerp(a: Pose, b: Pose, t: Float) =
    Pose(lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.scale, b.scale, t), lerp(a.rot, b.rot, t))

private val Front = Pose(0f, 0f, 1f, 0f)

/** Postura en reposo a profundidad [d] (0 = delante): cada una asoma 18 dp por arriba, algo girada. */
private fun restPose(d: Int): Pose {
    if (d == 0) return Front
    val sign = if (d % 2 == 1) -1f else 1f
    return Pose(sign * 6f, -d * 18f, 1f - d * 0.055f, sign * (1.5f + d * 0.6f))
}

private fun poseAt(depth: Float): Pose {
    val c = depth.coerceIn(0f, VISIBLE_BEHIND + 1f)
    val lo = floor(c).toInt()
    return lerp(restPose(lo), restPose((lo + 1).coerceAtMost(VISIBLE_BEHIND + 1)), c - lo)
}

/** Opacidad: las que quedan más allá de las visibles se desvanecen. */
private fun alphaAt(depth: Float) = (VISIBLE_BEHIND + 1f - depth).coerceIn(0f, 1f)

/** Oscurecido de las portadas apiladas, para que mande la de delante. */
private fun dimAt(depth: Float) =
    if (depth < 1f) lerp(0f, 0.35f, depth) else (0.28f + 0.07f * depth).coerceAtMost(0.75f)

/** Fracción leída (0..1). En EPUB, currentPage guarda el porcentaje. */
internal fun Comic.readFraction(): Float {
    if (totalPages <= 0 || lastReadTimestamp == 0L) return 0f
    val read = if (format == ComicFormat.EPUB) currentPage else currentPage + 1
    return (read.toFloat() / totalPages).coerceIn(0f, 1f)
}

internal fun Comic.readingStatus(): String {
    val f = readFraction()
    return when {
        f <= 0f -> if (totalPages > 0 && format != ComicFormat.EPUB) "Sin empezar · $totalPages páginas" else "Sin empezar"
        f >= 1f -> "Terminado"
        format == ComicFormat.EPUB -> "$currentPage % leído"
        else -> "Pág. ${currentPage + 1} de $totalPages · ${(f * 100).toInt()} %"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ComicPile(
    comics: List<Comic>,
    onRead: (Comic) -> Unit,
    onDetails: (Comic) -> Unit,
    modifier: Modifier = Modifier,
    /** Cómic que queda delante al abrir la pila; null = el primero. */
    startId: Long? = null
) {
    val n = comics.size
    if (n == 0) return
    var activeId by rememberSaveable { mutableStateOf(startId) }
    val active = comics.indexOfFirst { it.id == activeId }.let { if (it < 0) 0 else it }
    var dir by remember { mutableIntStateOf(1) } // 1 = siguiente, -1 = anterior
    var step by remember { mutableIntStateOf(0) }
    var outgoingId by remember { mutableStateOf<Long?>(null) }
    var releaseX by remember { mutableFloatStateOf(0f) } // dónde soltó el dedo (px)
    val progress = remember { Animatable(1f) }
    val drag = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    LaunchedEffect(step) {
        if (step > 0) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(PILE_MS, easing = PileEasing))
        }
    }

    val go: (Int) -> Unit = { d ->
        if (n > 1) {
            outgoingId = comics[active].id
            dir = d
            activeId = comics[(active + d + n) % n].id
            step++
        }
    }
    val goLatest by rememberUpdatedState(go)
    val current = comics[active]
    val glow by animateColorAsState(ComicVerse.glow(current.coverSeedColor), tween(600), label = "glow")

    Column(modifier) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(n) {
                    val threshold = 48.dp.toPx()
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val dx = drag.value
                            scope.launch {
                                if (abs(dx) > threshold) {
                                    releaseX = dx
                                    drag.snapTo(0f)
                                    goLatest(if (dx < 0) 1 else -1)
                                } else {
                                    drag.animateTo(0f, tween(250))
                                }
                            }
                        },
                        onDragCancel = { scope.launch { drag.animateTo(0f, tween(250)) } },
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            scope.launch { drag.snapTo(drag.value + amount * 0.7f) }
                        }
                    )
                }
        ) {
            val topPad = 100.dp
            val cardH = min(maxHeight - topPad - 4.dp, maxWidth * 0.58f * 1.5f).coerceAtLeast(120.dp)
            val cardW = cardH / 1.5f

            // Halo con el color de la portada de delante
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = topPad + cardH * 0.1f)
                    .size(cardW * 1.6f)
                    .background(Brush.radialGradient(listOf(glow.copy(alpha = 0.45f), Color.Transparent)))
            )

            comics.forEachIndexed { i, comic ->
                val depth = (i - active + n) % n
                val isOutgoing = comic.id == outgoingId && step > 0
                if (depth <= VISIBLE_BEHIND || isOutgoing) {
                    key(comic.id) {
                        val animDepth = remember { Animatable(depth.toFloat()) }
                        LaunchedEffect(depth) { animDepth.animateTo(depth.toFloat(), tween(520, easing = PileEasing)) }
                        val isIncoming = depth == 0 && step > 0
                        val cardGlow = ComicVerse.glow(comic.coverSeedColor)
                        val t = progress.value
                        val z = when {
                            isIncoming && t < 1f -> 60f + 40f * t
                            isOutgoing && t < 0.44f -> 101f
                            depth == 0 -> 100f
                            else -> 50f - animDepth.value
                        }
                        // dir y profundidades de origen/destino de esta animación
                        val fromDepth = if (dir == 1) 1f else (n - 1).coerceAtMost(VISIBLE_BEHIND + 1).toFloat()
                        val toDepth = if (dir == 1) (n - 1).toFloat() else 1f

                        fun pose(): Triple<Pose, Float, Float> { // postura, opacidad, oscurecido
                            val p = progress.value
                            return when {
                                isIncoming && p < 1f -> {
                                    val lift = if (dir == 1) Pose(0f, -130f, 0.97f, -5f) else Pose(0f, -150f, 0.9f, 5f)
                                    val from = poseAt(fromDepth)
                                    val pose = if (p < 0.45f) lerp(from, lift, p / 0.45f) else lerp(lift, Front, (p - 0.45f) / 0.55f)
                                    Triple(pose, (alphaAt(fromDepth) + p * 4f).coerceAtMost(1f), lerp(dimAt(fromDepth), 0f, p))
                                }
                                isOutgoing && p < 1f -> {
                                    val out = Pose(250f * dir, 10f, 0.92f, 16f * dir)
                                    val pose = if (p < 0.4f) {
                                        val s = p / 0.4f
                                        val start = Front.copy(x = with(density) { releaseX.toDp().value } * (1f - s))
                                        lerp(start, out, s)
                                    } else lerp(out, poseAt(toDepth), (p - 0.4f) / 0.6f)
                                    val fade = if (p < 0.4f) 1f else lerp(1f, alphaAt(toDepth), (p - 0.4f) / 0.6f)
                                    Triple(pose, fade, lerp(0f, dimAt(toDepth), p))
                                }
                                else -> {
                                    val d = animDepth.value
                                    val base = poseAt(d)
                                    val withDrag = if (depth == 0) base.copy(
                                        x = base.x + with(density) { drag.value.toDp().value },
                                        rot = base.rot + with(density) { drag.value.toDp().value } * 0.04f
                                    ) else base
                                    Triple(withDrag, alphaAt(d), dimAt(d))
                                }
                            }
                        }

                        Box(
                            Modifier
                                .zIndex(z)
                                .align(Alignment.TopCenter)
                                .offset(y = topPad)
                                .size(cardW, cardH)
                                .graphicsLayer {
                                    val (p, a, _) = pose()
                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                    translationX = p.x.dp.toPx()
                                    translationY = p.y.dp.toPx()
                                    scaleX = p.scale
                                    scaleY = p.scale
                                    rotationZ = p.rot
                                    alpha = a
                                    val frontness = (1f - animDepth.value).coerceIn(0f, 1f)
                                    shadowElevation = (if (isIncoming || depth == 0) 24.dp else (6f + 18f * frontness).dp).toPx()
                                    shape = RoundedCornerShape(4.dp)
                                    clip = true
                                    ambientShadowColor = if (depth == 0) cardGlow else Color.Black
                                    spotShadowColor = if (depth == 0) cardGlow else Color.Black
                                }
                                .drawWithContent {
                                    drawContent()
                                    drawRect(Color.Black.copy(alpha = pose().third))
                                }
                                .then(
                                    if (depth == 0) Modifier.combinedClickable(
                                        onClickLabel = "Leer",
                                        onClick = { onRead(comic) },
                                        onLongClick = { onDetails(comic) }
                                    ) else Modifier
                                )
                        ) {
                            PileCover(comic, cardGlow)
                        }
                    }
                }
            }

            if (n > 1) {
                val arrowColors = IconButtonDefaults.iconButtonColors(
                    containerColor = ComicVerse.Flotante,
                    contentColor = ComicVerse.Texto
                )
                IconButton(
                    onClick = { go(-1) },
                    colors = arrowColors,
                    modifier = Modifier
                        .zIndex(200f)
                        .align(Alignment.TopStart)
                        .offset(x = 12.dp, y = topPad + cardH / 2 - 22.dp)
                        .size(44.dp)
                ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Cómic anterior") }
                IconButton(
                    onClick = { go(1) },
                    colors = arrowColors,
                    modifier = Modifier
                        .zIndex(200f)
                        .align(Alignment.TopEnd)
                        .offset(x = (-12).dp, y = topPad + cardH / 2 - 22.dp)
                        .size(44.dp)
                ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Cómic siguiente") }
            }
        }

        PileInfo(
            comic = current,
            index = active,
            count = n,
            onRead = { onRead(current) },
            onDetails = { onDetails(current) }
        )
    }
}

@Composable
private fun PileCover(comic: Comic, glow: Color) {
    Box(Modifier.fillMaxSize()) {
        if (comic.coverPath != null) {
            AsyncImage(
                model = comic.coverPath,
                contentDescription = comic.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Sin portada: degradado con el color del cómic y el título en grande
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(listOf(ComicVerse.Tarjeta, glow.copy(alpha = 0.85f))))
                    .padding(14.dp),
                contentAlignment = Alignment.BottomStart
            ) {
                Text(
                    comic.title.uppercase(),
                    style = TextStyle(
                        fontFamily = Bangers,
                        fontSize = 30.sp,
                        lineHeight = 30.sp,
                        color = Color.White,
                        shadow = Shadow(ComicVerse.Fondo, Offset(6f, 6f), 0f)
                    ),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        MissingOverlay(comic)
    }
}

@Composable
private fun PileInfo(
    comic: Comic,
    index: Int,
    count: Int,
    onRead: () -> Unit,
    onDetails: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 14.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (count in 2..12) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
            ) {
                repeat(count) { i ->
                    val w by animateDpAsState(if (i == index) 22.dp else 6.dp, tween(400), label = "dot")
                    Box(
                        Modifier
                            .size(w, 5.dp)
                            .background(if (i == index) ComicVerse.Fucsia else ComicVerse.Pista, CircleShape)
                    )
                }
            }
        } else if (count > 12) {
            Text(
                "${index + 1} / $count",
                style = MaterialTheme.typography.labelMedium,
                color = ComicVerse.TextoSecundario,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
        Text(
            comic.title,
            style = MaterialTheme.typography.headlineMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val meta = listOfNotNull(
            comic.format.name,
            ("${comic.totalPages} págs.").takeIf { comic.totalPages > 0 && comic.format != ComicFormat.EPUB },
            "Favorito".takeIf { comic.isFavorite }
        ).joinToString(" · ")
        Text(meta, style = MaterialTheme.typography.bodySmall, color = ComicVerse.TextoSecundario)
        val fraction = comic.readFraction()
        GradientProgressBar(fraction, Modifier.padding(top = 6.dp))
        Text(comic.readingStatus(), style = MaterialTheme.typography.labelMedium, color = ComicVerse.TextoSecundario)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(onClick = onRead, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Text(
                    when {
                        fraction <= 0f -> "Empezar"
                        fraction >= 1f -> "Releer"
                        else -> "Continuar leyendo"
                    }
                )
            }
            BevelOutlinedButton(onClick = onDetails) { Text("Ficha") }
        }
    }
}
