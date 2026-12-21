package com.mimusica.app.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.data.Collection
import com.mimusica.app.data.DriveAccount
import com.mimusica.app.data.DriveAdmin
import com.mimusica.app.data.LibraryStore
import com.mimusica.app.data.OnlineMusic
import com.mimusica.app.data.OnlineState
import com.mimusica.app.data.OnlineStorage
import com.mimusica.app.data.isPending
import com.mimusica.app.data.Song
import com.mimusica.app.data.SortKey
import com.mimusica.app.data.sortedForLibrary
import com.mimusica.app.playback.PlayerController
import com.mimusica.app.ui.AppActions
import com.mimusica.app.ui.components.Artwork
import com.mimusica.app.ui.components.SectionTitle
import com.mimusica.app.ui.components.SongRow
import com.mimusica.app.ui.theme.Nocturne
import kotlinx.coroutines.launch
import java.text.Normalizer

/** Cada cuánto se vuelve a leer la carpeta sola al abrir la pestaña. */
private const val AUTO_REFRESH_MS = 10 * 60_000L

/** Criterios para ordenar "Todas las canciones" (el orden elegido se guarda como en Biblioteca). */
private val ONLINE_SORTS = listOf(SortKey.Recent, SortKey.Name, SortKey.Artist, SortKey.Album, SortKey.Duration, SortKey.Plays)
private const val SORT_KEY = "Online"

