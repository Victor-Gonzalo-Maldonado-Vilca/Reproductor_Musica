package com.mimusica.app.ui.components

import kotlinx.coroutines.delay
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mimusica.app.data.ArtworkBase
import com.mimusica.app.data.ArtworkEffect
import com.mimusica.app.data.Song
import com.mimusica.app.ui.theme.Nocturne
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Carátula de "Ahora suena": portada o disco, con los efectos que el usuario elija. */
@Composable
fun AnimatedArtwork(
    song: Song?,
    size: Dp,
    playing: Boolean,
    progress: Float,
    base: ArtworkBase,
    effects: Set<ArtworkEffect>,
) {
    // Un efecto se dibuja si el usuario lo activó Y la forma actual lo permite
    fun on(effect: ArtworkEffect) = effect in effects && base in effect.shapes

    val spin = on(ArtworkEffect.Spin)
    val rotation = remember { Animatable(0f) }
    val pulse = on(ArtworkEffect.Pulse)
    val scale by animateFloatAsState(
        targetValue = if (pulse && !playing) 0.85f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "rebote",
    )
    val halo = on(ArtworkEffect.Halo)
    val glow by animateFloatAsState(
        targetValue = if (playing) 0.5f else 0f,
        animationSpec = tween(durationMillis = 600),
        label = "halo",
    )

    val ring = on(ArtworkEffect.Ring)
    val sweep by animateFloatAsState(
        targetValue = if (playing) 1f else 0f,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "anillo",
    )
    val showProgress = on(ArtworkEffect.Progress)
    // La posición puede pasarse un instante de la duración al terminar la canción.
    val songProgress = progress.coerceIn(0f, 1f)
    val arm = on(ArtworkEffect.Arm)
    val shine = on(ArtworkEffect.Shine)
    val bars = on(ArtworkEffect.Bars)
    val glowFx = on(ArtworkEffect.Glow)
    val border = on(ArtworkEffect.Border)
    // Con halo, anillos, brazo, luz o borde, la carátula se encoge para dejarles sitio alrededor.
    val inner = when {
        halo || ring || showProgress || arm -> size * 0.82f
        glowFx || border -> size * 0.86f
        else -> size
    }

    // Flotar: una fase que da vueltas sin parar mueve la inclinación en círculo. La fuerza
    // (tilt) baja a 0 en pausa para que la portada vuelva recta con suavidad, sin saltos.
    val float = on(ArtworkEffect.Tilt)
    val phase = remember { Animatable(0f) }
    val tilt by animateFloatAsState(
        targetValue = if (float && playing) 1f else 0f,
        animationSpec = tween(durationMillis = 800),
        label = "flotar",
    )
    LaunchedEffect(playing, float) {
        if (!playing || !float) return@LaunchedEffect
        while (true) {
            phase.animateTo(
                targetValue = phase.value + 2f * PI.toFloat(),
                animationSpec = tween(durationMillis = 7000, easing = LinearEasing),
            )
            phase.snapTo(phase.value % (2f * PI.toFloat()))
        }
    }

    LaunchedEffect(playing, spin) {
        // Sin música o sin el efecto, el disco se queda quieto en su ángulo actual.
        if (!playing || !spin) return@LaunchedEffect
        while (true) {
            rotation.animateTo(
                targetValue = rotation.value + 360f,
                animationSpec = tween(durationMillis = 8000, easing = LinearEasing),
            )
            rotation.snapTo(rotation.value % 360f)
        }
    }
    // Giro y rebote en una sola capa. La sombra va dentro para que siga a la carátula
    // (forma y tamaño) y no se quede grande detrás cuando se encoge.
    val shape = if (base == ArtworkBase.Vinyl) CircleShape else RoundedCornerShape(28.dp)
    val layer = Modifier
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            rotationZ = if (spin) rotation.value else 0f
            if (tilt > 0f) {
                rotationX = sin(phase.value) * 7f * tilt
                rotationY = cos(phase.value) * 7f * tilt
                translationY = sin(phase.value * 2f) * 4.dp.toPx() * tilt
                // Cámara más lejos: sin esto la inclinación 3D se ve exagerada y deformada.
                cameraDistance = 12f * density
            }
        }
        .shadow(48.dp, shape, ambientColor = Nocturne.Purple, spotColor = Nocturne.Cyan)
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (halo) {
            Canvas(Modifier.fillMaxSize()) {
                val radio = this.size.minDimension / 2f
                drawCircle(
                    brush = Brush.radialGradient(
                        0.7f to Nocturne.Cyan.copy(alpha = glow),
                        1f to Color.Transparent,
                        center = center,
                        radius = radio,
                    ),
                    radius = radio,
                )
            }
        }
        if (ring) {
            Canvas(Modifier.fillMaxSize()) {
                val r = this.size.minDimension / 2f * 0.9f
                val grosor = 6.dp.toPx()
                // 1. El aro completo, tenue
                drawCircle(
                    color = Nocturne.TextPrimary.copy(alpha = 0.12f),
                    radius = r,
                    style = Stroke(width = grosor),
                )
                // 2. Arco de color que se llena. Vacío no se dibuja: el extremo
                // redondeado dejaría un punto suelto arriba.
                if (sweep > 0f) {
                    drawArc(
                        brush = Brush.sweepGradient(listOf(Nocturne.Purple, Nocturne.Cyan, Nocturne.Purple)),
                        startAngle = -90f,
                        sweepAngle = 360f * sweep,
                        useCenter = false,
                        topLeft = Offset(center.x - r, center.y - r),
                        size = Size(r * 2, r * 2),
                        style = Stroke(width = grosor, cap = StrokeCap.Round),
                    )
                }
            }
        }
        if (showProgress) {
            Canvas(Modifier.fillMaxSize()) {
                val r = this.size.minDimension / 2f * 0.97f
                val grosor = 4.dp.toPx()
                drawCircle(
                    color = Nocturne.TextPrimary.copy(alpha = 0.15f),
                    radius = r,
                    style = Stroke(width = grosor),
                )
                if (songProgress > 0f) {
                    drawArc(
                        color = Nocturne.Purple,
                        startAngle = -90f,
                        sweepAngle = 360f * songProgress,
                        useCenter = false,
                        topLeft = Offset(center.x - r, center.y - r),
                        size = Size(r * 2, r * 2),
                        style = Stroke(width = grosor, cap = StrokeCap.Round),
                    )
                }
            }
        }
        if (glowFx) AmbientGlow(playing, inner)
        if (border) ProgressBorder(songProgress, inner)
        when (base) {
            ArtworkBase.Cover -> Box(layer.size(inner).clip(shape)) {
                Artwork(song, inner, corner = 28.dp, rankColors = true)
                if (shine) ShineOverlay(playing)
                if (bars) EqualizerOverlay(playing)
            }
            ArtworkBase.Vinyl -> VinylDisc(song, inner, layer)
        }
        if (arm) ToneArm(playing)
    }
}

