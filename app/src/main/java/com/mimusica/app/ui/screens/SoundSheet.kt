package com.mimusica.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.data.CROSSFADE_MAX_SEC
import com.mimusica.app.data.EQ_BANDS_HZ
import com.mimusica.app.data.EQ_BAND_LABELS
import com.mimusica.app.data.EQ_MAX_DB
import com.mimusica.app.data.EqPreset
import com.mimusica.app.data.LibraryStore
import com.mimusica.app.playback.SoundEngine
import com.mimusica.app.ui.theme.Nocturne
import kotlin.math.roundToInt

/** Resumen corto para la fila de Ajustes. */
fun soundSummary(): String {
    val parts = buildList {
        add(if (LibraryStore.eqEnabled) "EQ ${LibraryStore.eqPreset.label}" else "EQ apagado")
        if (LibraryStore.crossfadeSec > 0) add("Crossfade ${LibraryStore.crossfadeSec} s")
        if (LibraryStore.normalizeVolume) add("Volumen parejo")
    }
    return parts.joinToString("  •  ")
}

/**
 * Hoja "Sonido": ecualizador (presets y 5 bandas), crossfade y normalizar volumen.
 * Todo se aplica al instante mientras suena (el servicio escucha estos ajustes).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Nocturne.Surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            Text("Sonido", color = Nocturne.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Se aplica al instante a todo lo que suena", color = Nocturne.TextMuted, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))

            EqualizerCard()
            Spacer(Modifier.height(12.dp))
            CrossfadeCard()
            Spacer(Modifier.height(12.dp))
            NormalizeCard()
        }
    }
}

// ---------------- Ecualizador ----------------

@Composable
private fun EqualizerCard() {
    val on = LibraryStore.eqEnabled
    val gains = LibraryStore.eqGains
    val dim by animateFloatAsState(if (on) 1f else 0.45f, label = "eqDim")

    Card {
        CardHeader(Icons.Rounded.Equalizer, "Ecualizador", if (on) LibraryStore.eqPreset.label else "Apagado") {
            NocturneSwitch(on) { LibraryStore.changeEqEnabled(it) }
        }
        Spacer(Modifier.height(14.dp))

        Column(Modifier.alpha(dim)) {
            EqCurve(gains, Modifier.fillMaxWidth().height(70.dp))
            Spacer(Modifier.height(14.dp))

            // Presets: tocar uno lo activa (y enciende el ecualizador si estaba apagado).
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EqPreset.entries) { preset ->
                    val selected = preset == LibraryStore.eqPreset
                    Text(
                        preset.label,
                        color = if (selected) Color.White else Nocturne.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier
                            .clip(CircleShape)
                            .then(
                                if (selected) Modifier.background(Nocturne.Accent)
                                else Modifier.background(Nocturne.SurfaceHigh),
                            )
                            .clickable {
                                LibraryStore.changeEqPreset(preset)
                                if (!on) LibraryStore.changeEqEnabled(true)
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))

            // Bandas: mover una pasa a Personalizado.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                gains.forEachIndexed { band, db ->
                    BandSlider(
                        db = db,
                        label = EQ_BAND_LABELS[band],
                        hz = EQ_BANDS_HZ[band],
                        modifier = Modifier.weight(1f),
                    ) { value ->
                        LibraryStore.changeEqBand(band, value)
                        if (!LibraryStore.eqEnabled) LibraryStore.changeEqEnabled(true)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .align(Alignment.End)
                    .clip(CircleShape)
                    .clickable { LibraryStore.changeEqPreset(EqPreset.Flat) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.RestartAlt, null, tint = Nocturne.Cyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Restablecer", color = Nocturne.Cyan, fontSize = 13.sp)
            }
        }
    }
}

/** Curva del ecualizador: línea con degradado y un relleno suave, con la línea de 0 dB de guía. */
@Composable
private fun EqCurve(gains: List<Float>, modifier: Modifier) {
    val animated = gains.mapIndexed { i, g ->
        animateFloatAsState(g, label = "eqCurve$i").value
    }
    val guide = Nocturne.SurfaceHigher
    val purple = Nocturne.Purple
    val cyan = Nocturne.Cyan
    Canvas(modifier.clip(RoundedCornerShape(14.dp)).background(Nocturne.SurfaceHigh.copy(alpha = 0.5f))) {
        val pad = 10.dp.toPx()
        val w = size.width - pad * 2
        val h = size.height - pad * 2
        fun y(db: Float) = pad + h / 2 - db / EQ_MAX_DB * (h / 2)
        drawLine(guide, Offset(pad, pad + h / 2), Offset(pad + w, pad + h / 2), strokeWidth = 1.dp.toPx())

        val points = animated.mapIndexed { i, db -> Offset(pad + w * i / (animated.size - 1), y(db)) }
        val line = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                val mid = (a.x + b.x) / 2
                cubicTo(mid, a.y, mid, b.y, b.x, b.y)
            }
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(points.last().x, pad + h / 2)
            lineTo(points.first().x, pad + h / 2)
            close()
        }
        drawPath(fill, Brush.horizontalGradient(listOf(purple.copy(alpha = 0.25f), cyan.copy(alpha = 0.25f))))
        drawPath(
            line, Brush.horizontalGradient(listOf(purple, cyan)),
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
        )
        points.forEach { drawCircle(Color.White, 3.5.dp.toPx(), it) }
    }
}

