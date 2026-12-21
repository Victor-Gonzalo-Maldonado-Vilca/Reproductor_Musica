package com.mimusica.app.ui.screens

import com.mimusica.app.data.isOnline
import com.mimusica.app.data.OnlineStorage
import com.mimusica.app.data.isPending
import com.mimusica.app.data.driveId
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.data.Collection
import com.mimusica.app.data.LibraryStore
import com.mimusica.app.data.MusicRepository
import com.mimusica.app.playback.PlayerController
import com.mimusica.app.data.Song
import com.mimusica.app.ui.components.Artwork
import com.mimusica.app.ui.theme.Nocturne

@Composable
private fun SheetRow(
    icon: ImageVector, label: String, tint: Color = Nocturne.TextPrimary, onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(18.dp))
        Text(label, color = tint, fontSize = 16.sp)
    }
}

/**
 * Menú "⋮" de una canción. Ordenado por uso: Me gusta en el encabezado, las acciones de
 * reproducción como accesos rápidos, después navegación y al final lo que modifica el archivo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongOptionsSheet(
    song: Song,
    fromPlaylistId: Long?,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onSpeed: () -> Unit,
    /** La velocidad es del reproductor (afecta a todo): solo se ofrece para la canción que suena. */
    canChangeSpeed: Boolean,
    onAddToPlaylist: () -> Unit,
    onRemoveFromPlaylist: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpen: (Collection) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Nocturne.Surface) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(bottom = 8.dp)
        ) {
            // ---------- Encabezado: canción + Me gusta ----------
            Row(
                Modifier.padding(start = 24.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Artwork(song, 56.dp, corner = 12.dp, rankColors = true)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        song.title, color = Nocturne.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${song.artist}  •  ${song.format}", color = Nocturne.TextSecondary, fontSize = 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                val fav = LibraryStore.isFavorite(song.id)
                Icon(
                    if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    if (fav) "Quitar de Me gusta" else "Agregar a Me gusta",
                    tint = if (fav) Nocturne.Lavender else Nocturne.TextSecondary,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onToggleFavorite)
                        .padding(12.dp).size(24.dp),
                )
            }

            // ---------- Accesos rápidos ----------
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickAction(Icons.AutoMirrored.Rounded.PlaylistPlay, "Siguiente", Modifier.weight(1f)) { onPlayNext(); onDismiss() }
                QuickAction(Icons.AutoMirrored.Rounded.QueueMusic, "A la cola", Modifier.weight(1f)) { onAddToQueue(); onDismiss() }
                QuickAction(Icons.AutoMirrored.Rounded.PlaylistAdd, "Playlist", Modifier.weight(1f)) { onAddToPlaylist() }
                if (canChangeSpeed) QuickAction(Icons.Rounded.Speed, "Velocidad", Modifier.weight(1f)) { onSpeed() }
            }
            Spacer(Modifier.height(10.dp))

            // ---------- Navegación ----------
            if (song.isOnline) {
                // Descargar al teléfono: queda como una canción más de tu biblioteca.
                when {
                    OnlineStorage.isDownloaded(song) ->
                        SheetRow(Icons.Rounded.DownloadDone, "Ya está en tu teléfono (Descargas/Nocturne)", tint = Nocturne.Cyan) { onDismiss() }
                    OnlineStorage.isQueued(song) -> {
                        val pct = if (OnlineStorage.queue.firstOrNull() == song.driveId) " ${(OnlineStorage.progress * 100).toInt()}%" else ""
                        SheetRow(Icons.Rounded.Close, "Descargando…$pct  (tocar para cancelar)") {
                            OnlineStorage.cancelDownload(song); onDismiss()
                        }
                    }
                    else -> SheetRow(Icons.Rounded.Download, "Descargar al teléfono") {
                        OnlineStorage.download(listOf(song)); onDismiss()
                    }
                }
                SheetRow(Icons.Rounded.Album, "Ir al álbum") { onOpen(Collection.OnlineAlbum(song.album)); onDismiss() }
                SheetRow(Icons.Rounded.Person, "Ir al artista") { onOpen(Collection.OnlineArtist(song.artist)); onDismiss() }
                // Sin modo administrador se guarda en la app; con él, dentro del archivo de Drive.
                SheetRow(Icons.Rounded.Edit, if (song.isPending) "Completar información" else "Editar información") { onEdit() }
                // Solo el administrador: la manda a la papelera de tu Drive.
                if (com.mimusica.app.data.DriveAccount.adminMode) {
                    SheetRow(Icons.Rounded.DeleteOutline, "Eliminar de tu Drive", tint = Nocturne.Danger) { onDelete() }
                }
            } else if (song.isWhatsApp) {
                // Los audios de WhatsApp no tienen álbum ni artista reales: llevamos a su sección.
                SheetRow(Icons.Rounded.Share, "Ir a Audios de WhatsApp") { onOpen(Collection.WhatsApp); onDismiss() }
            } else {
                SheetRow(Icons.Rounded.Album, "Ir al álbum") { onOpen(Collection.AlbumOf(song.albumId)); onDismiss() }
                SheetRow(Icons.Rounded.Person, "Ir al artista") { onOpen(Collection.ArtistOf(song.artist)); onDismiss() }
            }
            if (fromPlaylistId != null) {
                SheetRow(Icons.Rounded.RemoveCircleOutline, "Quitar de esta playlist") { onRemoveFromPlaylist(); onDismiss() }
            }

            // ---------- Archivo ----------
            // Las canciones online viven en Drive: se editan o borran allá, no desde el teléfono.
            if (!song.isOnline) {
                HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 6.dp), color = Nocturne.SurfaceHigher)
                // Los audios de WhatsApp (.opus) no tienen etiquetas que editar.
                if (!song.isWhatsApp) {
                    SheetRow(Icons.Rounded.Edit, "Editar información") { onEdit() }
                }
                SheetRow(Icons.Rounded.DeleteOutline, "Eliminar del dispositivo", tint = Nocturne.Danger) { onDelete() }
            }
        }
    }
}

