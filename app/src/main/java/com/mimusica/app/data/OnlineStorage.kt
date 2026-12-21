package com.mimusica.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.TreeSet

/** Tamaños de caché que se pueden elegir en Ajustes (MB). */
val CACHE_SIZES_MB = listOf(256, 512, 1024, 2048, 4096)

/**
 * Lo que la música online guarda en el teléfono:
 * - Caché: lo último que escuchaste, para repetirlo sin internet ni pedirle nada a Google.
 * - Descargas: canciones que elegiste tener siempre, aunque no haya conexión.
 * - Ahorro de datos: "solo con Wi-Fi" y cuántos MB se gastaron este mes.
 */
@OptIn(UnstableApi::class)
object OnlineStorage {

    // ---------------- Ajustes ----------------

    /** Con datos móviles no se descarga nada: solo suena lo descargado o lo que ya está en caché. */
    var wifiOnly by mutableStateOf(false)
        private set
    var cacheLimitMb by mutableIntStateOf(1024)
        private set

    // ---------------- Descargas ----------------

    /** Ids de Drive de las canciones descargadas. */
    var downloaded by mutableStateOf(setOf<String>())
        private set
    /** En espera de descargarse, en orden (la primera es la que se está bajando). */
    var queue by mutableStateOf(listOf<String>())
        private set
    var progress by mutableFloatStateOf(0f)
        private set

    /** Aviso para mostrar en pantalla (lo recoge NocturneApp). */
    var notice by mutableStateOf("")
        private set
    var notices by mutableIntStateOf(0)
        private set

    // ---------------- Datos usados ----------------

    var wifiBytes by mutableLongStateOf(0L)
        private set
    var mobileBytes by mutableLongStateOf(0L)
        private set

