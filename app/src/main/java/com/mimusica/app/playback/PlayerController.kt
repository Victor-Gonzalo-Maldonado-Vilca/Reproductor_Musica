package com.mimusica.app.playback

import androidx.compose.runtime.mutableIntStateOf
import android.animation.ValueAnimator
import android.animation.AnimatorListenerAdapter
import android.animation.Animator
import com.mimusica.app.data.ListenStats
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.mimusica.app.data.LibraryStore
import com.mimusica.app.data.MusicRepository
import com.mimusica.app.data.OnlineMusic
import com.mimusica.app.data.Song
import com.mimusica.app.data.isOnline

data class QueueItem(val index: Int, val songId: Long)

/** Conecta la interfaz con el servicio de reproducción y expone su estado a Compose. */
object PlayerController {

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    /** Reproducción pedida antes de que el reproductor terminara de conectarse. */
    private var pendingPlay: (() -> Unit)? = null

    var currentSongId by mutableStateOf<Long?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var shuffle by mutableStateOf(false)
        private set
    var repeatMode by mutableStateOf(Player.REPEAT_MODE_OFF)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var queue by mutableStateOf<List<QueueItem>>(emptyList())
        private set

    var speed by mutableStateOf(1f)
        private set

    /** Sube cada vez que una canción no se puede reproducir (la interfaz muestra [errorMessage]). */
    var playbackErrors by mutableIntStateOf(0)
        private set
    var errorMessage by mutableStateOf("")
        private set

    val currentSong: Song? get() = currentSongId?.let { MusicRepository.song(it) }

    // ---------- Temporizador para dormir ----------
    // Vive aquí (y no en una pantalla) para que siga contando aunque se cierre el reproductor
    // o se apague la pantalla: el servicio mantiene la CPU despierta mientras suena (WAKE_MODE_LOCAL).

    private val handler = Handler(Looper.getMainLooper())
    private val sleepRunnable = Runnable {
        controller?.pause()
        sleepEndsAt = null
        releaseIfPending()
    }

    /** Momento (en [SystemClock.elapsedRealtime]) en que se pausará la música, o null si no hay temporizador. */
    var sleepEndsAt by mutableStateOf<Long?>(null)
        private set

    /** true si la música se pausará cuando termine la canción actual. */
    var sleepAtEndOfSong by mutableStateOf(false)
        private set

    val sleepTimerActive: Boolean get() = sleepEndsAt != null || sleepAtEndOfSong

