package com.comicreader.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Paleta y piezas de la identidad visual de ComicVerse. */
object ComicVerse {
    val Fondo = Color(0xFF0E0B14)
    val Tarjeta = Color(0xFF1A1424)
    val Fucsia = Color(0xFFFF2E88)
    val FucsiaOscuro = Color(0xFFD1146F)
    val Morado = Color(0xFF7B2FF7)
    val Texto = Color(0xFFF2EEF7)
    val TextoSecundario = Color(0xFFA79BB8)
    val Borde = Color(0xFF4A3A60)
    val Pista = Color(0xFF2A2038)
    val ChipActivo = Color(0xFF2A1530)

    /** Controles flotantes del lector: semitransparentes sobre la página. */
    val Flotante = Color(0xC71A1424)

    /** Degradado de marca (barras de progreso, detalles). */
    val Firma: Brush get() = Brush.horizontalGradient(listOf(Morado, Fucsia))

    /** Degradado del botón principal: algo más oscuro para que el texto blanco se lea bien. */
    val BotonPrincipal: Brush get() = Brush.horizontalGradient(listOf(Morado, FucsiaOscuro))

    /**
     * Color de brillo para la sombra y el halo de una portada, a partir de su
     * color semilla: se satura y aclara para que luzca sobre el fondo oscuro.
     */
    fun glow(seed: Int?): Color {
        if (seed == null) return Fucsia
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed, hsv)
        hsv[1] = hsv[1].coerceAtLeast(0.55f)
        hsv[2] = hsv[2].coerceAtLeast(0.85f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }
}

/** Esquinas biseladas en diagonal (arriba-izquierda y abajo-derecha), como una viñeta. */
fun bevel(cut: Dp): CornerBasedShape = CutCornerShape(topStart = cut, topEnd = 0.dp, bottomEnd = cut, bottomStart = 0.dp)

val BevelButtonShape: Shape = bevel(12.dp)

/** El único botón relleno de cada pantalla: degradado de marca con corte diagonal. */
@Composable
fun PrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = modifier
            .height(height)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(BevelButtonShape)
            .background(ComicVerse.BotonPrincipal)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = Color.White),
                onClick = onClick
            )
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(
            LocalContentColor provides Color.White,
            LocalTextStyle provides MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold)
        ) { content() }
    }
}

/** Botón secundario: solo contorno, con el mismo corte diagonal. */
@Composable
fun BevelOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = modifier
            .height(height)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(BevelButtonShape)
            .border(1.5.dp, ComicVerse.Borde, BevelButtonShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(
            LocalContentColor provides ComicVerse.Texto,
            LocalTextStyle provides MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp)
        ) { content() }
    }
}

/** Barra de progreso fina con el degradado de marca. */
@Composable
fun GradientProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp
) {
    val shape = RoundedCornerShape(height / 2)
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(ComicVerse.Pista)
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(shape)
                .background(ComicVerse.Firma)
        )
    }
}

/**
 * Título en una sola línea: si no cabe en el ancho disponible, reduce la letra
 * hasta que quepa (sin bajar de [minFontSize]), en vez de partir la palabra.
 */
@Composable
fun SingleLineTitle(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    minFontSize: TextUnit = 22.sp
) {
    var fontSize by remember(text, style) { mutableStateOf(style.fontSize) }
    var ready by remember(text, style) { mutableStateOf(false) }
    Text(
        text,
        style = style.copy(fontSize = fontSize, lineHeight = fontSize * 1.1f),
        maxLines = 1,
        softWrap = false,
        modifier = modifier.drawWithContent { if (ready) drawContent() },
        onTextLayout = { result ->
            if (result.didOverflowWidth && fontSize > minFontSize) {
                fontSize = fontSize * 0.92f
            } else {
                ready = true
            }
        }
    )
}
