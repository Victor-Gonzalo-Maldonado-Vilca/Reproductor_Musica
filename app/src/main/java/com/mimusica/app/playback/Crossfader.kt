package com.mimusica.app.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.cos
import kotlin.math.sin

/**
 * Crossfade: el final de una canción se funde con el inicio de la siguiente, sin silencio.
 *
 * El reproductor principal (el de la notificación, la cola y todo lo demás) salta a la siguiente
 * canción unos segundos antes de tiempo y sube su volumen desde cero. Mientras tanto, un segundo
 * reproductor "fantasma" toca esos últimos segundos de la canción anterior y los apaga poco a poco.
 * El fantasma se prepara un rato antes, ya situado en el punto exacto, para arrancar sin cortes.
 * Comparte la sesión de audio con el principal, así también pasa por el ecualizador.
 */
@OptIn(UnstableApi::class)
class Crossfader(
    private val context: Context,
    private val player: ExoPlayer,
    private val audioAttributes: AudioAttributes,
    /** Duración elegida en Ajustes, en ms (0 = apagado). */
    private val fadeMs: () -> Long,
    /** false cuando no debe fundirse (por ejemplo, si hay que parar al terminar la canción). */
    private val allowed: () -> Boolean,
) {
    private val handler = Handler(Looper.getMainLooper())

    private var ghost: ExoPlayer? = null
    /** Canción (posición en la cola + id) para la que está preparado el fantasma. */
    private var ghostFor: Pair<Int, String>? = null
    /** Desde dónde arranca el fantasma (= donde empieza la mezcla). */
    private var ghostStartMs = 0L

    private var fading = false
    private var fadeStartedAt = 0L
    private var fadeLength = 0L
    private var ownSeek = false

    private val tick = object : Runnable {
        override fun run() {
            step()
            handler.postDelayed(this, if (fading || ghost != null) FAST_TICK_MS else SLOW_TICK_MS)
        }
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // El usuario cambió de canción en medio de la mezcla: se corta y se vuelve a lo normal.
            if (!ownSeek) cancel()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) cancel()
        }

        // Una llamada u otra app silencia la música un momento: el fantasma también debe callarse.
        override fun onPlaybackSuppressionReasonChanged(reason: Int) {
            if (reason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) cancel()
        }
    }

    fun start() {
        player.addListener(listener)
        handler.post(tick)
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        player.removeListener(listener)
        cancel()
    }

    private fun step() {
        if (fading) return advanceFade()
        val fade = fadeMs()
        val duration = player.duration
        val usable = fade > 0 && allowed() && player.isPlaying &&
            player.repeatMode != Player.REPEAT_MODE_ONE && player.hasNextMediaItem() &&
            duration != C.TIME_UNSET && duration >= fade * 2 + MIN_SONG_EXTRA_MS
        if (!usable) return dropGhost()

        val position = player.currentPosition
        val start = duration - fade
        val key = player.currentMediaItemIndex to (player.currentMediaItem?.mediaId ?: "")
        // Se prepara el fantasma unos segundos antes, ya situado donde empezará la mezcla.
        if (position >= start - PREPARE_AHEAD_MS && ghostFor != key) prepareGhost(key, start)
        // Al llegar al punto: arranca el fantasma y el principal salta a la siguiente.
        val g = ghost
        if (g != null && ghostFor == key && position >= ghostStartMs && g.playbackState == Player.STATE_READY) {
            begin(g, duration - position)
        }
    }

    private fun prepareGhost(key: Pair<Int, String>, startMs: Long) {
        dropGhost()
        val item = player.currentMediaItem ?: return
        ghost = ExoPlayer.Builder(context)
            .setMediaSourceFactory(nocturneMediaSourceFactory(context))
            // Sin pedir el foco de audio: si lo pidiera, pausaría al reproductor principal.
            .setAudioAttributes(audioAttributes, false)
            .build()
            .apply {
                setAudioSessionId(player.audioSessionId)
                setMediaItem(item, startMs)
                volume = player.volume
                playWhenReady = false
                prepare()
            }
        ghostFor = key
        ghostStartMs = startMs
    }

    private fun begin(g: ExoPlayer, remainingMs: Long) {
        // Sin buscar de nuevo: el fantasma ya espera justo donde va el principal (±20 ms).
        g.volume = 1f
        g.play()
        ownSeek = true
        player.volume = 0f
        player.seekToNextMediaItem()
        ownSeek = false
        fading = true
        fadeStartedAt = SystemClock.elapsedRealtime()
        fadeLength = remainingMs.coerceAtLeast(MIN_FADE_MS)
    }

    /** Curva de igual potencia: la suma suena pareja, sin un bache de volumen en medio. */
    private fun advanceFade() {
        val t = (SystemClock.elapsedRealtime() - fadeStartedAt).toFloat() / fadeLength
        if (t >= 1f) return finish()
        val angle = t * (Math.PI / 2)
        player.volume = sin(angle).toFloat()
        ghost?.volume = cos(angle).toFloat()
    }

    private fun finish() {
        fading = false
        player.volume = 1f
        dropGhost()
    }

    /** Interrumpe todo y deja el volumen normal. */
    private fun cancel() {
        if (fading) {
            fading = false
            player.volume = 1f
        }
        dropGhost()
    }

    private fun dropGhost() {
        ghost?.release()
        ghost = null
        ghostFor = null
    }

    private companion object {
        const val SLOW_TICK_MS = 250L
        const val FAST_TICK_MS = 20L
        const val PREPARE_AHEAD_MS = 4_000L
        const val MIN_FADE_MS = 800L
        /** La canción debe durar al menos dos mezclas y algo más; si no, no se funde. */
        const val MIN_SONG_EXTRA_MS = 10_000L
    }
}