private fun String.norm() = Normalizer.normalize(lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

/**
 * Pestaña Online: tu música de Google Drive con su propio buscador, lo recién subido,
 * artistas, álbumes y todas las canciones. La conexión (enlace, actualizar, desconectar)
 * vive en el menú ⋮ para no estorbar.
 */
@Composable
fun OnlineScreen(actions: AppActions, contentPadding: PaddingValues) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    var askLink by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    // Filtro de "Todas las canciones": 0 = todas, 1 = descargadas, 2 = pendientes (sin artista).
    var filter by rememberSaveable { mutableStateOf(0) }

    // Si se desactiva el modo administrador estando en Pendientes, se vuelve a Todas.
    LaunchedEffect(DriveAccount.adminMode) { if (!DriveAccount.adminMode && filter == 2) filter = 0 }
    val state = OnlineMusic.state
    val all = OnlineMusic.songs
    val sort = LibraryStore.sortFor(SORT_KEY)
    val sorted = all.sortedForLibrary(sort).let { list ->
        when (filter) {
            2 -> list.filter { it.isPending }
            else -> list
        }
    }
    val q = query.trim().norm()

    LaunchedEffect(OnlineMusic.folderId) { OnlineMusic.refreshIfStale(AUTO_REFRESH_MS) }

    if (showSort) {
        SortSheet(ONLINE_SORTS, sort, onDismiss = { showSort = false }) { LibraryStore.changeSort(SORT_KEY, it) }
    }
    if (askLink) {
        NameDialog(
            "Carpeta de Google Drive", "", onDismiss = { askLink = false },
            icon = Icons.Rounded.Link,
            subtitle = "Pega el enlace de la carpeta compartida (\"Cualquier persona con el enlace\")",
            placeholder = "https://drive.google.com/drive/folders/…",
            confirmLabel = "Conectar", maxLength = 300,
        ) { text ->
            val id = OnlineMusic.parseFolderId(text)
            if (id == null) {
                actions.notify("Ese no parece un enlace de carpeta de Drive", Icons.Rounded.LinkOff)
            } else {
                askLink = false
                OnlineMusic.setFolder(id)
                scope.launch {
                    OnlineMusic.refresh()
                    if (OnlineMusic.state == OnlineState.Idle) {
                        actions.notify("Carpeta conectada · ${OnlineMusic.songs.size} canciones", Icons.Rounded.Cloud)
                    }
                }
            }
        }
    }
    if (confirmForget) {
        ConfirmDialog(
            title = "¿Desconectar la carpeta?",
            message = "Nocturne dejará de mostrar la música online. Tus archivos en Drive no se tocan.",
            confirm = "Desconectar",
            onDismiss = { confirmForget = false },
        ) {
            confirmForget = false
            OnlineMusic.forgetFolder()
        }
    }

    val connected = state != OnlineState.NoKey && state != OnlineState.NoFolder

    LazyColumn(contentPadding = contentPadding) {
        // ---------- Cabecera ----------
        item {
            Header(
                state = state,
                connected = connected,
                onRefresh = { scope.launch { OnlineMusic.refresh() } },
                onChange = { askLink = true },
                onForget = { confirmForget = true },
            )
        }

        when (state) {
            OnlineState.NoKey -> {
                item {
                    SetupCard(
                        Icons.Rounded.Key, "Falta la clave de Google Drive",
                        "Crea el archivo drive.properties con tu clave (DRIVE_API_KEY) en la carpeta del proyecto y vuelve a instalar la app.",
                    )
                }
                return@LazyColumn
            }
            OnlineState.NoFolder -> {
                item {
                    SetupCard(
                        Icons.Rounded.Cloud, "Tu música, por internet",
                        "Sube canciones a una carpeta de tu Google Drive, compártela con el enlace y pégalo aquí. " +
                            "Se escuchan sin ocupar espacio en el teléfono.",
                        button = "Pegar enlace de la carpeta",
                    ) { askLink = true }
                }
                return@LazyColumn
            }
            is OnlineState.Error -> item { ErrorBanner(state.message) { scope.launch { OnlineMusic.refresh() } } }
            else -> Unit
        }

        // ---------- Solo administrador: agregar canciones ----------
        if (DriveAccount.adminMode) {
            item { AddSongsButton(actions) }
        }

        if (all.isEmpty()) {
            item {
                InfoCard(
                    if (state == OnlineState.Loading) "Leyendo tu carpeta de Drive…"
                    else "La carpeta no tiene canciones. Sube archivos de música (MP3, FLAC, M4A…) a tu Drive.",
                    Modifier.padding(top = 8.dp),
                )
            }
            return@LazyColumn
        }

        // ---------- Buscador ----------
        item {
            TextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Buscar en tu nube", color = Nocturne.TextMuted, fontSize = 15.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Nocturne.TextSecondary) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.Close, "Borrar", tint = Nocturne.TextSecondary,
                            modifier = Modifier.clip(CircleShape).clickable { query = "" }.padding(8.dp),
                        )
                    }
                },
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Nocturne.Surface,
                    unfocusedContainerColor = Nocturne.Surface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = Nocturne.TextPrimary,
                    unfocusedTextColor = Nocturne.TextPrimary,
                    cursorColor = Nocturne.Cyan,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }

        if (q.isNotEmpty()) {
            // ---------- Resultados ----------
            val songs = sorted.filter { it.title.norm().contains(q) || it.artist.norm().contains(q) || it.album.norm().contains(q) }
            val artists = all.groupBy { it.artist }.filterKeys { it.norm().contains(q) }.toList().take(8)
            val albums = all.groupBy { it.album }.filterKeys { it.norm().contains(q) }.toList().take(8)
            if (artists.isNotEmpty()) {
                item { SectionTitle("Artistas", Modifier.padding(top = 20.dp, bottom = 6.dp)) }
                items(artists, key = { "ar" + it.first }) { (name, list) ->
                    ResultRow(list.first(), name, "Artista  •  ${count(list.size)}", circle = true) {
                        actions.openCollection(Collection.OnlineArtist(name))
                    }
                }
            }
            if (albums.isNotEmpty()) {
                item { SectionTitle("Álbumes", Modifier.padding(top = 20.dp, bottom = 6.dp)) }
                items(albums, key = { "al" + it.first }) { (name, list) ->
                    ResultRow(list.first(), name, "Álbum  •  ${list.first().artist}", circle = false) {
                        actions.openCollection(Collection.OnlineAlbum(name))
                    }
                }
            }
            item { SectionTitle("Canciones", Modifier.padding(top = 20.dp, bottom = 6.dp)) }
            if (songs.isEmpty()) item { InfoCard("Sin resultados para \"$query\" en tu nube.") }
            items(songs, key = { "s" + it.id }) { s ->
                OnlineSongRow(s, actions) { PlayerController.play(songs, songs.indexOf(s)) }
            }
            return@LazyColumn
        }

        // ---------- Recién subidas ----------
        val recent = all.sortedByDescending { it.dateAdded }.take(12)
        item { SectionTitle("Recién subidas", Modifier.padding(top = 20.dp, bottom = 10.dp)) }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(recent, key = { "rec" + it.id }) { s ->
                    CoverCard(s, s.title, s.artist, size = 140.dp) { PlayerController.play(recent, recent.indexOf(s)) }
                }
            }
        }

        // ---------- Artistas ----------
        val artists = all.groupBy { it.artist }.toList()
            .sortedByDescending { (_, list) -> list.sumOf { LibraryStore.playCounts[it.id] ?: 0 } * 1000 + list.size }
        if (artists.size > 1) {
            item { SectionTitle("Artistas", Modifier.padding(top = 24.dp, bottom = 10.dp)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(artists, key = { "art" + it.first }) { (name, list) ->
                        ArtistCircle(list.first(), name, count(list.size)) {
                            actions.openCollection(Collection.OnlineArtist(name))
                        }
                    }
                }
            }
        }

        // ---------- Álbumes ----------
        val albums = all.groupBy { it.album }.toList().sortedByDescending { (_, list) -> list.maxOf { it.dateAdded } }
        if (albums.size > 1) {
            item { SectionTitle("Álbumes", Modifier.padding(top = 24.dp, bottom = 10.dp)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(albums, key = { "alb" + it.first }) { (name, list) ->
                        CoverCard(list.first(), name, list.first().artist, size = 130.dp, rankColors = false) {
                            actions.openCollection(Collection.OnlineAlbum(name))
                        }
                    }
                }
            }
        }

        // ---------- Todas las canciones ----------
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 24.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Todas las canciones", color = Nocturne.TextPrimary, fontSize = 20.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                )
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp)).clickable { showSort = true }.padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.SwapVert, null, tint = Nocturne.Cyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(sort.key.label, color = Nocturne.TextSecondary, fontSize = 13.sp)
                }
            }
        }
        // Filtro: todas o las que aún no tienen artista.
        item {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip("Todas", filter == 0) { filter = 0 }
                val pending = all.count { it.isPending }
                // Solo el administrador ve los pendientes: es quien puede completarlos en Drive.
                if (DriveAccount.adminMode && (pending > 0 || filter == 2)) FilterChip("Pendientes  $pending", filter == 2) { filter = 2 }
            }
        }
        if (filter == 2) {
            item {
                InfoCard(
                    if (sorted.isEmpty()) "¡Listo! Todas tus canciones online tienen artista."
                    else "A estas les falta el artista. Toca ⋮ → Completar información en cada una.",
                )
            }
        }
        item {
            PlayAllRow(
                sorted.size,
                onPlay = { PlayerController.play(sorted, 0) },
                onShuffle = { PlayerController.play(sorted, shuffled = true) },
            )
        }
        items(sorted, key = { "all" + it.id }) { s ->
            OnlineSongRow(s, actions) { PlayerController.play(sorted, sorted.indexOf(s)) }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Color.White else Nocturne.TextSecondary,
        fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) Nocturne.Purple else Nocturne.Surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