// ---------------- Efectos de portada ----------------

/** Reflejo: una franja de luz cruza la portada en diagonal cada pocos segundos mientras suena. */
@Composable
private fun ShineOverlay(playing: Boolean) {
    val pass = remember { Animatable(-1f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        while (true) {
            delay(2_500)
            pass.snapTo(-0.4f)
            pass.animateTo(1.4f, tween(1_300, easing = FastOutSlowInEasing))
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val x = pass.value
        if (x <= -0.4f || x >= 1.4f) return@Canvas
        val w = this.size.width
        val h = this.size.height
        // Franja diagonal: los puntos con x + y = p forman una línea a 45°; p avanza de esquina a esquina.
        val p = x * (w + h)
        val band = w * 0.35f
        drawRect(
            Brush.linearGradient(
                0f to Color.Transparent,
                0.5f to Color.White.copy(alpha = 0.28f),
                1f to Color.Transparent,
                start = Offset((p - band) / 2, (p - band) / 2),
                end = Offset((p + band) / 2, (p + band) / 2),
            ),
        )
    }
}

/** Ecualizador: barras animadas sobre un degradado oscuro en la parte baja de la portada. */
@Composable
private fun EqualizerOverlay(playing: Boolean) {
    val level by animateFloatAsState(if (playing) 1f else 0f, tween(500), label = "ecualizador")
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        val start = withFrameNanos { it } - (time * 1e9f).toLong()
        while (true) withFrameNanos { time = (it - start) / 1e9f }
    }
    if (level <= 0f) return
    Canvas(Modifier.fillMaxSize()) {
        val w = this.size.width
        val h = this.size.height
        drawRect(
            Brush.verticalGradient(
                0.55f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.55f * level),
            ),
        )
        val count = 18
        val gap = w * 0.012f
        val area = w * 0.84f
        val barW = (area - gap * (count - 1)) / count
        val left = (w - area) / 2
        val maxH = h * 0.22f
        for (i in 0 until count) {
            // Dos ondas con velocidades distintas por barra: parece música, no un patrón repetido.
            val v = 0.5f + 0.3f * sin(time * (3.1f + i * 0.37f) + i * 1.7f) + 0.2f * sin(time * (5.3f + i * 0.21f) + i)
            val barH = maxH * (0.15f + 0.85f * v.coerceIn(0f, 1f)) * level
            val x = left + i * (barW + gap)
            drawRoundRect(
                Brush.verticalGradient(listOf(Nocturne.Cyan, Nocturne.Purple), startY = h * 0.92f - barH, endY = h * 0.92f),
                topLeft = Offset(x, h * 0.92f - barH),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2),
                alpha = 0.9f,
            )
        }
    }
}

