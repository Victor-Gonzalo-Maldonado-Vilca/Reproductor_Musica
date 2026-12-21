package com.mimusica.app.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONObject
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
    /** Carpeta privada de las versiones anteriores (se vacía sola al mover las canciones a Descargas). */
    private val legacyDir get() = File(appContext.filesDir, "online_offline").apply { mkdirs() }
    private val workDir get() = File(appContext.cacheDir, "online_dl").apply { mkdirs() }
    /** Cada descarga: id de Drive → dirección del archivo en Descargas/Nocturne y su tamaño. */
    private var saved = mapOf<String, Pair<String, Long>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var worker: Job? = null
    private var cacheInstance: SimpleCache? = null
    private val evictor = SizeEvictor { cacheLimitMb * 1024L * 1024L }

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        wifiOnly = prefs.getBoolean("wifi_only", false)
        cacheLimitMb = prefs.getInt("cache_mb", 1024)
        saved = loadSaved()
        legacyDir.listFiles()?.filter { it.name.endsWith(".part") }?.forEach { it.delete() }
        downloaded = saved.keys + legacyIds()
        workDir.listFiles()?.forEach { it.delete() }
        loadUsage()
        // En segundo plano: quitar las que borraste desde otra app y mover las antiguas a Descargas.
        scope.launch { pruneMissing(); migrateLegacy() }
    }

    private fun legacyIds() = legacyDir.listFiles()?.filter { !it.name.endsWith(".part") }?.map { it.name }?.toSet() ?: emptySet()

    private fun loadSaved(): Map<String, Pair<String, Long>> = runCatching {
        val o = JSONObject(prefs.getString("saved", "{}")!!)
        o.keys().asSequence().associateWith { k -> o.getJSONObject(k).let { it.getString("u") to it.getLong("s") } }
    }.getOrDefault(emptyMap())

    private fun persistSaved() {
        val o = JSONObject()
        saved.forEach { (id, v) -> o.put(id, JSONObject().put("u", v.first).put("s", v.second)) }
        prefs.edit { putString("saved", o.toString()) }
    }

    private fun exists(uri: String): Boolean = runCatching {
        val u = Uri.parse(uri)
        if (u.scheme == "file") File(u.path!!).exists()
        else appContext.contentResolver.query(u, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.moveToFirst() } == true
    }.getOrDefault(false)

    /** Si borraste un archivo de Descargas/Nocturne desde otra app, deja de contar como descargado. */
    private fun pruneMissing() {
        val gone = saved.filter { !exists(it.value.first) }.keys
        if (gone.isEmpty()) return
        saved = saved - gone
        persistSaved()
        downloaded = downloaded - gone
    }

    private suspend fun migrateLegacy() {
        for (id in legacyIds()) {
            val song = OnlineMusic.songs.firstOrNull { it.driveId == id } ?: continue
            val file = File(legacyDir, id)
            val ok = runCatching { publish(song, file, copy = true) }.getOrDefault(false)
            if (ok) file.delete()
        }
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
    private fun offlineUriOf(driveId: String): Uri? =
        saved[driveId]?.first?.let(Uri::parse)
            ?: File(legacyDir, driveId).takeIf { it.exists() }?.let(Uri::fromFile)

    /** Si la dirección es de una canción descargada, la del archivo en el teléfono. */
    fun offlineUri(url: String): Uri? =
        OnlineMusic.driveIdFromUrl(url)?.takeIf { it in downloaded }?.let(::offlineUriOf)

    private fun deleteSaved(driveId: String) {
        saved[driveId]?.first?.let { u -> runCatching { appContext.contentResolver.delete(Uri.parse(u), null, null) } }
        File(legacyDir, driveId).delete()
    }

    fun download(songs: List<Song>) {
        val ids = songs.filter { it.isOnline && !SongLinks.hasLocal(it) }.map { it.driveId }.filter { it !in downloaded && it !in queue }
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
        ids.forEach { deleteSaved(it) }
        saved = saved - ids
        persistSaved()
        downloaded = downloaded - ids
    }

    fun removeAllDownloads() {
        queue = emptyList()
        saved.keys.forEach { deleteSaved(it) }
        legacyDir.listFiles()?.forEach { it.delete() }
        saved = emptyMap()
        persistSaved()
        downloaded = emptySet()
    }

    val downloadsBytes: Long get() = saved.values.sumOf { it.second } + (legacyDir.listFiles()?.sumOf { it.length() } ?: 0L)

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

    /**
     * Baja el archivo entero a la carpeta de trabajo (nunca queda uno a medias), le pone las etiquetas
     * y lo guarda en Descargas/Nocturne con el nombre "Artista - Título".
     */
    private suspend fun fetch(id: String): Boolean = withContext(Dispatchers.IO) {
        val part = File(workDir, "$id.part")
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
            val song = OnlineMusic.songs.firstOrNull { it.driveId == id } ?: return@withContext false.also { part.delete() }
            publish(song, part, copy = false)
        } catch (e: OnlineMusic.DriveBlocked) {
            part.delete(); throw e
        } catch (e: Exception) {
            part.delete(); false
        } finally {
            conn.disconnect()
        }
    }

    private class Format(val ext: String, val mime: String)

    /** El formato real se ve dentro del archivo: hay ".mp3" de Drive que en verdad son M4A. */
    private fun detectFormat(file: File): Format {
        val h = ByteArray(12)
        file.inputStream().use { it.read(h) }
        fun at(i: Int, text: String) = text.indices.all { h[i + it] == text[it].code.toByte() }
        return when {
            at(4, "ftyp") -> Format("m4a", "audio/mp4")
            at(0, "fLaC") -> Format("flac", "audio/flac")
            at(0, "OggS") -> Format("ogg", "audio/ogg")
            at(0, "RIFF") -> Format("wav", "audio/x-wav")
            else -> Format("mp3", "audio/mpeg")
        }
    }

    private fun safeName(text: String) = text.replace(Regex("[\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().trimEnd('.')

    /**
     * Pone [source] en Descargas/Nocturne con sus etiquetas. Con [copy] el original no se toca
     * (así, si algo falla, la descarga antigua sigue en su sitio).
     */
    private suspend fun publish(song: Song, source: File, copy: Boolean): Boolean = withContext(Dispatchers.IO) {
        val fmt = detectFormat(source)
        val work = File(workDir, "${song.driveId}.${fmt.ext}")
        try {
            if (copy) source.copyTo(work, overwrite = true) else source.renameTo(work)
            val cover = OnlineMusic.art(song.id)?.readBytes()
            SongFiles.tagLocalFile(
                work, song.title,
                song.artist.takeIf { it != UNKNOWN_ARTIST && it != "Artista desconocido" }.orEmpty(),
                song.album.takeIf { it != "Álbum desconocido" }.orEmpty(), cover,
            )
            val name = (if (song.artist == UNKNOWN_ARTIST) safeName(song.title) else safeName("${song.artist} - ${song.title}"))
                .ifBlank { song.driveId } + "." + fmt.ext
            val uri = store(work, name, fmt) ?: return@withContext false
            saved = saved + (song.driveId to (uri.toString() to work.length()))
            persistSaved()
            downloaded = downloaded + song.driveId
            true
        } finally {
            work.delete()
            if (!copy) source.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun store(file: File, name: String, fmt: Format): Uri? {
        val resolver = appContext.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, fmt.mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Nocturne")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            return try {
                resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                uri
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                null
            }
        }
        // Android 8 y 9: carpeta pública con el permiso de escritura clásico.
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Nocturne").apply { mkdirs() }
        val dest = File(dir, name)
        return runCatching {
            file.copyTo(dest, overwrite = true)
            android.media.MediaScannerConnection.scanFile(appContext, arrayOf(dest.path), null, null)
            Uri.fromFile(dest)
        }.getOrNull()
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
