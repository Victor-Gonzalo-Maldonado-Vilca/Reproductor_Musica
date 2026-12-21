package com.mimusica.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import androidx.compose.runtime.snapshotFlow
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.mimusica.app.MainActivity
import com.mimusica.app.data.LibraryStore
import com.mimusica.app.data.MusicRepository
import com.mimusica.app.data.OnlineMusic
import com.mimusica.app.widget.NocturneWidget
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Servicio que mantiene la música sonando con la pantalla apagada y muestra
 * los controles en la notificación y en la pantalla de bloqueo.
 *
 * Es un MediaLibraryService (y no un MediaSessionService simple) porque así Android puede
 * preguntarle, después de reiniciar el teléfono, qué sonaba la última vez y mostrar los controles
 * listos para retomar (ver onPlaybackResumption). También atiende al widget y a los audífonos.
 */
class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private var artLoader: AudioArtBitmapLoader? = null
    private var sound: SoundEngine? = null
    private var crossfader: Crossfader? = null
    private val scope = MainScope()
    private var preloader: Preloader? = null
    private val preloadThread = java.util.concurrent.Executors.newSingleThreadExecutor()

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        // El servicio puede arrancar sin la pantalla (por ejemplo, desde el panel): necesita los favoritos.
        LibraryStore.init(this)
        // Notificación con el color de la app (Android 12 o anterior).
        setMediaNotificationProvider(NocturneNotificationProvider(this))
        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(nocturneMediaSourceFactory(this))
            .setAudioAttributes(attributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true) // pausa al desconectar audífonos
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        // Sesión de audio propia y fija: el ecualizador se engancha a ella, y el crossfade la comparte.
        val audioSession = getSystemService(AudioManager::class.java).generateAudioSessionId()
        player.setAudioSessionId(audioSession)
        val engine = SoundEngine(audioSession).also { sound = it }
        scope.launch {
            snapshotFlow { Triple(LibraryStore.eqEnabled, LibraryStore.eqGains, LibraryStore.normalizeVolume) }
                .collect { (on, gains, normalize) -> engine.apply(on, gains, normalize) }
        }
        crossfader = Crossfader(
            context = this,
            player = player,
            audioAttributes = attributes,
            fadeMs = { LibraryStore.crossfadeSec * 1000L },
            // "Parar al terminar la canción" necesita que la canción termine de verdad.
            allowed = { !PlayerController.sleepAtEndOfSong },
        ).also { it.start() }

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val loader = AudioArtBitmapLoader(this).also { artLoader = it }
        session = MediaLibrarySession.Builder(this, player, object : MediaLibrarySession.Callback {
                // Los controles del panel y de la pantalla de bloqueo pueden usar nuestros botones.
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult = MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(
                        MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                            .add(FAVORITE)
                            .add(SHUFFLE)
                            .build(),
                    )
                    .build()

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    when (customCommand.customAction) {
                        FAVORITE.customAction ->
                            player.currentMediaItem?.mediaId?.toLongOrNull()?.let { LibraryStore.toggleFavorite(it) }
                        SHUFFLE.customAction -> player.shuffleModeEnabled = !player.shuffleModeEnabled
                    }
                    updateButtons()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }

                // La URI del archivo no viaja entre procesos: la reconstruimos aquí.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
                    mediaItems.map { item ->
                        val uri = item.requestMetadata.mediaUri ?: item.localConfiguration?.uri
                        if (uri == null) item else item.buildUpon().setUri(uri).build()
                    }.toMutableList(),
                )

                // Retomar: play desde el widget, los audífonos o los controles que Android muestra
                // tras reiniciar, con el reproductor vacío. Se carga lo último que sonaba.
                override fun onPlaybackResumption(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                    val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
                    scope.launch {
                        val items = runCatching { lastSession() }.getOrNull()
                        if (items != null) {
                            player.setPlaybackSpeed(LibraryStore.playbackSpeed)
                            result.set(items)
                        } else {
                            result.setException(IllegalStateException("No hay nada que retomar"))
                        }
                    }
                    return result
                }
            })
            .setSessionActivity(openApp)
            // Portada desde el propio archivo (ver AudioArtBitmapLoader); CacheBitmapLoader evita
            // volver a cargar la misma imagen en cada actualización del panel.
            .setBitmapLoader(CacheBitmapLoader(loader))
            .setMediaButtonPreferences(buttons(player))
            .build()
        // Si se marca Me gusta desde la app, el corazón del panel también se actualiza.
        scope.launch { snapshotFlow { LibraryStore.favorites }.collect { updateButtons() } }
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                updateButtons()
                saveSession()
                preloadNext(player)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                // En pausa se guarda dónde iba: es lo que se retoma después (widget, reinicio).
                if (!isPlaying) saveSession()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // Ya empezó la actual: se aprovecha para traer el comienzo de la que sigue.
                if (playbackState == Player.STATE_READY) preloadNext(player)
                // Las canciones online llegan sin duración exacta: se guarda la real al cargarlas.
                if (playbackState == Player.STATE_READY) {
                    player.currentMediaItem?.mediaId?.toLongOrNull()?.let { OnlineMusic.updateDuration(it, player.duration) }
                }
            }

            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_MEDIA_METADATA_CHANGED,
                    )
                ) updateWidget()
            }

            @OptIn(UnstableApi::class)
            override fun onShuffleModeEnabledChanged(enabled: Boolean) {
                updateButtons()
                if (!enabled || player.mediaItemCount == 0) return
                val cur = player.currentMediaItemIndex
                val others = (0 until player.mediaItemCount)
                    .filter { it != cur }
                    .shuffled()
                val order = (listOf(cur) + others).toIntArray()
                player.setShuffleOrder(
                    ShuffleOrder.DefaultShuffleOrder(
                        order,
                        System.currentTimeMillis()
                    )
                )
            }
        })
    }

    /**
     * Botones extra de los controles (Android 13+ los muestra junto a anterior/play/siguiente):
     * aleatorio a la izquierda y Me gusta a la derecha. Cambian de ícono según el estado.
     */
    @OptIn(UnstableApi::class)
    private fun buttons(player: Player): List<CommandButton> {
        val id = player.currentMediaItem?.mediaId?.toLongOrNull()
        val fav = id != null && LibraryStore.isFavorite(id)
        val shuffle = player.shuffleModeEnabled
        return listOf(
            CommandButton.Builder(if (shuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
                .setDisplayName(if (shuffle) "Desactivar aleatorio" else "Activar aleatorio")
                .setSessionCommand(SHUFFLE)
                .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW)
                .build(),
            CommandButton.Builder(if (fav) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                .setDisplayName(if (fav) "Quitar de Me gusta" else "Me gusta")
                .setSessionCommand(FAVORITE)
                .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
                .build(),
        )
    }

    private fun updateButtons() {
        val s = session ?: return
        s.setMediaButtonPreferences(buttons(s.player))
    }

    /** Lo último que sonaba, listo para el reproductor; null si no hay nada (o ya no existe). */
    private suspend fun lastSession(): MediaSession.MediaItemsWithStartPosition? {
        val saved = LibraryStore.loadSession() ?: return null
        // Tras reiniciar, la app no está abierta y la biblioteca aún no se leyó.
        if (!MusicRepository.loaded) MusicRepository.load(this, LibraryStore.skipShortTracks)
        val songs = saved.songIds.mapNotNull { MusicRepository.song(it) }
        if (songs.isEmpty()) return null
        // Si la canción que sonaba se borró, se empieza por la primera que quede.
        val currentId = saved.songIds.getOrNull(saved.index)
        val index = songs.indexOfFirst { it.id == currentId }
        return MediaSession.MediaItemsWithStartPosition(
            songs.map { it.toMediaItem() },
            index.coerceAtLeast(0),
            if (index >= 0) saved.positionMs else 0L,
        )
    }

    /** Guarda la cola y la posición, aunque la app esté cerrada (la música puede seguir sin ella). */
    private fun saveSession() {
        val p = session?.player ?: return
        val ids = (0 until p.mediaItemCount).mapNotNull { p.getMediaItemAt(it).mediaId.toLongOrNull() }
        if (ids.isEmpty()) return
        LibraryStore.saveSession(ids, p.currentMediaItemIndex, p.currentPosition)
    }

    private fun updateWidget() {
        val p = session?.player ?: return
        val item = p.currentMediaItem
        NocturneWidget.update(
            this,
            songId = item?.mediaId?.toLongOrNull(),
            title = item?.mediaMetadata?.title?.toString(),
            artist = item?.mediaMetadata?.artist?.toString(),
            playing = p.isPlaying,
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveSession()
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    /**
     * Si la siguiente canción es online, baja su comienzo a la caché mientras suena la actual:
     * así arranca al instante, sin silencio entre canciones.
     */
    private fun preloadNext(player: Player) {
        val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: return
        val url = player.getMediaItemAt(next).localConfiguration?.uri?.toString() ?: return
        if (url == lastPreloaded) return
        lastPreloaded = url
        val loader = preloader ?: Preloader(this).also { preloader = it }
        loader.cancel()
        preloadThread.execute { loader.preload(url, PRELOAD_BYTES) }
    }
    private var lastPreloaded: String? = null

    override fun onDestroy() {
        preloader?.cancel()
        preloadThread.shutdownNow()
        saveSession()
        NocturneWidget.stopped(this)
        scope.cancel()
        crossfader?.release()
        sound?.release()
        artLoader?.release()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private companion object {
        val FAVORITE = SessionCommand("com.mimusica.app.FAVORITE", Bundle.EMPTY)
        val SHUFFLE = SessionCommand("com.mimusica.app.SHUFFLE", Bundle.EMPTY)
        /** Unos 40-60 segundos de un MP3 normal: alcanza para empezar sin esperar. */
        const val PRELOAD_BYTES = 2L * 1024 * 1024
    }
}
