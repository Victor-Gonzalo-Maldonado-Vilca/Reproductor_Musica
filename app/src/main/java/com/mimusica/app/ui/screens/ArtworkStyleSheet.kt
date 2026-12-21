package com.mimusica.app.ui.screens

import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.data.ArtworkBase
import com.mimusica.app.data.ArtworkEffect
import com.mimusica.app.data.LibraryStore
import com.mimusica.app.data.MusicRepository
import com.mimusica.app.playback.PlayerController
import com.mimusica.app.ui.components.AnimatedArtwork
import com.mimusica.app.ui.theme.Nocturne

/** Ícono de cada efecto (vive aquí y no en el enum para que los datos no dependan de la interfaz). */
private val ArtworkEffect.icon: ImageVector
    get() = when (this) {
        ArtworkEffect.Spin -> Icons.Rounded.Autorenew
        ArtworkEffect.Halo -> Icons.Rounded.Flare
        ArtworkEffect.Ring -> Icons.Rounded.DonutLarge
        ArtworkEffect.Progress -> Icons.Rounded.Timelapse
        ArtworkEffect.Tilt -> Icons.Rounded.Flip
        ArtworkEffect.Pulse -> Icons.Rounded.Animation
        ArtworkEffect.Arm -> Icons.Rounded.Straighten
        ArtworkEffect.Shine -> Icons.Rounded.AutoAwesome
        ArtworkEffect.Bars -> Icons.Rounded.Equalizer
        ArtworkEffect.Glow -> Icons.Rounded.WbSunny
        ArtworkEffect.Border -> Icons.Rounded.CropSquare
    }

private val ArtworkBase.icon: ImageVector
    get() = when (this) {
        ArtworkBase.Cover -> Icons.Rounded.Image
        ArtworkBase.Vinyl -> Icons.Rounded.Album
    }

/**
 * Personalizar la carátula de "Ahora suena": vista previa en vivo, forma (Portada/Vinilo) y
 * efectos en una cuadrícula. Así Ajustes solo necesita una fila, aunque se agreguen más efectos.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtworkStyleSheet(onDismiss: () -> Unit) {
    val base = LibraryStore.artworkBase
    val effects = LibraryStore.artworkEffects
    val available = ArtworkEffect.entries.filter { base in it.shapes }
    // La vista previa empieza "sonando"; el botón la pausa para ver los efectos de pausa (Rebote, Anillo).
    var previewPlaying by remember { mutableStateOf(true) }
    val song = PlayerController.currentSong ?: MusicRepository.songs.firstOrNull()
    val progress = if (PlayerController.currentSong != null && PlayerController.durationMs > 0) {
        PlayerController.positionMs.toFloat() / PlayerController.durationMs
    } else 0.4f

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
            Text("Carátula", color = Nocturne.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Así se verá en Ahora suena", color = Nocturne.TextMuted, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))

            // ---------- Vista previa ----------
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Nocturne.Background)
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedArtwork(song, 190.dp, previewPlaying, progress, base, effects)
                Row(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp)
                        .clip(CircleShape)
                        .background(Nocturne.SurfaceHigh)
                        .clickable { previewPlaying = !previewPlaying }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (previewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null,
                        tint = Nocturne.TextPrimary, modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (previewPlaying) "Sonando" else "En pausa", color = Nocturne.TextSecondary, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(20.dp))

            // ---------- Forma ----------
            Label("FORMA")
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Nocturne.SurfaceHigh)
                    .padding(4.dp),
            ) {
                ArtworkBase.entries.forEach { shape ->
                    val selected = shape == base
                    val bg by animateColorAsState(if (selected) Nocturne.SurfaceHigher else Color.Transparent, label = "forma")
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(bg)
                            .clickable { LibraryStore.setArtworkShape(shape) }
                            .padding(vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            shape.icon, null, modifier = Modifier.size(18.dp),
                            tint = if (selected) Nocturne.Cyan else Nocturne.TextSecondary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            shape.label, fontSize = 15.sp,
                            color = if (selected) Nocturne.TextPrimary else Nocturne.TextSecondary,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))

            // ---------- Efectos (solo los de la forma elegida) ----------
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("EFECTOS", Modifier.weight(1f))
                val active = available.count { it in effects }
                Text(
                    if (active == 0) "Ninguno activo" else "$active activo${if (active > 1) "s" else ""}",
                    color = Nocturne.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            available.chunked(2).forEach { pair ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    pair.forEach { effect ->
                        EffectTile(effect, effect in effects, Modifier.weight(1f).fillMaxHeight()) {
                            LibraryStore.toggleEffect(effect)
                        }
                    }
                    // Si quedan impares, un hueco para que la última no ocupe todo el ancho.
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(
        text, color = Nocturne.TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.2.sp, modifier = modifier.padding(bottom = 8.dp),
    )
}

/** Tarjeta de un efecto: tocarla lo activa o desactiva. Activa = borde morado y check. */
@Composable
private fun EffectTile(effect: ArtworkEffect, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) Nocturne.PurpleDim else Nocturne.SurfaceHigh, label = "fondoEfecto")
    val border by animateColorAsState(if (on) Nocturne.Purple else Color.Transparent, label = "bordeEfecto")
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.5.dp, border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(effect.icon, null, tint = if (on) Nocturne.Cyan else Nocturne.Lavender, modifier = Modifier.size(22.dp))
            Spacer(Modifier.weight(1f))
            if (on) Icon(Icons.Rounded.CheckCircle, "Activo", tint = Nocturne.Purple, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(effect.label, color = Nocturne.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(effect.description, color = Nocturne.TextSecondary, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}
