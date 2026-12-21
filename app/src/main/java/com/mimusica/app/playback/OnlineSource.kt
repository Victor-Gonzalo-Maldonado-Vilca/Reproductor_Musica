package com.mimusica.app.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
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
    val withBackup = DataSource.Factory { DriveFallbackDataSource(http.createDataSource()) }
    return DefaultMediaSourceFactory(DefaultDataSource.Factory(context, withBackup))
}

/**
 * Si Google bloquea por un rato la dirección de la API ("tráfico automatizado", error 403/429),
 * abre la misma canción por la dirección de descarga de Drive. Mientras dure el bloqueo,
 * las siguientes canciones van directo por la de repuesto.
 */
@OptIn(UnstableApi::class)
private class DriveFallbackDataSource(private val upstream: DataSource) : DataSource {

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val id = OnlineMusic.driveIdFromUrl(dataSpec.uri.toString()) ?: return upstream.open(dataSpec)
        val backup = dataSpec.withUri(Uri.parse(OnlineMusic.backupStreamUrl(id)))
        if (OnlineMusic.apiBlocked) return upstream.open(backup)
        return try {
            upstream.open(dataSpec)
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            if (e.responseCode != 403 && e.responseCode != 429) throw e
            OnlineMusic.markApiBlocked()
            upstream.close()
            upstream.open(backup)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = upstream.read(buffer, offset, length)

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() = upstream.close()
}