/** Botón cuadrado con ícono y texto corto, para las acciones más usadas del menú. */
@Composable
private fun QuickAction(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Nocturne.SurfaceHigh)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = Nocturne.TextPrimary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, color = Nocturne.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Elegir a qué playlist agregar una o varias canciones. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(songIds: List<Long>, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var creating by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Nocturne.Surface) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            Text(
                "Agregar a playlist",
                color = Nocturne.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            SheetRow(Icons.Rounded.Add, "Nueva playlist", tint = Nocturne.Cyan) { creating = true }
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(LibraryStore.playlists, key = { it.id }) { p ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                LibraryStore.addToPlaylist(p.id, songIds)
                                onDone("Agregado a ${p.name}")
                            }
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Artwork(
                            p.songIds.firstOrNull()
                                ?.let { com.mimusica.app.data.MusicRepository.song(it) },
                            44.dp,
                            corner = 8.dp
                        )
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(p.name, color = Nocturne.TextPrimary, fontSize = 16.sp)
                            Text(
                                "${p.songIds.size} canciones",
                                color = Nocturne.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }
    if (creating) {
        NewPlaylistDialog(onDismiss = { creating = false }) { name ->
            LibraryStore.createPlaylist(name, songIds)
            creating = false
            onDone("Playlist \"$name\" creada")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsSheet(songs: List<Song>, onDismiss: () -> Unit, onPlay: (List<Song>, Int) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Nocturne.Surface) {
        val (songNewsList, whatsappNewsList) = songs.partition { !it.isWhatsApp }
        var showWhatsApp by remember { mutableStateOf(songNewsList.isEmpty()) }
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            Row(
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = Nocturne.Cyan,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    "Novedades",
                    color = Nocturne.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Nocturne.SurfaceHigh)
                    .padding(4.dp),
            ) {
                listOf(
                    "Canciones (${songNewsList.size})" to false,
                    "WhatsApp (${whatsappNewsList.size})" to true
                ).forEach { (label, isWhatsApp) ->
                    val selected = showWhatsApp == isWhatsApp
                    val icon = if (isWhatsApp) Icons.Rounded.Share else Icons.Rounded.MusicNote
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) Nocturne.SurfaceHigher else Color.Transparent)
                            .clickable { showWhatsApp = isWhatsApp }
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = if (selected) Nocturne.Cyan else Nocturne.TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            label,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (selected) Nocturne.TextPrimary else Nocturne.TextSecondary,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }

                }
            }
            val visible = if (showWhatsApp) whatsappNewsList else songNewsList
            if (visible.isNotEmpty()) {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    itemsIndexed(visible) { index, song ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onPlay(visible, index)
                                }
                                .padding(horizontal = 24.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Artwork(song, 44.dp, corner = 8.dp, rankColors = true)
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(
                                    song.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = Nocturne.TextPrimary,
                                    fontSize = 16.sp
                                )
                                Text(
                                    song.artist,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = Nocturne.TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = if (showWhatsApp) "No hay ningún audio disponible" else "No hay ninguna canción disponible",
                    color = Nocturne.TextSecondary,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
                )
            }
        }
    }
}

