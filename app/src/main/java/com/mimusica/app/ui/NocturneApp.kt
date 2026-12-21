package com.mimusica.app.ui

import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff

import com.mimusica.app.ui.screens.NewPlaylistDialog
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import com.mimusica.app.ui.screens.StatsScreen
import com.mimusica.app.data.DriveAccount
import com.mimusica.app.data.SongLinks
import com.mimusica.app.data.CloudAccount
import com.mimusica.app.data.CloudSync
import com.mimusica.app.data.SongRefs
import com.mimusica.app.data.ListenStats
import com.mimusica.app.data.DriveAdmin
import androidx.compose.material3.Text
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CloudDone
import com.mimusica.app.ui.screens.HistoryScreen
import androidx.compose.material.icons.rounded.LibraryMusic
import android.Manifest
import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.mimusica.app.data.SongFiles
import com.mimusica.app.ui.screens.EditSongSheet
import com.mimusica.app.ui.components.forgetAlbumArt
import com.mimusica.app.data.isOnline
import com.mimusica.app.data.OnlineEdits
import com.mimusica.app.data.OnlineMusic
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.mimusica.app.data.Collection
import com.mimusica.app.data.LibraryStore
import com.mimusica.app.data.MusicRepository
import com.mimusica.app.data.Song
import com.mimusica.app.playback.PlayerController
import com.mimusica.app.ui.components.MiniPlayer
import com.mimusica.app.ui.components.NocturneBottomBar
import com.mimusica.app.ui.components.NocturneToast
import com.mimusica.app.ui.components.Tab
import com.mimusica.app.ui.screens.AddSongsSheet
import com.mimusica.app.ui.screens.AddToPlaylistSheet
import com.mimusica.app.ui.screens.ConfirmDialog
import com.mimusica.app.ui.screens.HomeScreen
import com.mimusica.app.ui.screens.OnlineScreen
import com.mimusica.app.ui.screens.LibraryScreen
import com.mimusica.app.ui.screens.NameDialog
import com.mimusica.app.ui.screens.NewsSheet
import com.mimusica.app.ui.screens.NowPlayingScreen
import com.mimusica.app.ui.screens.PlaylistDetailScreen
import com.mimusica.app.ui.screens.SearchScreen
import com.mimusica.app.ui.screens.SettingsScreen
import com.mimusica.app.ui.screens.SongOptionsSheet
import com.mimusica.app.ui.screens.SpeedSheet
import com.mimusica.app.ui.theme.Nocturne
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Acciones que cualquier pantalla puede pedir a la app. */
class AppActions(
    val openCollection: (Collection) -> Unit,
    val openNowPlaying: () -> Unit,
    val songOptions: (song: Song, playlistId: Long?) -> Unit,
    val addToPlaylist: (List<Long>) -> Unit,
    /** Abre el buscador para elegir canciones nuevas para una playlist del usuario. */
    val addSongs: (playlistId: Long) -> Unit,
    val createPlaylist: () -> Unit,
    val renamePlaylist: (Long) -> Unit,
    val deletePlaylist: (Long) -> Unit,
    val goToTab: (Tab) -> Unit,
    val message: (String) -> Unit,
    /** Como [message], pero con un ícono que acompaña al texto. */
    val notify: (String, ImageVector?) -> Unit,
    val back: () -> Unit,
    val showNews: () -> Unit,
    val openStats: () -> Unit,
    val openHistory: () -> Unit,
    /** Marca o quita Me gusta y lo avisa con un mensaje. */
    val toggleFavorite: (songId: Long) -> Unit,
)

/** Contenido de un aviso: el texto y el ícono que se dibujan en [NocturneToast]. */
private class ToastVisuals(override val message: String, val icon: ImageVector?) : SnackbarVisuals {
    override val actionLabel: String? = null
    override val withDismissAction = false
    override val duration = SnackbarDuration.Short
}

private data class SongMenu(val song: Song, val playlistId: Long?)