    private lateinit var appContext: Context
    private val prefs get() = appContext.getSharedPreferences("online", Context.MODE_PRIVATE)
    private val offlineDir get() = File(appContext.filesDir, "online_offline").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var worker: Job? = null
    private var cacheInstance: SimpleCache? = null
    private val evictor = SizeEvictor { cacheLimitMb * 1024L * 1024L }

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        wifiOnly = prefs.getBoolean("wifi_only", false)
        cacheLimitMb = prefs.getInt("cache_mb", 1024)
        downloaded = offlineDir.listFiles()?.filter { !it.name.endsWith(".part") }?.map { it.name }?.toSet() ?: emptySet()
        offlineDir.listFiles()?.filter { it.name.endsWith(".part") }?.forEach { it.delete() }
        loadUsage()
    }

    fun changeWifiOnly(value: Boolean) {
        wifiOnly = value
        prefs.edit { putBoolean("wifi_only", value) }
    }

    fun changeCacheLimit(mb: Int) {
        cacheLimitMb = mb
        prefs.edit { putInt("cache_mb", mb) }
        // Si se achicó, se borra lo más viejo hasta entrar en el nuevo tamaño.
        cacheInstance?.let { c -> scope.launch { evictor.trim(c) } }
    }

    // ---------------- Red ----------------

    fun isMetered(): Boolean =
        appContext.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true

    /** true si ahora no se debe usar internet para la música (solo Wi-Fi y estás con datos). */
    fun networkBlocked(): Boolean = wifiOnly && isMetered()

    // ---------------- Caché ----------------

    @Synchronized
    fun cache(context: Context): Cache {
        init(context)
        return cacheInstance ?: SimpleCache(
            File(appContext.cacheDir, "online_audio"), evictor, StandaloneDatabaseProvider(appContext),
        ).also { cacheInstance = it }
    }

    val cacheBytes: Long get() = cacheInstance?.cacheSpace ?: 0L

    fun clearCache() {
        val c = cacheInstance ?: return
        scope.launch { c.keys.toList().forEach { runCatching { c.removeResource(it) } } }
    }

    // ---------------- Descargas ----------------

    fun isDownloaded(song: Song) = song.isOnline && song.driveId in downloaded
    fun isQueued(song: Song) = song.isOnline && song.driveId in queue

    /** Archivo descargado de una canción online (null si no está descargada). */
    fun offlineFile(driveId: String): File? =
        if (driveId in downloaded) File(offlineDir, driveId).takeIf { it.exists() } else null

    /** Si la dirección es de una canción descargada, la del archivo en el teléfono. */
    fun offlineUri(url: String): Uri? =
        OnlineMusic.driveIdFromUrl(url)?.let(::offlineFile)?.let(Uri::fromFile)

    fun download(songs: List<Song>) {
        val ids = songs.filter { it.isOnline }.map { it.driveId }.filter { it !in downloaded && it !in queue }
        if (ids.isEmpty()) {
            say(if (songs.size == 1) "Ya está descargada" else "Ya está todo descargado")
            return
        }
        if (networkBlocked()) {
            say("Estás con datos y tienes \"Solo con Wi-Fi\": conéctate a una red Wi-Fi para descargar")
            return
        }
        queue = queue + ids
        say(if (ids.size == 1) "Descargando…" else "Descargando ${ids.size} canciones…")
        startWorker()
    }

    fun cancelDownload(song: Song) {
        queue = queue - song.driveId
    }

    fun removeDownload(songs: List<Song>) {
        val ids = songs.filter { it.isOnline }.map { it.driveId }.toSet()
        queue = queue - ids
        ids.forEach { File(offlineDir, it).delete() }
        downloaded = downloaded - ids
    }

    fun removeAllDownloads() {
        queue = emptyList()
        offlineDir.listFiles()?.forEach { it.delete() }
        downloaded = emptySet()
    }

    val downloadsBytes: Long get() = offlineDir.listFiles()?.sumOf { it.length() } ?: 0L

    private fun startWorker() {
        if (worker?.isActive == true) return
        worker = scope.launch {
            var failed = 0
            var done = 0
            while (isActive) {
                val id = queue.firstOrNull() ?: break
                if (networkBlocked()) {
                    say("Descarga en pausa: \"Solo con Wi-Fi\" está activado y estás con datos")
                    break
                }
                progress = 0f
                val ok = runCatching { fetch(id) }.getOrElse { e -> if (e is OnlineMusic.DriveBlocked) null else false }
                if (ok == null) {
                    say("Google limitó las descargas por un rato. Se seguirá más tarde.")
                    break
                }
                if (ok) { downloaded = downloaded + id; done++ } else failed++
                queue = queue - id
            }
            progress = 0f
            when {
                failed > 0 -> say("No se pudieron descargar $failed canciones. Revisa tu conexión.")
                done > 1 && queue.isEmpty() -> say("Descarga lista · $done canciones sin conexión")
                done == 1 && queue.isEmpty() -> say("Descargada: ya la puedes escuchar sin conexión")
            }
        }
    }

    /** Baja el archivo entero a un .part y lo renombra al terminar (así nunca queda uno a medias). */
    private suspend fun fetch(id: String): Boolean = withContext(Dispatchers.IO) {
        val part = File(offlineDir, "$id.part")
        val metered = isMetered()
        val conn = OnlineMusic.openMedia(id, null)
        try {
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: -1L
            var read = 0L
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (id !in queue) return@withContext false.also { part.delete() } // cancelada
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (total > 0) progress = read.toFloat() / total
                    }
                }
            }
            addUsage(read, metered)
            part.renameTo(File(offlineDir, id))
        } catch (e: OnlineMusic.DriveBlocked) {
            part.delete(); throw e
        } catch (e: Exception) {
            part.delete(); false
        } finally {
            conn.disconnect()
        }
    }

    // ---------------- Datos usados ----------------

    /** Suma lo bajado por internet al mes actual (los contadores vuelven a cero cada mes). */
    @Synchronized
    fun addUsage(bytes: Long, metered: Boolean) {
        if (bytes <= 0) return
        rollMonth()
        if (metered) mobileBytes += bytes else wifiBytes += bytes
        prefs.edit { putLong("usage_wifi", wifiBytes); putLong("usage_mobile", mobileBytes) }
    }

    fun resetUsage() {
        wifiBytes = 0; mobileBytes = 0
        prefs.edit { putLong("usage_wifi", 0); putLong("usage_mobile", 0) }
    }

    private fun loadUsage() {
        wifiBytes = prefs.getLong("usage_wifi", 0)
        mobileBytes = prefs.getLong("usage_mobile", 0)
        rollMonth()
    }

    private fun rollMonth() {
        val c = Calendar.getInstance()
        val month = c.get(Calendar.YEAR) * 12 + c.get(Calendar.MONTH)
        if (prefs.getInt("usage_month", -1) != month) {
            wifiBytes = 0; mobileBytes = 0
            prefs.edit { putInt("usage_month", month); putLong("usage_wifi", 0); putLong("usage_mobile", 0) }
        }
    }

    private fun say(text: String) {
        notice = text
        notices++
    }
}

/** "1,2 GB", "340 MB", "12 KB". */
fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.1f GB".format(bytes / (1024.0 * 1024 * 1024)).replace('.', ',')
    bytes >= 1024L * 1024 -> "${bytes / (1024 * 1024)} MB"
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "0 MB"
}

/**
 * Borra lo escuchado hace más tiempo cuando la caché pasa del tamaño elegido. Como el de Media3,
 * pero el límite se puede cambiar sin reiniciar la app.
 */
@OptIn(UnstableApi::class)
private class SizeEvictor(private val maxBytes: () -> Long) : CacheEvictor {
    private val spans = TreeSet<CacheSpan> { a, b ->
        val t = a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp)
        if (t != 0) t else a.compareTo(b)
    }
    private var size = 0L

    override fun requiresCacheSpanTouches() = true
    override fun onCacheInitialized() = Unit

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != androidx.media3.common.C.LENGTH_UNSET.toLong()) evict(cache, length)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        spans.add(span); size += span.length
        evict(cache, 0)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        spans.remove(span); size -= span.length
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    fun trim(cache: Cache) = synchronized(cache) { evict(cache, 0) }

    private fun evict(cache: Cache, required: Long) {
        while (size + required > maxBytes() && spans.isNotEmpty()) {
            cache.removeSpan(spans.first())
        }
    }
}