/** Opciones del temporizador para dormir. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(onDismiss: () -> Unit, onChosen: (String) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Nocturne.Surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            Row(
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.Bedtime,
                    null,
                    tint = Nocturne.Lavender,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    "Temporizador",
                    color = Nocturne.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                "La música se pausará sola, aunque apagues la pantalla.",
                color = Nocturne.TextSecondary, fontSize = 14.sp,
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 8.dp),
            )
            listOf(15, 30, 45, 60).forEach { min ->
                SheetRow(Icons.Rounded.Timer, "$min minutos") {
                    PlayerController.setSleepTimer(min)
                    onChosen("La música se pausará en $min minutos")
                }
            }
            SheetRow(Icons.Rounded.Bedtime, "Al terminar la canción") {
                PlayerController.sleepAtEndOfCurrentSong()
                onChosen("La música se pausará al terminar esta canción")
            }
            if (PlayerController.sleepTimerActive) {
                SheetRow(
                    Icons.Rounded.TimerOff,
                    "Desactivar temporizador",
                    tint = Nocturne.Danger
                ) {
                    PlayerController.cancelSleepTimer()
                    onChosen("Temporizador desactivado")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeedSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Nocturne.Surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            Row(
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.Speed,
                    null,
                    tint = Nocturne.Lavender,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    "Velocidad",
                    color = Nocturne.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                "Se aplica a todas las canciones",
                color = Nocturne.TextSecondary, fontSize = 14.sp,
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 8.dp),
            )
            listOf(0.25f, 0.75f, 1f, 1.5f, 2f).forEach { s ->
                SheetRow(Icons.Rounded.Speed, if (s % 1 == 0f) "${s.toInt()}x" else "${s}x") {
                    PlayerController.updateSpeed(s)
                    onDismiss()
                }
            }
        }
    }
}

/** Buscar canciones de la biblioteca y agregarlas a una playlist (solo muestra las que aún no tiene). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSongsSheet(playlistId: Long, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val playlist = LibraryStore.playlist(playlistId) ?: return
    var query by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<Long>() }
    val inPlaylist = playlist.songIds.toSet()
    val candidates = MusicRepository.songs.filter { it.id !in inPlaylist }
    val visible = query.trim().lowercase().let { q ->
        if (q.isEmpty()) candidates
        else candidates.filter { q in it.title.lowercase() || q in it.artist.lowercase() || q in it.album.lowercase() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Nocturne.Surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            Text(
                "Agregar a ${playlist.name}",
                color = Nocturne.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Nocturne.TextSecondary) },
                placeholder = { Text("Buscar canción o artista", color = Nocturne.TextMuted) },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Nocturne.Purple,
                    unfocusedBorderColor = Nocturne.SurfaceHigher,
                    focusedTextColor = Nocturne.TextPrimary,
                    unfocusedTextColor = Nocturne.TextPrimary,
                    cursorColor = Nocturne.Cyan,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
            )
            if (visible.isEmpty()) {
                Text(
                    if (candidates.isEmpty()) "Ya agregaste todas tus canciones a esta playlist." else "No hay resultados.",
                    color = Nocturne.TextSecondary, fontSize = 15.sp,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                )
            }
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(visible, key = { it.id }) { song ->
                    val checked = song.id in selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (checked) selected.remove(song.id) else selected.add(
                                    song.id
                                )
                            }
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Artwork(song, 44.dp, corner = 8.dp, rankColors = true)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                song.title,
                                color = if (checked) Nocturne.Lavender else Nocturne.TextPrimary,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                song.artist,
                                color = Nocturne.TextSecondary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            if (checked) "Seleccionada" else "Sin seleccionar",
                            tint = if (checked) Nocturne.Cyan else Nocturne.TextMuted,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
            val count = selected.size
            Text(
                if (count == 0) "Elige canciones" else "Agregar $count ${if (count == 1) "canción" else "canciones"}",
                color = if (count == 0) Nocturne.TextMuted else Color(0xFF1A1440),
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .then(
                        if (count == 0) Modifier.background(Nocturne.SurfaceHigh) else Modifier.background(
                            Nocturne.Accent
                        )
                    )
                    .clickable(enabled = count > 0) {
                        // Se agregan en el orden de la lista, no en el orden en que se tocaron.
                        LibraryStore.addToPlaylist(
                            playlistId,
                            candidates.map { it.id }.filter { it in selected })
                        onDone(if (count == 1) "1 canción agregada" else "$count canciones agregadas")
                    }
                    .padding(vertical = 14.dp),
            )
        }
    }
}

/** Crear playlist: el diálogo de nombre con ícono de playlist e ideas para elegir rápido. */
@Composable
fun NewPlaylistDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) = NameDialog(
    title = "Nueva playlist",
    initial = "",
    onDismiss = onDismiss,
    icon = Icons.AutoMirrored.Rounded.QueueMusic,
    subtitle = "Dale un nombre a tu colección",
    placeholder = "Mi playlist",
    confirmLabel = "Crear",
    suggestions = listOf("Para entrenar", "Relax", "De viaje", "Para estudiar", "Fiesta", "Noches"),
    onConfirm = onCreate,
)