private fun count(n: Int) = if (n == 1) "1 canción" else "$n canciones"

// ---------------- Cabecera y estado ----------------

@Composable
private fun Header(
    state: OnlineState,
    connected: Boolean,
    onRefresh: () -> Unit,
    onChange: () -> Unit,
    onForget: () -> Unit,
) {
    val loading = state == OnlineState.Loading
    val spin = rememberInfiniteTransition(label = "sync")
    val angle by spin.animateFloat(
        0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart), label = "syncAngle",
    )
    var menu by remember { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Nocturne.TopGlow, Color.Transparent))),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 20.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Online", color = Nocturne.TextPrimary, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Box(Modifier.padding(start = 5.dp, bottom = 12.dp).size(8.dp).clip(CircleShape).background(Nocturne.Cyan))
                Spacer(Modifier.weight(1f))
                if (connected) {
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).clickable(enabled = !loading, onClick = onRefresh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Refresh, "Actualizar", tint = Nocturne.Cyan,
                            modifier = Modifier.size(24.dp).then(if (loading) Modifier.rotate(angle) else Modifier),
                        )
                    }
                    Box {
                        Box(
                            Modifier.size(42.dp).clip(CircleShape).clickable { menu = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.MoreVert, "Opciones", tint = Nocturne.TextSecondary)
                        }
                        DropdownMenu(
                            expanded = menu, onDismissRequest = { menu = false },
                            containerColor = Nocturne.SurfaceHigh,
                        ) {
                            MenuItem(Icons.Rounded.Refresh, "Actualizar ahora") { menu = false; onRefresh() }
                            MenuItem(Icons.Rounded.Link, "Cambiar carpeta") { menu = false; onChange() }
                            MenuItem(Icons.Rounded.LinkOff, "Desconectar", Nocturne.Danger) { menu = false; onForget() }
                        }
                    }
                }
            }
            if (connected) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Cloud, null, tint = Nocturne.Lavender, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (loading) "Leyendo tu carpeta de Drive…"
                        else "Google Drive  •  ${count(OnlineMusic.songs.size)}  •  ${syncLabel(OnlineMusic.lastSync)}",
                        color = Nocturne.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text("Tu música en Google Drive", color = Nocturne.TextSecondary, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun MenuItem(icon: ImageVector, label: String, tint: Color = Nocturne.TextPrimary, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, color = tint, fontSize = 15.sp) },
        leadingIcon = { Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp)) },
        onClick = onClick,
    )
}