/** Luz ambiental: un resplandor de color detrás de la portada que "respira" mientras suena. */
@Composable
private fun AmbientGlow(playing: Boolean, cover: Dp) {
    val level by animateFloatAsState(if (playing) 1f else 0.25f, tween(700), label = "luz")
    val breath = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        if (!playing) {
            breath.animateTo(0f, tween(600))
            return@LaunchedEffect
        }
        while (true) {
            breath.animateTo(1f, tween(2_200, easing = FastOutSlowInEasing))
            breath.animateTo(0f, tween(2_200, easing = FastOutSlowInEasing))
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val c = cover.toPx()
        val spread = (this.size.minDimension - c) / 2f * (0.75f + 0.25f * breath.value)
        val corner = 28.dp.toPx()
        // Capas cada vez más grandes y transparentes: un difuminado sin necesitar blur (Android 12+).
        val steps = 10
        for (k in steps downTo 1) {
            val grow = spread * k / steps
            val alpha = (0.07f + 0.05f * breath.value) * level * (1f - k / (steps + 1f))
            drawRoundRect(
                Brush.linearGradient(
                    listOf(Nocturne.Purple, Nocturne.Cyan),
                    start = Offset.Zero, end = Offset(this.size.width, this.size.height),
                ),
                topLeft = Offset(center.x - c / 2 - grow, center.y - c / 2 - grow),
                size = Size(c + grow * 2, c + grow * 2),
                cornerRadius = CornerRadius(corner + grow),
                alpha = alpha.coerceIn(0f, 1f),
            )
        }
    }
}

