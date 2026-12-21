package com.mimusica.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.mimusica.app.data.AudioQuality
import com.mimusica.app.data.AudioQualityStore
import com.mimusica.app.data.QualityTier
import com.mimusica.app.data.Song

/** Calidad real de [song]; null mientras se mide (solo la primera vez, luego queda guardada). */
@Composable
fun rememberAudioQuality(song: Song): AudioQuality? {
    val context = LocalContext.current
    val quality by produceState(AudioQualityStore.cached(song), song.id) {
        value = AudioQualityStore.detect(context, song)
    }
    return quality
}

/** Etiqueta "HI-RES" o "LOSSLESS" según la calidad medida; nada para MP3/AAC/OGG. */
@Composable
fun QualityBadge(song: Song) {
    val badge = rememberAudioQuality(song)?.tier?.badge ?: return
    TagBadge(badge)
}

/** true si es de alta resolución, según lo ya medido (no abre archivos). */
fun Song.isKnownHiRes(): Boolean = AudioQualityStore.cached(this)?.tier == QualityTier.HiRes
