package com.mimusica.app.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.data.Lyrics
import com.mimusica.app.data.LyricsSource
import com.mimusica.app.data.LyricsStore
import com.mimusica.app.data.Song
import com.mimusica.app.playback.PlayerController
import com.mimusica.app.ui.theme.Nocturne
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Letra de [song]. Si está sincronizada, resalta la línea que suena, se desplaza sola y al tocar
 * una línea salta a ese momento. Si no hay letra, ofrece importar un archivo .lrc.
 */
@Composable
fun LyricsView(song: Song, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember(song.id) { mutableStateOf(true) }
    var lyrics by remember(song.id) { mutableStateOf<Lyrics?>(null) }
    var importError by remember(song.id) { mutableStateOf(false) }

    LaunchedEffect(song.id) {
        lyrics = LyricsStore.load(context, song)
        loading = false
    }

    // .lrc no tiene un tipo de archivo estándar: se deja elegir cualquiera y se valida al leerlo.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val imported = LyricsStore.import(context, song, uri)
            importError = imported == null
            if (imported != null) lyrics = imported
        }
    }
    fun importLrc() = picker.launch(arrayOf("*/*"))

    val current = lyrics
    Box(modifier) {
        when {
            loading -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(32.dp), color = Nocturne.Cyan)
            current == null -> NoLyrics(importError, ::importLrc, Modifier.align(Alignment.Center))
            else -> LyricsLines(current, ::importLrc) {
                scope.launch { lyrics = LyricsStore.removeImported(context, song) }
            }
        }
    }
}

@Composable
private fun LyricsLines(lyrics: Lyrics, onImport: () -> Unit, onRemoveImported: () -> Unit) {
    val playingThis = PlayerController.isPlaying
    // La barra de progreso se actualiza cada 0,5 s; para la letra se pide más seguido mientras se ve.
    LaunchedEffect(playingThis) {
        while (PlayerController.isPlaying) {
            PlayerController.tick()
            delay(150)
        }
    }
    val active = lyrics.currentIndex(PlayerController.positionMs)
    val listState = rememberLazyListState()

    // Lleva la línea actual a un tercio de la altura, salvo que el usuario esté desplazando a mano.
    LaunchedEffect(active) {
        if (active < 0 || listState.isScrollInProgress) return@LaunchedEffect
        val third = listState.layoutInfo.viewportSize.height / 3
        listState.animateScrollToItem(active, scrollOffset = -third)
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(lyrics.lines) { index, line ->
                val isActive = index == active
                val color by animateColorAsState(
                    when {
                        !lyrics.synced -> Nocturne.TextPrimary
                        isActive -> Nocturne.TextPrimary
                        index < active -> Nocturne.TextMuted
                        else -> Nocturne.TextSecondary
                    },
                    animationSpec = tween(300), label = "colorLinea",
                )
                val scale by animateFloatAsState(if (isActive) 1.06f else 1f, tween(300), label = "escalaLinea")
                Text(
                    line.text.ifBlank { "♪" },
                    color = color,
                    fontSize = if (lyrics.synced) 22.sp else 18.sp,
                    lineHeight = if (lyrics.synced) 30.sp else 26.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        }
                        .then(
                            if (lyrics.synced) Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                                PlayerController.seekTo(line.timeMs)
                            } else Modifier,
                        ),
                )
            }
        }
        // Pie: de dónde salió la letra y opciones.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                when (lyrics.source) {
                    LyricsSource.Imported -> "Letra importada"
                    LyricsSource.Sidecar -> "Letra del archivo .lrc"
                    LyricsSource.Embedded -> "Letra incluida en la canción"
                } + if (lyrics.synced) "  •  Toca una línea para ir a ella" else "",
                color = Nocturne.TextMuted, fontSize = 12.sp, modifier = Modifier.weight(1f),
            )
            if (lyrics.source == LyricsSource.Imported) {
                Text(
                    "Quitar", color = Nocturne.TextSecondary, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onRemoveImported).padding(8.dp),
                )
            }
            Text(
                "Cambiar", color = Nocturne.Cyan, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onImport).padding(8.dp),
            )
        }
    }
}

@Composable
private fun NoLyrics(importError: Boolean, onImport: () -> Unit, modifier: Modifier) {
    Column(modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.Lyrics, null, tint = Nocturne.TextMuted, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(12.dp))
        Text("Esta canción no tiene letra", color = Nocturne.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            if (importError) "Ese archivo no tiene una letra válida. Elige un archivo .lrc."
            else "Importa un archivo .lrc para verla sincronizada con la música.",
            color = Nocturne.TextSecondary, fontSize = 14.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier
                .clip(CircleShape)
                .background(Nocturne.Accent)
                .clickable(onClick = onImport)
                .padding(horizontal = 22.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.FileOpen, null, tint = androidx.compose.ui.graphics.Color(0xFF1A1440), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Importar .lrc", color = androidx.compose.ui.graphics.Color(0xFF1A1440), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
