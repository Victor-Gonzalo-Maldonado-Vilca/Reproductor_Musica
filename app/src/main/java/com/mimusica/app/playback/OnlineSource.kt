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
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import com.mimusica.app.data.OnlineMusic
import com.mimusica.app.data.OnlineStorage
import java.io.IOException

/**
 * Cómo lee el reproductor los archivos:
 * - Los del teléfono, como siempre.
 * - Los online descargados, desde su archivo (sin internet).
 * - El resto de los online, de la caché si ya se escucharon, y si no por internet
 *   (con las cabeceras de la clave y la dirección de repuesto de Drive).
 */
@OptIn(UnstableApi::class)
fun nocturneMediaSourceFactory(context: Context): MediaSource.Factory {
    val all = DefaultDataSource.Factory(context, onlineCacheFactory(context))
    val withDownloads = ResolvingDataSource.Factory(all) { spec ->
        OnlineStorage.offlineUri(spec.uri.toString())?.let { spec.withUri(it) } ?: spec
    }
    return DefaultMediaSourceFactory(withDownloads)
}

/** Lectura por internet con caché: lo ya escuchado (o precargado) sale del teléfono. */
@OptIn(UnstableApi::class)
fun onlineCacheFactory(context: Context): CacheDataSource.Factory {
    OnlineMusic.init(context)
    val http = DefaultHttpDataSource.Factory()
        .setDefaultRequestProperties(OnlineMusic.headers)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(20_000)
    return CacheDataSource.Factory()
        .setCache(OnlineStorage.cache(context))
        .setUpstreamDataSourceFactory { DriveFallbackDataSource(http.createDataSource()) }
        // La misma canción tiene una sola entrada en la caché, venga por la dirección que venga.
        .setCacheKeyFactory(CacheKeyFactory { spec -> OnlineMusic.driveIdFromUrl(spec.uri.toString()) ?: spec.key ?: spec.uri.toString() })
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
}

/** Baja el comienzo de una canción online a la caché, para que empiece sin esperar. */
@OptIn(UnstableApi::class)
class Preloader(context: Context) {
    private val factory = onlineCacheFactory(context)
    @Volatile private var writer: CacheWriter? = null

    /** Se llama en un hilo de fondo; corta la precarga anterior si había una. */
    fun preload(url: String, bytes: Long) {
        cancel()
        if (OnlineMusic.driveIdFromUrl(url) == null || OnlineStorage.offlineUri(url) != null) return
        if (OnlineStorage.networkBlocked()) return
        val spec = DataSpec.Builder().setUri(Uri.parse(url)).setLength(bytes).build()
        val w = CacheWriter(factory.createDataSource(), spec, null, null)
        writer = w
        runCatching { w.cache() }
        if (writer === w) writer = null
    }

    fun cancel() {
        writer?.cancel()
        writer = null
    }
}

/** Error al querer usar internet con "Solo con Wi-Fi" activado y estando con datos. */
class WifiOnlyException : IOException("Solo con Wi-Fi")

/**
 * Lo que de verdad va a internet:
 * - Con "Solo con Wi-Fi" y datos móviles, no sale.
 * - Si Google bloquea por un rato la dirección de la API ("tráfico automatizado", 403/429),
 *   abre la misma canción por la dirección de descarga de Drive.
 * - Cuenta los bytes bajados (Wi-Fi o datos) para Ajustes → Música online.
 */
@OptIn(UnstableApi::class)
private class DriveFallbackDataSource(private val upstream: DataSource) : DataSource {
    private var bytes = 0L
    private var metered = false

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val id = OnlineMusic.driveIdFromUrl(dataSpec.uri.toString()) ?: return upstream.open(dataSpec)
        if (OnlineStorage.networkBlocked()) throw WifiOnlyException()
        metered = OnlineStorage.isMetered()
        bytes = 0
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

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        upstream.read(buffer, offset, length).also { if (it > 0) bytes += it }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        OnlineStorage.addUsage(bytes, metered)
        bytes = 0
        upstream.close()
    }
}