    fun setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        val ms = minutes * 60_000L
        sleepEndsAt = SystemClock.elapsedRealtime() + ms
        handler.postDelayed(sleepRunnable, ms)
    }

    fun sleepAtEndOfCurrentSong() {
        cancelSleepTimer()
        sleepAtEndOfSong = true
    }

    fun cancelSleepTimer() {
        handler.removeCallbacks(sleepRunnable)
        sleepEndsAt = null
        sleepAtEndOfSong = false
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync(player)

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val playing = controller?.isPlaying == true
            updateListening(playing) // cierra la cuenta de la canción anterior
            startListening(mediaItem?.mediaId?.toLongOrNull(), playing)
            mediaItem?.mediaId?.toLongOrNull()?.let { LibraryStore.addRecent(it) }
            // La canción terminó sola (no fue un salto del usuario): si había que parar al final, se pausa.
            val ended =
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            if (sleepAtEndOfSong && ended) {
                controller?.pause()
                sleepAtEndOfSong = false
                releaseIfPending()
            }
            saveSession()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updateListening(isPlaying)
            if (!isPlaying) saveSession()
        }

        override fun onPlayerError(error: PlaybackException) {
            errorMessage = when {
                currentSong?.isOnline != true -> "No se pudo reproducir esta canción"
                com.mimusica.app.data.OnlineStorage.networkBlocked() ->
                    "Estás con datos y tienes \"Solo con Wi-Fi\": solo suena lo descargado o ya escuchado"
                else -> "No se pudo reproducir: revisa tu conexión a internet"
            }
            playbackErrors++
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // Se acabó la cola entera: ya no queda canción por esperar.
            if (playbackState == Player.STATE_ENDED) {
                sleepAtEndOfSong = false
                releaseIfPending()
            }
        }
    }

    /**
     * La app se cerró con un temporizador activo: la conexión se mantiene hasta que el
     * temporizador pause la música (sin conexión, no habría a quién pedirle la pausa).
     */
    private var releasePending = false

    fun connect(context: Context) {
        releasePending = false
        // Si la conexión anterior se cortó (por ejemplo, al quitar la app de recientes), se rehace.
        if (controller?.isConnected == false) releaseNow()
        if (future != null) return
        // Se usa el contexto de la APP, no el de la pantalla: si la conexión colgara de la pantalla,
        // Android la cortaría al cerrarla y los controles dejarían de responder aunque la música siga.
        val app = context.applicationContext
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val f = MediaController.Builder(app, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    // El servicio se detuvo o la conexión se perdió: se olvida para reconectar luego.
                    if (this@PlayerController.controller === controller) releaseNow()
                }
            })
            .buildAsync()
        future = f
        f.addListener({
            val c = runCatching { f.get() }.getOrNull() ?: run {
                if (future === f) future = null // falló: que el próximo intento conecte de nuevo
                return@addListener
            }
            // Primero se guarda en `controller`: lo pendiente (play, restaurar sesión) lo necesita.
            controller = c
            c.addListener(listener)
            // El reproductor del servicio arranca en 1x: se le aplica la velocidad que eligió el usuario.
            c.setPlaybackSpeed(LibraryStore.playbackSpeed)
            startListening(c.currentMediaItem?.mediaId?.toLongOrNull(), c.isPlaying)
            sync(c)
            pendingPlay?.let { play -> pendingPlay = null; play() }
        }, ContextCompat.getMainExecutor(context))
    }

    fun release() {
        if (sleepTimerActive) {
            releasePending = true
            return
        }
        releaseNow()
    }

    private fun releaseIfPending() {
        // Se posterga para no soltar el controller en medio de uno de sus propios avisos.
        if (releasePending) handler.post { if (releasePending) releaseNow() }
    }

    private fun releaseNow() {
        releasePending = false
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
    }

    /** Actualiza la posición de la barra de progreso. Se llama periódicamente desde la UI. */
    fun tick() {
        controller?.let {
            positionMs = it.currentPosition.coerceAtLeast(0)
            durationMs = it.duration.coerceAtLeast(0)
            updateListening(it.isPlaying)
        }
    }

    // ---------- Conteo de reproducciones ----------
    // Una canción cuenta como escuchada a los 30 segundos o a la mitad (lo que llegue antes),
    // así las que se saltan enseguida no suben en "Tus más escuchadas". Se mide tiempo real
    // sonando: adelantar la barra no suma.

    private var listenSongId: Long? = null
    private var listenedMs = 0L
    private var playingSince: Long? = null
    private var listenCounted = false

    private fun startListening(id: Long?, playing: Boolean) {
        listenSongId = id
        listenedMs = 0L
        listenCounted = false
        playingSince = if (playing) SystemClock.elapsedRealtime() else null
    }

    /** Suma el tiempo que lleva sonando y, si ya alcanzó el mínimo, cuenta la reproducción una sola vez. */
    private fun updateListening(playing: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val id = listenSongId
        playingSince?.let {
            listenedMs += now - it
            if (id != null) ListenStats.addTime(id, now - it) // para Estadísticas
        }
        playingSince = if (playing) now else null
        if (!playing) ListenStats.flush()
        if (id == null) return
        if (listenCounted) return
        val duration = MusicRepository.song(id)?.durationMs ?: 0L
        val needed = if (duration > 0) minOf(30_000L, duration / 2) else 30_000L
        if (listenedMs >= needed) {
            LibraryStore.addPlay(id)
            ListenStats.addPlay(id)
            listenCounted = true
        }
    }

    /**
     * Sube cada vez que se toca la canción que ya está sonando: la interfaz lo escucha para abrir
     * el reproductor en vez de reiniciarla.
     */
    var openPlayerRequests by mutableIntStateOf(0)
        private set

    fun play(songs: List<Song>, startIndex: Int = 0, shuffled: Boolean = false) {
        if (songs.isEmpty()) return
        // Tocar la canción que ya suena no la reinicia: sigue donde iba (y se reanuda si estaba en
        // pausa) y se abre el reproductor. El aleatorio sí empieza de nuevo, porque eso se pidió.
        val target = songs.getOrNull(startIndex)
        if (!shuffled && target != null && target.id == currentSongId && controller != null) {
            if (controller?.isPlaying != true) togglePlay()
            openPlayerRequests++
            return
        }
        val c = controller ?: run {
            // Aún se está conectando (pasa en el primer segundo tras abrir la app): se reproduce al conectar.
            pendingPlay = { play(songs, startIndex, shuffled) }
            return
        }
        // El aleatorio se apaga antes de cargar y se enciende después: así el servicio
        // (onShuffleModeEnabledChanged) arma el orden con la cola NUEVA y pone la primera canción
        // al inicio. Si se encendiera antes, setMediaItems lo reemplazaría por un orden al azar y
        // la canción inicial podría quedar en medio, saltándose las que quedaron antes.
        c.shuffleModeEnabled = false
        val start = if (shuffled) songs.indices.random() else startIndex.coerceIn(songs.indices)
        c.setMediaItems(songs.map { it.toMediaItem() }, start, 0L)
        if (shuffled) c.shuffleModeEnabled = true
        c.prepare()
        c.play()
    }

    /** Carga lo último que sonaba, en pausa, para seguir donde se quedó. */
    fun restoreLastSession() {
        val c = controller ?: run {
            pendingPlay = { restoreLastSession() }
            return
        }
        if (c.mediaItemCount > 0) return
        val session = LibraryStore.loadSession() ?: return
        val songs = session.songIds.mapNotNull { MusicRepository.song(it) }
        if (songs.isEmpty()) return
        val index = session.index.coerceIn(songs.indices)
        c.setMediaItems(songs.map { it.toMediaItem() }, index, session.positionMs)
        c.prepare()
    }

    fun playNext(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(listOf(song))
        c.addMediaItem(c.currentMediaItemIndex + 1, song.toMediaItem())
    }

    fun addToQueue(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(listOf(song))
        c.addMediaItem(song.toMediaItem())
    }

    /** Quita de la cola todas las apariciones de una canción (por ejemplo, porque se borró). */
    fun removeSong(id: Long) {
        val c = controller ?: return
        for (i in c.mediaItemCount - 1 downTo 0) {
            if (c.getMediaItemAt(i).mediaId == id.toString()) c.removeMediaItem(i)
        }
    }

    /** Mueve una canción de la cola de la posición [from] a [to] (índices de la lista real). */
    fun moveInQueue(from: Int, to: Int) {
        val c = controller ?: return
        if (from == to || from !in 0 until c.mediaItemCount || to !in 0 until c.mediaItemCount) return
        c.moveMediaItem(from, to)
    }

    /** Quita de la cola la canción en esa posición de la lista real. */
    fun removeFromQueue(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) c.removeMediaItem(index)
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) pauseSmoothly(c) else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            playSmoothly(c)
        }
    }

    // ---------- Transición suave ----------
    // Al reproducir el volumen sube desde 0 y al pausar baja antes de cortar, en vez de un corte seco.

    private var fade: ValueAnimator? = null
    private var fadingOut = false

    private fun animateVolume(c: MediaController, from: Float, to: Float, ms: Long, then: () -> Unit = {}) {
        fade?.cancel()
        fadingOut = to == 0f
        fade = ValueAnimator.ofFloat(from, to).apply {
            duration = ms
            addUpdateListener { c.volume = it.animatedValue as Float }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) {
                    if (cancelled) return
                    fadingOut = false
                    then()
                }
            })
            start()
        }
    }

    private fun playSmoothly(c: MediaController) {
        if (!LibraryStore.smoothFade) {
            fade?.cancel(); fadingOut = false; c.volume = 1f; c.play(); return
        }
        // Si estaba bajando (pausa a medias), sube desde donde iba.
        val start = if (fade?.isRunning == true) c.volume else 0f
        c.volume = start
        c.play()
        animateVolume(c, start, 1f, FADE_IN_MS)
    }

    private fun pauseSmoothly(c: MediaController) {
        if (!LibraryStore.smoothFade) {
            fade?.cancel(); fadingOut = false; c.volume = 1f; c.pause(); return
        }
        isPlaying = false // el botón cambia al instante aunque el sonido tarde un momento en irse
        animateVolume(c, c.volume, 0f, FADE_OUT_MS) {
            c.pause()
            c.volume = 1f // listo para la próxima vez (o si se reanuda desde la notificación)
        }
    }

    private const val FADE_IN_MS = 500L
    private const val FADE_OUT_MS = 300L

    fun skipTo(index: Int) {
        controller?.run {
            seekToDefaultPosition(index)
            play()
        }
    }

    fun next() = controller?.seekToNext() ?: Unit
    fun previous() = controller?.seekToPrevious() ?: Unit
    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        positionMs = ms
    }

    /** Activa o desactiva el modo aleatorio y devuelve el estado nuevo. */
    fun toggleShuffle(): Boolean {
        val c = controller ?: return shuffle
        c.shuffleModeEnabled = !c.shuffleModeEnabled
        return c.shuffleModeEnabled
    }

    /** Pasa a la siguiente opción de repetición (no → todo → una) y devuelve la nueva. */
    fun cycleRepeat(): Int {
        val c = controller ?: return repeatMode
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        return c.repeatMode
    }

    fun updateSpeed(value: Float) {
        controller?.setPlaybackSpeed(value)
        LibraryStore.saveSpeed(value)
    }

    private fun sync(p: Player) {
        currentSongId = p.currentMediaItem?.mediaId?.toLongOrNull()
        // Mientras se apaga el volumen para pausar, la interfaz ya muestra "en pausa".
        isPlaying = p.isPlaying && !fadingOut
        shuffle = p.shuffleModeEnabled
        repeatMode = p.repeatMode
        positionMs = p.currentPosition.coerceAtLeast(0)
        durationMs = p.duration.coerceAtLeast(0)
        speed = p.playbackParameters.speed
        val items = mutableListOf<QueueItem>()
        val timeline = p.currentTimeline
        var i = timeline.getFirstWindowIndex(p.shuffleModeEnabled)
        while (i != C.INDEX_UNSET) {
            val id = p.getMediaItemAt(i).mediaId.toLongOrNull()
            if (id != null) items += QueueItem(i, id)
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
        }
        queue = items
    }

    private fun saveSession() {
        val c = controller ?: return
        val ids =
            (0 until c.mediaItemCount).mapNotNull { c.getMediaItemAt(it).mediaId.toLongOrNull() }
        if (ids.isEmpty()) return
        LibraryStore.saveSession(ids, c.currentMediaItemIndex, c.currentPosition)
    }
}

/** La canción como la entiende el reproductor (también la usa el servicio al reanudar). */
internal fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(uri)
    .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            // La URI del propio archivo: el servicio saca de ahí la portada (AudioArtBitmapLoader).
            // Online: la portada guardada, o la de Nocturne si no tiene.
            .setArtworkUri(
                if (isOnline) OnlineMusic.art(id)?.let { Uri.fromFile(it) } ?: AudioArtBitmapLoader.BRAND_URI
                else uri,
            )
            .build(),
    )
    .build()
