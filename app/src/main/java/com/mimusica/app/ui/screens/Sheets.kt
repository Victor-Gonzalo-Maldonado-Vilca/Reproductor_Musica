package com.mimusica.app.ui.screens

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

/** Menú "⋮" de una canción. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongOptionsSheet(
    song: Song,
    fromPlaylistId: Long?,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onSpeed: () -> Unit,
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
                .padding(bottom = 12.dp)
        ) {
            Row(
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Artwork(song, 48.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        song.title,
                        color = Nocturne.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${song.artist}  •  ${song.format}",
                        color = Nocturne.TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            val fav = LibraryStore.isFavorite(song.id)
            SheetRow(
                if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                if (fav) "Quitar de Me gusta" else "Agregar a Me gusta",
                tint = if (fav) Nocturne.Lavender else Nocturne.TextPrimary,
            ) { LibraryStore.toggleFavorite(song.id); onDismiss() }
            SheetRow(
                Icons.AutoMirrored.Rounded.PlaylistPlay, "Reproducir a continuación"
            ) { onPlayNext(); onDismiss() }
            SheetRow(
                Icons.AutoMirrored.Rounded.QueueMusic, "Agregar a la cola"
            ) { onAddToQueue(); onDismiss() }
            SheetRow(
                Icons.AutoMirrored.Rounded.PlaylistAdd, "Agregar a una playlist"
            ) { onAddToPlaylist() }
            SheetRow(Icons.Rounded.Speed, "Velocidad") {
                onSpeed()
            }
            // Los audios de WhatsApp (.opus) no tienen etiquetas que editar.
            if (!song.isWhatsApp) {
                SheetRow(Icons.Rounded.Edit, "Editar información") { onEdit() }
            }
            if (fromPlaylistId != null) {
                SheetRow(
                    Icons.Rounded.RemoveCircleOutline,
                    "Quitar de esta playlist",
                    tint = Color(0xFFFF8A9A)
                ) {
                    onRemoveFromPlaylist(); onDismiss()
                }
            }
            if (song.isWhatsApp) {
                // Los audios de WhatsApp no tienen álbum ni artista reales: llevamos a su sección.
                SheetRow(
                    Icons.Rounded.Share, "Ir a Audios de WhatsApp"
                ) { onOpen(Collection.WhatsApp); onDismiss() }
            } else {
                SheetRow(
                    Icons.Rounded.Album, "Ir al álbum"
                ) { onOpen(Collection.AlbumOf(song.albumId)); onDismiss() }
                SheetRow(
                    Icons.Rounded.Person, "Ir al artista"
                ) { onOpen(Collection.ArtistOf(song.artist)); onDismiss() }
            }
            SheetRow(
                Icons.Rounded.DeleteOutline, "Eliminar del dispositivo", tint = Color(0xFFFF8A9A),
            ) { onDelete() }
        }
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
        NameDialog("Nueva playlist", "", onDismiss = { creating = false }) { name ->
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
                            Artwork(song, 44.dp, corner = 8.dp)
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
                    tint = Color(0xFFFF8A9A)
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
                        Artwork(song, 44.dp, corner = 8.dp)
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

/** Diálogo para escribir un nombre (crear o renombrar playlist). */
@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Nocturne.Surface,
        title = { Text(title, color = Nocturne.TextPrimary) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(60) },
                singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = {
                    if (text.isNotBlank()) onConfirm(
                        text
                    )
                }),
                placeholder = { Text("Nombre", color = Nocturne.TextMuted) },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Nocturne.Purple,
                    unfocusedBorderColor = Nocturne.SurfaceHigher,
                    focusedTextColor = Nocturne.TextPrimary,
                    unfocusedTextColor = Nocturne.TextPrimary,
                    cursorColor = Nocturne.Cyan,
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) {
                Text(
                    "Guardar", color = if (text.isNotBlank()) Nocturne.Cyan else Nocturne.TextMuted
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

/** Editar título, artista y álbum de una canción (se guardan dentro del archivo). */
@Composable
fun EditSongDialog(song: Song, onDismiss: () -> Unit, onSave: (title: String, artist: String, album: String) -> Unit) {
    // Los textos de relleno ("Artista desconocido"...) no son datos reales: se empieza vacío.
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(if (song.artist == "Artista desconocido") "" else song.artist) }
    var album by remember { mutableStateOf(if (song.album == "Álbum desconocido") "" else song.album) }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Nocturne.Purple,
        unfocusedBorderColor = Nocturne.SurfaceHigher,
        focusedTextColor = Nocturne.TextPrimary,
        unfocusedTextColor = Nocturne.TextPrimary,
        focusedLabelColor = Nocturne.Cyan,
        unfocusedLabelColor = Nocturne.TextSecondary,
        cursorColor = Nocturne.Cyan,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Nocturne.Surface,
        title = { Text("Editar información", color = Nocturne.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    Triple("Título", title) { v: String -> title = v },
                    Triple("Artista", artist) { v: String -> artist = v },
                    Triple("Álbum", album) { v: String -> album = v },
                ).forEach { (label, value, onChange) ->
                    OutlinedTextField(
                        value = value,
                        onValueChange = { onChange(it.take(120)) },
                        label = { Text(label) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = colors,
                    )
                }
                Text(
                    "Se guarda dentro del archivo, así que también se verá en otras apps.",
                    color = Nocturne.TextMuted, fontSize = 13.sp,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(title, artist, album) }, enabled = title.isNotBlank()) {
                Text("Guardar", color = if (title.isNotBlank()) Nocturne.Cyan else Nocturne.TextMuted)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = Nocturne.TextSecondary) }
        },
    )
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
                    confirm, color = Color(0xFFFF8A9A)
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