@Composable
fun NocturneApp(onRescan: (onDone: () -> Unit) -> Unit) {
    var tab by remember { mutableStateOf(Tab.Home) }
    val stack = remember { mutableStateListOf<Collection>() }
    var nowPlaying by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }

    var songMenu by remember { mutableStateOf<SongMenu?>(null) }
    var addToPlaylist by remember { mutableStateOf<List<Long>?>(null) }
    var addingSongsTo by remember { mutableStateOf<Long?>(null) }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Long?>(null) }
    var deleting by remember { mutableStateOf<Long?>(null) }
    var news by remember { mutableStateOf<List<Song>?>(null) }
    var showSpeed by remember { mutableStateOf(false) }
    var editingSong by remember { mutableStateOf<Song?>(null) }
    var deletingSong by remember { mutableStateOf<Song?>(null) }
    var deletingFromDrive by remember { mutableStateOf<Song?>(null) }

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun notify(text: String, icon: ImageVector?) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(ToastVisuals(text, icon))
        }
    }

    val actions = remember {
        AppActions(
            openCollection = { c -> nowPlaying = false; stack.add(c) },
            openNowPlaying = { nowPlaying = true },
            songOptions = { s, p -> songMenu = SongMenu(s, p) },
            addToPlaylist = { ids -> addToPlaylist = ids },
            addSongs = { id -> addingSongsTo = id },
            createPlaylist = { creating = true },
            renamePlaylist = { renaming = it },
            deletePlaylist = { deleting = it },
            goToTab = { t -> stack.clear(); stats = false; history = false; nowPlaying = false; tab = t },
            message = { m -> notify(m, null) },
            notify = { m, icon -> notify(m, icon) },
            back = {
                when {
                    nowPlaying -> nowPlaying = false
                    stack.isNotEmpty() -> stack.removeAt(stack.lastIndex)
                    stats -> stats = false
                    history -> history = false
                    else -> tab = Tab.Home
                }
            },
            toggleFavorite = { id ->
                LibraryStore.toggleFavorite(id)
                if (LibraryStore.isFavorite(id)) notify("Agregada a Me gusta", Icons.Rounded.Favorite)
                else notify("Quitada de Me gusta", Icons.Rounded.FavoriteBorder)
            },
            openStats = { nowPlaying = false; stack.clear(); stats = true },
            openHistory = { nowPlaying = false; stack.clear(); history = true },
            showNews = {
                if (MusicRepository.newSongs.isEmpty()) {
                    notify("Estás al día: no hay novedades", Icons.Rounded.NotificationsNone)
                } else {
                    news = MusicRepository.newSongs
                    val all = (MusicRepository.songs + MusicRepository.whatsappAudios).map { it.id }
                    LibraryStore.markAllSeen(all)
                }
            },
        )
    }

    // ---------- Permiso para modificar archivos de música ----------
    val context = LocalContext.current
    // Lo que hay que hacer cuando el usuario acepte la ventana de permiso de Android.
    var afterGrant by remember { mutableStateOf<(() -> Unit)?>(null) }
    val grantLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val next = afterGrant
        afterGrant = null
        if (r.resultCode == Activity.RESULT_OK) next?.invoke()
    }
    val legacyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val next = afterGrant
        afterGrant = null
        if (ok) next?.invoke() else notify("Sin permiso para modificar archivos", Icons.Rounded.Block)
    }

    fun askGrant(sender: IntentSender, then: () -> Unit) {
        afterGrant = then
        grantLauncher.launch(IntentSenderRequest.Builder(sender).build())
    }

    /**
     * Ejecuta [block] cuando hay permiso para modificar el archivo de una canción, pidiéndolo
     * de la forma que toque según la versión de Android (ver SongFiles).
     */
    fun withFileAccess(request: IntentSender?, block: suspend () -> Unit) {
        fun run() {
            scope.launch {
                try {
                    block()
                } catch (e: SecurityException) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                        askGrant(e.userAction.actionIntent.intentSender) { run() } // Android 10
                    } else {
                        notify("Sin permiso para modificar el archivo", Icons.Rounded.Block)
                    }
                } catch (e: Exception) {
                    notify("No se pudo modificar este archivo", Icons.Rounded.Block)
                }
            }
        }
        when {
            request != null -> askGrant(request) { run() } // Android 11+
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> run()
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED -> run()
            else -> {
                afterGrant = { run() }
                legacyLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
    }

    fun deleteSong(song: Song) = withFileAccess(SongFiles.deleteRequest(context, song)) {
        // En Android 11+ la ventana del sistema ya lo borró.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) SongFiles.delete(context, song)
        PlayerController.removeSong(song.id)
        onRescan { notify("Canción eliminada del dispositivo", Icons.Rounded.DeleteOutline) }
    }

    // Tocar la canción que ya suena abre el reproductor (ver PlayerController.play).
    LaunchedEffect(PlayerController.playbackErrors) {
        if (PlayerController.playbackErrors > 0) notify(PlayerController.errorMessage, Icons.Rounded.CloudOff)
    }
    LaunchedEffect(com.mimusica.app.data.OnlineStorage.notices) {
        if (com.mimusica.app.data.OnlineStorage.notices > 0) {
            notify(com.mimusica.app.data.OnlineStorage.notice, Icons.Rounded.Cloud)
        }
    }
    // Datos en tu cuenta: la primera vez se juntan con los de la nube; después cada cambio se sube solo.
    LaunchedEffect(CloudAccount.uid, MusicRepository.loaded) {
        if (CloudAccount.signedIn && MusicRepository.loaded) CloudSync.firstSync(context)
    }
    // Se compara por identidad (barato): cada cambio crea una lista o mapa nuevo.
    val syncSignature = listOf(LibraryStore.favorites, LibraryStore.playlists, LibraryStore.playCounts, ListenStats.days)
        .map { System.identityHashCode(it) }
    val currentSignature by androidx.compose.runtime.rememberUpdatedState(syncSignature)
    LaunchedEffect(CloudAccount.uid) {
        var last = currentSignature
        while (CloudAccount.signedIn) {
            kotlinx.coroutines.delay(90_000)
            if (MusicRepository.loaded && currentSignature != last) {
                val now = currentSignature
                if (CloudSync.push(context) == null) last = now
            }
        }
    }
    // Fichas de las canciones (para "Canción no encontrada") y reconexión de las que vuelven a aparecer.
    val libVersion = listOf(MusicRepository.songs, OnlineMusic.songs, LibraryStore.favorites, LibraryStore.playlists).map { System.identityHashCode(it) }
    LaunchedEffect(libVersion, MusicRepository.loaded) {
        if (MusicRepository.loaded) {
            kotlinx.coroutines.delay(2_000)
            SongRefs.resolveGhosts()
            SongRefs.rememberCurrent()
        }
    }

    // Canciones repetidas entre la nube y el teléfono: se juntan sus escuchas y Me gusta en una sola.
    val linked = SongLinks.links
    LaunchedEffect(linked) { LibraryStore.mergeLinked(linked) }

    LaunchedEffect(PlayerController.openPlayerRequests) {
        if (PlayerController.openPlayerRequests > 0) nowPlaying = true
    }

    // Canciones nuevas detectadas solas (ver WatchNewMusic): aviso y el punto de la campana.
    val newCount = MusicRepository.newSongs.size
    var lastNewCount by remember { mutableStateOf(-1) }
    LaunchedEffect(newCount, MusicRepository.loaded) {
        if (!MusicRepository.loaded) return@LaunchedEffect
        val added = newCount - lastNewCount
        if (lastNewCount >= 0 && added > 0) {
            notify(
                if (added == 1) "1 canción nueva en tu biblioteca" else "$added canciones nuevas en tu biblioteca",
                Icons.Rounded.LibraryMusic,
            )
        }
        lastNewCount = newCount
    }

    BackHandler(enabled = nowPlaying || stack.isNotEmpty() || stats || history || tab != Tab.Home) { actions.back() }

    // Actualiza la barra de progreso mientras suena música.
    LaunchedEffect(PlayerController.isPlaying) {
        while (PlayerController.isPlaying) {
            PlayerController.tick()
            delay(500)
        }
    }

    val current = PlayerController.currentSong
    Box(
        Modifier
            .fillMaxSize()
            .background(Nocturne.Background)
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                val padding = PaddingValues(bottom = 16.dp)
                val top = stack.lastOrNull()
                Box(
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    if (top != null) {
                        PlaylistDetailScreen(top, actions, padding)
                    } else if (stats) {
                        StatsScreen(actions, padding)
                    } else if (history) {
                        HistoryScreen(actions, padding)
                    } else when (tab) {
                        Tab.Home -> HomeScreen(actions, padding)
                        Tab.Search -> SearchScreen(actions, padding)
                        Tab.Library -> LibraryScreen(actions, padding)
                        Tab.Online -> OnlineScreen(actions, padding)
                        Tab.Settings -> SettingsScreen(actions, padding, onRescan)
                    }
                }
            }
            if (current != null) {
                MiniPlayer(
                    current, PlayerController.isPlaying,
                    progress = if (PlayerController.durationMs > 0) PlayerController.positionMs.toFloat() / PlayerController.durationMs else 0f,
                    onOpen = { nowPlaying = true },
                    onTogglePlay = { PlayerController.togglePlay() },
                    onNext = { PlayerController.next() },
                )
            }
            NocturneBottomBar(tab) { actions.goToTab(it) }
        }

        AnimatedVisibility(
            visible = nowPlaying && current != null,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            NowPlayingScreen(actions)
        }

        // Con el reproductor abierto el aviso va arriba, para no tapar sus controles.
        SnackbarHost(
            snackbar,
            if (nowPlaying) Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 72.dp)
            else Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (current != null) 140.dp else 72.dp),
        ) { data ->
            NocturneToast(data.visuals.message, (data.visuals as? ToastVisuals)?.icon)
        }

        // Burbuja de progreso: aparece en la esquina mientras se sube, edita o elimina algo en tu Drive.
        AnimatedVisibility(
            visible = DriveAdmin.working > 0,
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(),
            exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.scaleOut(),
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 10.dp, end = 14.dp),
        ) {
            val p = DriveAdmin.progress
            val red = DriveAdmin.label == "Eliminando"
            val tone = if (red) Nocturne.Danger else Nocturne.Cyan
            val animated by androidx.compose.animation.core.animateFloatAsState(p.coerceAtLeast(0f), label = "progreso")
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(48.dp)
                        .shadow(12.dp, androidx.compose.foundation.shape.CircleShape, ambientColor = Nocturne.Purple, spotColor = Nocturne.Cyan)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Nocturne.Surface),
                    contentAlignment = Alignment.Center,
                ) {
                    if (p >= 0f) {
                        androidx.compose.material3.CircularProgressIndicator(
                            progress = { animated },
                            modifier = Modifier.size(48.dp), color = tone,
                            trackColor = Nocturne.SurfaceHigher, strokeWidth = 3.dp,
                        )
                        Text("${(animated * 100).toInt()}", color = Nocturne.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    } else {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(48.dp), color = tone, trackColor = Color.Transparent, strokeWidth = 3.dp,
                        )
                        Icon(if (red) Icons.Rounded.DeleteOutline else Icons.Rounded.CloudUpload, "Trabajando en tu Drive", tint = tone, modifier = Modifier.size(20.dp))
                    }
                }
                if (DriveAdmin.label.isNotEmpty()) {
                    Text(DriveAdmin.label, color = if (red) Nocturne.Danger else Nocturne.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }

    // ---------- Menús y diálogos ----------
    songMenu?.let { m ->
        SongOptionsSheet(
            song = m.song,
            fromPlaylistId = m.playlistId,
            onDismiss = { songMenu = null },
            onToggleFavorite = { actions.toggleFavorite(m.song.id) },
            onPlayNext = {
                PlayerController.playNext(m.song)
                actions.notify("Sonará a continuación", Icons.AutoMirrored.Rounded.PlaylistPlay)
            },
            onAddToQueue = {
                PlayerController.addToQueue(m.song)
                actions.notify("Agregada a la cola", Icons.AutoMirrored.Rounded.QueueMusic)
            },
            onAddToPlaylist = { songMenu = null; addToPlaylist = listOf(m.song.id) },
            onSpeed = { songMenu = null; showSpeed = true },
            canChangeSpeed = m.song.id == PlayerController.currentSongId,
            onEdit = { songMenu = null; editingSong = m.song },
            onDelete = {
                songMenu = null
                if (m.song.isOnline) { deletingFromDrive = m.song; return@SongOptionsSheet }
                // Desde Android 11 confirma la propia ventana del sistema; antes, la nuestra.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) deleteSong(m.song) else deletingSong = m.song
            },
            onRemoveFromPlaylist = {
                m.playlistId?.let {
                    LibraryStore.removeFromPlaylist(
                        it,
                        m.song.id
                    )
                }
            },
            onOpen = { actions.openCollection(it) },
        )
    }
    addToPlaylist?.let { ids ->
        AddToPlaylistSheet(ids, onDismiss = { addToPlaylist = null }) { msg ->
            addToPlaylist = null
            actions.notify(msg, Icons.AutoMirrored.Rounded.PlaylistAdd)
        }
    }
    if (showSpeed) {
        SpeedSheet(onDismiss = { showSpeed = false })
    }
    editingSong?.let { song ->
        EditSongSheet(song, onDismiss = { editingSong = null }) { tags, cover ->
            editingSong = null
            // Online: se guarda en la app; la portada nueva reemplaza la que se leyó de Drive.
            if (song.isOnline) {
                if (DriveAccount.adminMode) {
                    // Administrador: el cambio se escribe en el archivo de Drive (etiquetas y nombre).
                    notify("Guardando en tu Drive…", Icons.Rounded.CloudUpload)
                    scope.launch {
                        val error = DriveAdmin.saveSong(context, song, tags, cover)
                        if (error != null) {
                            notify("No se guardó en Drive: $error", Icons.Rounded.CloudOff)
                        } else {
                            cover?.let { OnlineMusic.artFile(song.id).writeBytes(it.jpeg); forgetAlbumArt(song.albumId) }
                            OnlineEdits.save(song, tags.title, tags.artist, tags.album)
                            OnlineMusic.refresh()
                            notify("Guardado en tu Drive", Icons.Rounded.CloudDone)
                        }
                    }
                    return@EditSongSheet
                }
                cover?.let { OnlineMusic.artFile(song.id).writeBytes(it.jpeg); forgetAlbumArt(song.albumId) }
                OnlineEdits.save(song, tags.title, tags.artist, tags.album)
                notify("Información actualizada", Icons.Rounded.Edit)
                return@EditSongSheet
            }
            withFileAccess(SongFiles.writeRequest(context, song)) {
                SongFiles.writeTags(context, song, tags, cover)
                // La portada en memoria es la vieja: se olvida para leer la nueva del archivo.
                if (cover != null) forgetAlbumArt(song.albumId)
                onRescan { notify("Información actualizada", Icons.Rounded.Edit) }
            }
        }
    }
    deletingFromDrive?.let { song ->
        ConfirmDialog(
            "¿Eliminar de tu Drive?",
            "\"${song.title}\" va a la papelera de tu Drive y desaparece de Nocturne en todos tus dispositivos. " +
                "Puedes recuperarla desde la papelera de Drive durante 30 días.",
            "Eliminar",
            onDismiss = { deletingFromDrive = null },
        ) {
            deletingFromDrive = null
            scope.launch {
                val error = DriveAdmin.trash(context, song)
                if (error != null) notify("No se eliminó: $error", Icons.Rounded.CloudOff)
                else {
                    PlayerController.removeSong(song.id)
                    OnlineMusic.refresh()
                    notify("Enviada a la papelera de tu Drive", Icons.Rounded.DeleteOutline)
                }
            }
        }
    }
    deletingSong?.let { song ->
        ConfirmDialog(
            "¿Eliminar del dispositivo?",
            "Se borrará el archivo de \"${song.title}\" del teléfono. No se puede deshacer.",
            "Eliminar",
            onDismiss = { deletingSong = null },
        ) {
            deletingSong = null
            deleteSong(song)
        }
    }

    addingSongsTo?.let { id ->
        AddSongsSheet(id, onDismiss = { addingSongsTo = null }) { msg ->
            addingSongsTo = null
            actions.notify(msg, Icons.AutoMirrored.Rounded.PlaylistAdd)
        }
    }

    news?.let { list ->
        NewsSheet(
            songs = list,
            onDismiss = { news = null },
            onPlay = { songs, index -> PlayerController.play(songs, index) },
        )
    }

    if (creating) {
        NewPlaylistDialog(onDismiss = { creating = false }) { name ->
            val p = LibraryStore.createPlaylist(name)
            creating = false
            actions.openCollection(Collection.UserPlaylist(p.id))
        }
    }
    renaming?.let { id ->
        NameDialog(
            "Renombrar playlist",
            LibraryStore.playlist(id)?.name ?: "",
            onDismiss = { renaming = null },
            subtitle = "Cambia el nombre de tu playlist",
        ) { name ->
            LibraryStore.renamePlaylist(id, name)
            renaming = null
        }
    }
    deleting?.let { id ->
        ConfirmDialog(
            "¿Eliminar playlist?",
            "Se eliminará \"${LibraryStore.playlist(id)?.name}\". Las canciones seguirán en tu teléfono.",
            "Eliminar",
            onDismiss = { deleting = null },
        ) {
            LibraryStore.deletePlaylist(id)
            stack.removeAll { it == Collection.UserPlaylist(id) }
            deleting = null
        }
    }
}
