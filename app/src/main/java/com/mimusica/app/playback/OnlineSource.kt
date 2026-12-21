package com.mimusica.app.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import com.mimusica.app.data.OnlineMusic

/**
 * Cómo lee el reproductor los archivos: los del teléfono como siempre, y los online por internet
 * con las cabeceras que la clave de Drive exige (ver OnlineMusic.headers).
 */
@OptIn(UnstableApi::class)
fun nocturneMediaSourceFactory(context: Context): MediaSource.Factory {
    OnlineMusic.init(context)
    val http = DefaultHttpDataSource.Factory()
        .setDefaultRequestProperties(OnlineMusic.headers)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(20_000)
    return DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http))
}