@Composable
private fun ErrorBanner(message: String, onRetry: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Nocturne.DangerDim)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.CloudOff, null, tint = Nocturne.Danger, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(message, color = Nocturne.TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(
            "Reintentar", color = Nocturne.Danger, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(CircleShape).clickable(onClick = onRetry).padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun SetupCard(
    icon: ImageVector,
    title: String,
    text: String,
    button: String? = null,
    onClick: () -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Nocturne.Surface)
            .padding(20.dp),
    ) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Nocturne.Accent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, color = Nocturne.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(text, color = Nocturne.TextSecondary, fontSize = 14.sp)
        if (button != null) {
            Spacer(Modifier.height(16.dp))
            Text(
                button, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Nocturne.Accent)
                    .clickable(onClick = onClick)
                    .padding(horizontal = 20.dp, vertical = 11.dp),
            )
        }
    }
}

// ---------------- Piezas de la lista ----------------

@Composable
private fun OnlineSongRow(song: Song, actions: AppActions, onClick: () -> Unit) {
    SongRow(
        song, number = null,
        isCurrent = PlayerController.currentSongId == song.id,
        isPlaying = PlayerController.isPlaying,
        onClick = onClick,
        onMore = { actions.songOptions(song, null) },
    )
}

@Composable
private fun CoverCard(song: Song, title: String, subtitle: String, size: Dp, rankColors: Boolean = true, onClick: () -> Unit) {
    Column(Modifier.width(size).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)) {
        Artwork(song, size, corner = 14.dp, rankColors = rankColors, fallbackIcon = Icons.Rounded.Album, logo = rankColors)
        Spacer(Modifier.height(8.dp))
        Text(title, color = Nocturne.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = Nocturne.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ArtistCircle(cover: Song, name: String, subtitle: String, onClick: () -> Unit) {
    Column(
        Modifier.width(104.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Artwork(cover, 96.dp, corner = 48.dp, fallbackIcon = Icons.Rounded.Person)
        Spacer(Modifier.height(8.dp))
        Text(name, color = Nocturne.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = Nocturne.TextSecondary, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun ResultRow(cover: Song, title: String, subtitle: String, circle: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 28.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(cover, 52.dp, corner = if (circle) 26.dp else 8.dp, fallbackIcon = if (circle) Icons.Rounded.Person else Icons.Rounded.Album)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, color = Nocturne.TextPrimary, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Nocturne.TextSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun syncLabel(at: Long): String {
    if (at == 0L) return "sin actualizar"
    val min = (System.currentTimeMillis() - at) / 60_000
    return when {
        min < 1 -> "actualizado recién"
        min < 60 -> "hace $min min"
        min < 24 * 60 -> "hace ${min / 60} h"
        else -> "hace ${min / (24 * 60)} días"
    }
}

/** Botón del administrador: elige canciones del teléfono y las sube a la carpeta de Drive. */
@Composable
private fun AddSongsButton(actions: AppActions) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            actions.notify(if (uris.size == 1) "Subiendo a tu Drive…" else "Subiendo ${uris.size} canciones a tu Drive…", Icons.Rounded.CloudUpload)
            val (ok, error) = DriveAdmin.addSongs(context, uris)
            when {
                error == null -> actions.notify(if (ok == 1) "Canción agregada a tu Drive" else "$ok canciones agregadas a tu Drive", Icons.Rounded.CloudDone)
                ok > 0 -> actions.notify("Se subieron $ok. Falló una: $error", Icons.Rounded.CloudOff)
                else -> actions.notify("No se subió: $error", Icons.Rounded.CloudOff)
            }
        }
    }
    val busy = DriveAdmin.uploading
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .shadow(14.dp, RoundedCornerShape(16.dp), ambientColor = Nocturne.Purple, spotColor = Nocturne.Cyan)
            .clip(RoundedCornerShape(16.dp))
            .background(Nocturne.Accent)
            .clickable(enabled = !busy) { pick.launch(arrayOf("audio/*")) }
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(if (busy) Icons.Rounded.CloudUpload else Icons.Rounded.Add, null, tint = Color(0xFF1A1440), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            if (busy) "Subiendo ${DriveAdmin.uploadDone + 1} de ${DriveAdmin.uploadTotal}…" else "Agregar canciones a tu Drive",
            color = Color(0xFF1A1440), fontSize = 16.sp, fontWeight = FontWeight.Bold,
        )
    }
}