/** Barra vertical para una banda: se arrastra o se toca; el relleno sale desde 0 dB. */
@Composable
private fun BandSlider(db: Float, label: String, hz: Int, modifier: Modifier, onChange: (Float) -> Unit) {
    val track = Nocturne.SurfaceHigh
    // Los gestos viven mientras dure el arrastre: así siempre llaman a la versión más nueva.
    val change by rememberUpdatedState(onChange)
    val text = if (db.roundToInt() > 0) "+${db.roundToInt()}" else "${db.roundToInt()}"
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$text dB", color = Nocturne.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .width(36.dp)
                .height(150.dp)
                .pointerInput(Unit) {
                    fun toDb(y: Float) = ((0.5f - y / size.height) * 2 * EQ_MAX_DB)
                        .coerceIn(-EQ_MAX_DB, EQ_MAX_DB).roundToInt().toFloat()
                    detectTapGestures { change(toDb(it.y)) }
                }
                .pointerInput(Unit) {
                    fun toDb(y: Float) = ((0.5f - y / size.height) * 2 * EQ_MAX_DB)
                        .coerceIn(-EQ_MAX_DB, EQ_MAX_DB).roundToInt().toFloat()
                    detectVerticalDragGestures { pointer, _ ->
                        pointer.consume()
                        change(toDb(pointer.position.y))
                    }
                },
        ) {
            Canvas(Modifier.matchParentSize()) {
                val barW = 6.dp.toPx()
                val x = (size.width - barW) / 2
                val mid = size.height / 2
                drawRoundRect(track, Offset(x, 0f), Size(barW, size.height), CornerRadius(barW / 2))
                val y = mid - db / EQ_MAX_DB * mid
                val top = minOf(y, mid)
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color(0xFF9A7BFA), Color(0xFF55C8F2))),
                    Offset(x, top), Size(barW, kotlin.math.abs(y - mid).coerceAtLeast(1f)), CornerRadius(barW / 2),
                )
                drawCircle(Color.White, 9.dp.toPx(), Offset(size.width / 2, y))
                drawCircle(Color(0xFF8B7CF6), 4.dp.toPx(), Offset(size.width / 2, y))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Nocturne.TextSecondary, fontSize = 10.sp, maxLines = 1)
        Text(
            if (hz >= 1000) "${if (hz % 1000 == 0) hz / 1000 else hz / 1000f} kHz" else "$hz Hz",
            color = Nocturne.TextMuted, fontSize = 10.sp,
        )
    }
}

// ---------------- Crossfade ----------------

@Composable
private fun CrossfadeCard() {
    val sec = LibraryStore.crossfadeSec
    Card {
        CardHeader(
            Icons.Rounded.Layers, "Crossfade",
            if (sec == 0) "Desactivado: cada canción termina antes de que empiece la otra"
            else "Las canciones se funden durante $sec segundo${if (sec == 1) "" else "s"}",
        ) {
            Text(
                if (sec == 0) "No" else "$sec s",
                color = if (sec == 0) Nocturne.TextMuted else Nocturne.Cyan,
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            )
        }
        Slider(
            value = sec.toFloat(),
            onValueChange = { LibraryStore.changeCrossfade(it.roundToInt()) },
            valueRange = 0f..CROSSFADE_MAX_SEC.toFloat(),
            steps = CROSSFADE_MAX_SEC - 1,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Nocturne.Purple,
                inactiveTrackColor = Nocturne.SurfaceHigher,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("0 s", color = Nocturne.TextMuted, fontSize = 11.sp)
            Text("$CROSSFADE_MAX_SEC s", color = Nocturne.TextMuted, fontSize = 11.sp)
        }
    }
}

// ---------------- Normalizar ----------------

@Composable
private fun NormalizeCard() {
    val supported = SoundEngine.canNormalize
    Card {
        CardHeader(
            Icons.Rounded.VolumeUp, "Normalizar volumen",
            if (supported) "Todas las canciones suenan a un volumen parecido, sin saltos bruscos"
            else "Necesita Android 9 o superior",
        ) {
            NocturneSwitch(LibraryStore.normalizeVolume && supported, enabled = supported) {
                LibraryStore.changeNormalize(it)
            }
        }
    }
}

// ---------------- Piezas comunes ----------------

@Composable
internal fun Card(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Nocturne.Background)
            .padding(16.dp),
        content = content,
    )
}

@Composable
internal fun CardHeader(icon: ImageVector, title: String, subtitle: String, trailing: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Nocturne.Accent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Nocturne.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Nocturne.TextSecondary, fontSize = 12.sp)
        }
        Spacer(Modifier.width(10.dp))
        trailing()
    }
}

@Composable
internal fun NocturneSwitch(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedTrackColor = Nocturne.Purple,
            checkedThumbColor = Color.White,
            uncheckedTrackColor = Nocturne.SurfaceHigher,
        ),
    )
}