/** Borde de progreso: el avance de la canción recorre el contorno redondeado de la portada. */
@Composable
private fun ProgressBorder(progress: Float, cover: Dp) {
    Canvas(Modifier.fillMaxSize()) {
        val stroke = 4.dp.toPx()
        val c = cover.toPx()
        val half = c / 2 + (this.size.minDimension - c) / 4 // a medio camino entre portada y borde
        val r = 28.dp.toPx() + (half - c / 2)
        val l = center.x - half
        val t = center.y - half
        val rr = center.x + half
        val b = center.y + half
        drawRoundRect(
            Nocturne.TextPrimary.copy(alpha = 0.12f), topLeft = Offset(l, t), size = Size(half * 2, half * 2),
            cornerRadius = CornerRadius(r), style = Stroke(stroke),
        )
        if (progress <= 0f) return@Canvas
        // Contorno empezando arriba al centro y en sentido horario, como el anillo del vinilo.
        val outline = Path().apply {
            moveTo(center.x, t)
            lineTo(rr - r, t)
            arcTo(Rect(rr - 2 * r, t, rr, t + 2 * r), -90f, 90f, false)
            lineTo(rr, b - r)
            arcTo(Rect(rr - 2 * r, b - 2 * r, rr, b), 0f, 90f, false)
            lineTo(l + r, b)
            arcTo(Rect(l, b - 2 * r, l + 2 * r, b), 90f, 90f, false)
            lineTo(l, t + r)
            arcTo(Rect(l, t, l + 2 * r, t + 2 * r), 180f, 90f, false)
            lineTo(center.x, t)
        }
        val measure = PathMeasure().apply { setPath(outline, false) }
        val done = Path()
        measure.getSegment(0f, measure.length * progress, done, true)
        drawPath(
            done,
            Brush.linearGradient(listOf(Nocturne.Purple, Nocturne.Cyan), start = Offset(l, t), end = Offset(rr, b)),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

// ---------------- Efecto de vinilo ----------------

/** Brazo del tocadiscos: baja sobre el disco al reproducir y se aparta en pausa. */
@Composable
private fun ToneArm(playing: Boolean) {
    val angle by animateFloatAsState(
        if (playing) 18f else 0f,
        tween(800, easing = FastOutSlowInEasing),
        label = "brazo",
    )
    Canvas(Modifier.fillMaxSize()) {
        val w = this.size.minDimension
        val pivot = Offset(w * 0.92f, w * 0.08f)
        val length = w * 0.6f
        rotate(angle, pivot) {
            val metal = Brush.linearGradient(listOf(Color(0xFFE6E6EE), Color(0xFF8C8C99)))
            // Contrapeso detrás del eje
            drawRoundRect(
                Color(0xFF3A3A46), topLeft = Offset(pivot.x - w * 0.03f, pivot.y - w * 0.075f),
                size = Size(w * 0.06f, w * 0.05f), cornerRadius = CornerRadius(w * 0.01f),
            )
            // Varilla: recta y con un pequeño quiebre hacia el disco al final
            val bend = Offset(pivot.x, pivot.y + length * 0.78f)
            val tip = Offset(pivot.x - length * 0.1f, pivot.y + length)
            drawLine(metal, pivot, bend, strokeWidth = w * 0.016f, cap = StrokeCap.Round)
            drawLine(metal, bend, tip, strokeWidth = w * 0.016f, cap = StrokeCap.Round)
            // Cápsula (la cabeza con la aguja)
            rotate(18f, tip) {
                drawRoundRect(
                    Color(0xFF2A2A34), topLeft = Offset(tip.x - w * 0.025f, tip.y - w * 0.015f),
                    size = Size(w * 0.05f, w * 0.075f), cornerRadius = CornerRadius(w * 0.008f),
                )
                drawRoundRect(
                    Nocturne.Purple, topLeft = Offset(tip.x - w * 0.025f, tip.y - w * 0.015f),
                    size = Size(w * 0.05f, w * 0.012f), cornerRadius = CornerRadius(w * 0.006f),
                )
            }
            // Eje
            drawCircle(Color(0xFF2A2A34), radius = w * 0.055f, center = pivot)
            drawCircle(metal, radius = w * 0.032f, center = pivot)
        }
    }
}

/** Parte del disco que ocupa la etiqueta (la carátula del centro). */
private const val LABEL_RATIO = 0.6f

/** Disco de vinilo: negro con surcos y la carátula como etiqueta en el centro. */
@Composable
private fun VinylDisc(song: Song?, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(CircleShape).background(Color(0xFF0B0B10)),
        contentAlignment = Alignment.Center,
    ) {
        // Surcos: repartidos entre el borde de la etiqueta y el del disco,
        // así siguen viéndose aunque cambie el tamaño de la etiqueta.
        Canvas(Modifier.fillMaxSize()) {
            val radio = this.size.minDimension / 2f
            for (k in 1..3) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.06f),
                    radius = radio * (LABEL_RATIO + (1f - LABEL_RATIO) * k / 4f),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }
        // Etiqueta: la carátula, pequeña y redonda
        val label = size * LABEL_RATIO
        Artwork(song, label, corner = label / 2, rankColors = true)
        // Agujero central
        Box(Modifier.size(size * 0.04f).clip(CircleShape).background(Nocturne.Background))
    }
}