/** Diálogo para escribir un nombre (playlist, tu nombre…) con el estilo de Nocturne. */
@Composable
fun NameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    icon: ImageVector = Icons.Rounded.Edit,
    subtitle: String? = null,
    placeholder: String = "Nombre",
    confirmLabel: String = "Guardar",
    suggestions: List<String> = emptyList(),
    maxLength: Int = 40,
    onConfirm: (String) -> Unit,
) {
    // El cursor empieza al final del texto (al renombrar se puede seguir escribiendo).
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val text = field.text
    val canSave = text.isNotBlank()
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val border by animateColorAsState(if (focused) Nocturne.Purple else Color.Transparent, label = "bordeNombre")
    fun confirm() { if (canSave) onConfirm(text.trim()) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Nocturne.Surface)
                .padding(22.dp),
        ) {
            // ---------- Encabezado ----------
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Nocturne.Accent),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, tint = Color(0xFF1A1440), modifier = Modifier.size(26.dp)) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, color = Nocturne.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    if (subtitle != null) Text(subtitle, color = Nocturne.TextSecondary, fontSize = 13.sp, lineHeight = 17.sp)
                }
            }
            Spacer(Modifier.height(20.dp))

            // ---------- Campo ----------
            BasicTextField(
                value = field,
                onValueChange = { field = if (it.text.length <= maxLength) it else field },
                singleLine = true,
                textStyle = TextStyle(color = Nocturne.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(Nocturne.Cyan),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { confirm() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .onFocusChanged { focused = it.isFocused },
                decorationBox = { inner ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Nocturne.SurfaceHigh)
                            .border(1.5.dp, border, RoundedCornerShape(16.dp))
                            .padding(horizontal = 16.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            if (text.isEmpty()) Text(placeholder, color = Nocturne.TextMuted, fontSize = 17.sp)
                            inner()
                        }
                        if (text.isNotEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                Icons.Rounded.Close, "Borrar", tint = Nocturne.TextMuted,
                                modifier = Modifier.size(20.dp).clip(CircleShape).clickable { field = TextFieldValue("") },
                            )
                        }
                    }
                },
            )
            Text(
                "${text.length}/$maxLength", color = Nocturne.TextMuted, fontSize = 12.sp,
                modifier = Modifier.align(Alignment.End).padding(top = 6.dp, end = 4.dp),
            )

            // ---------- Ideas (solo al crear) ----------
            if (suggestions.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.forEach { idea ->
                        val chosen = text == idea
                        Text(
                            idea, fontSize = 13.sp,
                            color = if (chosen) Nocturne.TextPrimary else Nocturne.TextSecondary,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (chosen) Nocturne.PurpleDim else Nocturne.SurfaceHigh)
                                .clickable { field = TextFieldValue(idea, TextRange(idea.length)) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(22.dp))

            // ---------- Botones ----------
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(Nocturne.SurfaceHigh)
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Cancelar", color = Nocturne.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                Box(
                    Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(if (canSave) Nocturne.Accent else SolidColor(Nocturne.SurfaceHigher))
                        .clickable(enabled = canSave) { confirm() }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        confirmLabel, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        color = if (canSave) Color(0xFF1A1440) else Nocturne.TextMuted,
                    )
                }
            }
        }
    }
    // Teclado abierto desde el principio.
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
fun ConfirmDialog(
    title: String, message: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Nocturne.Surface,
        title = { Text(title, color = Nocturne.TextPrimary) },
        text = { Text(message, color = Nocturne.TextSecondary) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    confirm, color = Nocturne.Danger
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    "Cancelar", color = Nocturne.TextSecondary
                )
            }
        },
    )
}

/** Pequeño recuadro informativo con el estilo de las tarjetas del diseño. */
@Composable
fun InfoCard(text: String, modifier: Modifier = Modifier) {
    Text(
        text, color = Nocturne.TextSecondary, fontSize = 15.sp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Nocturne.Surface)
            .padding(18.dp),
    )
}
