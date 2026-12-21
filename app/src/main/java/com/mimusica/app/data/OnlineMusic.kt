package com.mimusica.app.data

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.mimusica.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

/** En qué está la música online (para mostrarlo en pantalla). */
sealed interface OnlineState {
    /** Falta la clave de Drive en drive.properties: la app se compiló sin ella. */
    data object NoKey : OnlineState
    /** Todavía no se pegó el enlace de la carpeta. */
    data object NoFolder : OnlineState
    data object Idle : OnlineState
    data object Loading : OnlineState
    data class Error(val message: String) : OnlineState
}

/**
 * Música online desde una carpeta de Google Drive compartida "con el enlace".
 *
 * Tú subes la música a esa carpeta (desde la PC, arrastrando) y Nocturne la lista y la reproduce
 * por internet, sin ocuparte espacio en el teléfono. Se usa la API de Drive con una clave
 * restringida a esta app: cada petición lleva el paquete y la firma de Nocturne, así la clave no
 * sirve desde otro lado.
 *
 * La lista de canciones se guarda en el teléfono: al abrir la app se ve al instante (y la sesión
 * se puede retomar) aunque todavía no haya conexión.
 */
object OnlineMusic {

    private var store by mutableStateOf<List<Song>>(emptyList())

    /** Canciones de la carpeta, con las correcciones de la lista y tus ediciones ya aplicadas. */
    var songs: List<Song>
        get() = store
        private set(value) { store = value.map(OnlineEdits::apply) }
    var state by mutableStateOf<OnlineState>(OnlineState.Idle)
        private set
    var folderId by mutableStateOf<String?>(null)
        private set
    /** Cuándo se leyó la carpeta por última vez (ms), o 0. */
    var lastSync by mutableStateOf(0L)
        private set

    private lateinit var appContext: Context
    private val prefs get() = appContext.getSharedPreferences("online", Context.MODE_PRIVATE)
    private val catalogFile get() = File(appContext.filesDir, "online_catalog.json")
    private val artDir get() = File(appContext.filesDir, "online_art").apply { mkdirs() }

    private val apiKey: String get() = BuildConfig.DRIVE_API_KEY
    val hasKey: Boolean get() = apiKey.isNotBlank()

    /** Carpeta incluida en la app (DRIVE_FOLDER en drive.properties): enlace o id. */
    private val builtInFolder: String? get() = parseFolderId(BuildConfig.DRIVE_FOLDER)

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        OnlineStorage.init(appContext)
        OnlineEdits.init(appContext)
        // La carpeta elegida en la app; si no hay ninguna (app recién instalada u otro teléfono),
        // la que venga en drive.properties, salvo que el usuario la haya desconectado a propósito.
        folderId = prefs.getString("folder", null)
            ?: builtInFolder.takeUnless { prefs.getBoolean("disconnected", false) }
        lastSync = prefs.getLong("last_sync", 0L)
        songs = runCatching { readCatalog() }.getOrDefault(emptyList())
        // Versiones anteriores marcaban como "leída" una canción aunque Google hubiera bloqueado
        // la descarga: esas se vuelven a intentar una vez.
        if (!prefs.getBoolean("details_retry_v2", false)) {
            songs = songs.map { if (it.durationMs == 1L) it.copy(durationMs = 0L) else it }
            prefs.edit { putBoolean("details_retry_v2", true) }
        }
        state = idleState()
    }

    private fun idleState() = when {
        !hasKey -> OnlineState.NoKey
        folderId == null -> OnlineState.NoFolder
        else -> OnlineState.Idle
    }

    // ---------------- Carpeta ----------------

    /**
     * Saca el id de la carpeta de un enlace de Drive (…/folders/<id>, …?id=<id>) o del id pegado
     * tal cual. null si no parece un enlace de carpeta.
     */
    fun parseFolderId(text: String): String? {
        val t = text.trim()
        Regex("/folders/([A-Za-z0-9_-]{10,})").find(t)?.let { return it.groupValues[1] }
        Regex("[?&]id=([A-Za-z0-9_-]{10,})").find(t)?.let { return it.groupValues[1] }
        return t.takeIf { Regex("[A-Za-z0-9_-]{20,}").matches(it) }
    }

    fun setFolder(id: String) {
        if (id == folderId) return
        folderId = id
        prefs.edit { putString("folder", id); remove("last_sync"); remove("disconnected") }
        lastSync = 0L
        songs = emptyList()
        catalogFile.delete()
        state = idleState()
    }

    fun forgetFolder() {
        folderId = null
        prefs.edit { remove("folder"); remove("last_sync"); putBoolean("disconnected", true) }
        lastSync = 0L
        songs = emptyList()
        catalogFile.delete()
        artDir.listFiles()?.forEach { it.delete() }
        state = idleState()
    }

    // ---------------- Leer la carpeta ----------------

    /** Al abrir la app: si hace rato que no se lee la carpeta, se actualiza en segundo plano. */
    suspend fun refreshIfStale(maxAgeMs: Long = 10 * 60_000L) {
        if (folderId != null && System.currentTimeMillis() - lastSync > maxAgeMs) refresh()
    }

    /** Vuelve a leer la carpeta (y sus subcarpetas) y luego completa título, artista y portada. */
    suspend fun refresh() {
        val folder = folderId ?: return
        if (!hasKey) { state = OnlineState.NoKey; return }
        // Si una lectura anterior se quedó colgada (más de 2 minutos), se permite empezar otra.
        if (state == OnlineState.Loading && System.currentTimeMillis() - refreshStart < 120_000L) return
        refreshStart = System.currentTimeMillis()
        state = OnlineState.Loading
        try {
            val files = withContext(Dispatchers.IO) { listAudio(folder) }
            val known = songs.associateBy { it.driveId }
            songs = files.map { f ->
                val old = known[f.id]
                val fresh = f.toSong()
                when {
                    old == null || old.sizeBytes != f.size -> fresh // nueva, o con otro contenido
                    // Solo se renombró o se movió de carpeta: mismo archivo. Se conserva lo ya leído
                    // (duración, portada, fecha de subida) para no volver a descargarla.
                    old.path != fresh.path -> fresh.copy(durationMs = old.durationMs, dateAdded = old.dateAdded)
                    else -> old
                }
            }
            lastSync = System.currentTimeMillis()
            prefs.edit { putLong("last_sync", lastSync) }
            withContext(Dispatchers.IO) { writeCatalog(songs) }
            state = OnlineState.Idle
            completeDetails()
        } catch (e: DriveException) {
            state = OnlineState.Error(e.message ?: "No se pudo leer la carpeta")
        } catch (e: IOException) {
            state = OnlineState.Error("Sin conexión a internet")
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            // Se cortó a medias (por ejemplo, al cambiar de pestaña): no puede quedar "Leyendo…" para siempre.
            if (state == OnlineState.Loading) state = idleState()
            throw e
        } catch (e: Exception) {
            state = OnlineState.Error("No se pudo leer la carpeta (${e.javaClass.simpleName})")
        }
    }

    private var refreshStart = 0L

    private class DriveFile(val id: String, val name: String, val mime: String, val size: Long, val modified: Long, val folder: String)

    private class DriveException(message: String) : Exception(message)

    private fun listAudio(rootId: String): List<DriveFile> {
        val out = mutableListOf<DriveFile>()
        // Subcarpetas: hasta 4 niveles (Artista/Álbum/… alcanza de sobra).
        fun walk(id: String, path: String, depth: Int) {
            var pageToken: String? = null
            do {
                val q = "'$id' in parents and trashed = false"
                val url = "$API/files?q=${q.enc()}&pageSize=1000" +
                    "&fields=${"nextPageToken,files(id,name,mimeType,size,modifiedTime)".enc()}" +
                    "&supportsAllDrives=true&includeItemsFromAllDrives=true&key=$apiKey" +
                    (pageToken?.let { "&pageToken=${it.enc()}" } ?: "")
                val json = JSONObject(get(url))
                val arr = json.optJSONArray("files") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val name = o.getString("name")
                    val mime = o.optString("mimeType")
                    when {
                        mime == FOLDER_MIME -> if (depth < 4) walk(o.getString("id"), if (path.isEmpty()) name else "$path/$name", depth + 1)
                        isAudio(name, mime) -> out += DriveFile(
                            id = o.getString("id"), name = name, mime = mime.ifBlank { "audio/mpeg" },
                            size = o.optString("size").toLongOrNull() ?: 0L,
                            modified = runCatching { Instant.parse(o.getString("modifiedTime")).toEpochMilli() }.getOrDefault(0L),
                            folder = path,
                        )
                    }
                }
                pageToken = json.optString("nextPageToken").ifBlank { null }
            } while (pageToken != null)
        }
        walk(rootId, "", 0)
        return out
    }

    private fun isAudio(name: String, mime: String) =
        mime.startsWith("audio/") || name.substringAfterLast('.', "").lowercase() in AUDIO_EXT

    /** Mientras no se lean las etiquetas: "Artista - Título.mp3" o solo el nombre del archivo. */
    private fun DriveFile.toSong(): Song {
        val base = name.substringBeforeLast('.')
        val parts = base.split(" - ", limit = 2)
        val (artist, title) = if (parts.size == 2) parts[0].trim() to parts[1].trim() else "Desconocido" to base.trim()
        val songId = stableId(id)
        return Song(
            id = songId,
            title = title.ifBlank { name },
            artist = artist.ifBlank { "Desconocido" },
            album = folder.substringAfterLast('/').ifBlank { "Música online" },
            albumId = songId,
            durationMs = 0L,
            dateAdded = modified / 1000,
            sizeBytes = size,
            mimeType = mime,
            path = "$ONLINE_PREFIX$id/${if (folder.isEmpty()) "" else "$folder/"}$name",
            uri = Uri.parse(streamUrl(id)),
        )
    }

    // ---------------- Título, artista y portada ----------------

    /**
     * Lee las etiquetas de cada canción nueva descargando solo su comienzo (ahí van título,
     * artista y portada en MP3 y FLAC), no el archivo entero. Para no gastar datos móviles se hace
     * solo con Wi-Fi; con datos, se queda el nombre del archivo hasta la próxima vez.
     */
    private suspend fun completeDetails() {
        if (isMetered()) return
        // De a pocas y con pausa: cientos de descargas seguidas hacen que Google crea que es un bot
        // y bloquee la conexión un rato (también para escuchar). El resto, la próxima vez.
        val pending = songs.filter { it.durationMs == 0L }.take(DETAILS_PER_RUN)
        if (pending.isEmpty()) return
        var done = 0
        for (song in pending) {
            if (folderId == null) break
            val better = try {
                withContext(Dispatchers.IO) { readDetails(song) }
            } catch (e: DriveBlocked) {
                break // Google está limitando: se deja para más tarde sin marcar nada.
            } ?: continue
            songs = songs.map { if (it.id == song.id) better else it }
            if (++done % 10 == 0) withContext(Dispatchers.IO) { writeCatalog(songs) }
            delay(DETAILS_PAUSE_MS)
        }
        withContext(Dispatchers.IO) { writeCatalog(songs) }
    }

    private fun readDetails(song: Song): Song? {
        val ext = song.path.substringAfterLast('.', "mp3")
        val tmp = File(appContext.cacheDir, "online_head.$ext")
        try {
            val conn = openMedia(song.driveId, "bytes=0-${HEAD_BYTES - 1}")
            conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(tmp.absolutePath)
                fun tag(key: Int) = r.extractMetadata(key)?.let(TextFix::repair)?.trim()?.ifBlank { null }
                r.embeddedPicture?.let { saveArt(song.id, it) }
                // La duración no se puede medir con un pedazo: se calcula con el tamaño y el bitrate.
                val bitrate = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
                val duration = if (bitrate != null && bitrate > 0) song.sizeBytes * 8_000 / bitrate else 1L
                return song.copy(
                    title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: song.title,
                    artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: song.artist,
                    album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: song.album,
                    durationMs = duration.coerceAtLeast(1L),
                )
            } finally {
                r.release()
            }
        } catch (e: DriveBlocked) {
            throw e
        } catch (e: java.io.IOException) {
            return null // Sin conexión o corte: se reintenta la próxima vez.
        } catch (e: Exception) {
            // Formato que guarda las etiquetas al final (algunos M4A): se queda el nombre del archivo.
            return song.copy(durationMs = 1L)
        } finally {
            tmp.delete()
        }
    }

    /** Vuelve a aplicar correcciones y ediciones (después de editar una canción). */
    internal fun reapplyEdits() {
        songs = songs
        runCatching { writeCatalog(songs) }
    }

    /** La duración real llega al reproducirla: se guarda para que la lista la muestre bien. */
    fun updateDuration(songId: Long, durationMs: Long) {
        val song = songs.firstOrNull { it.id == songId } ?: return
        if (durationMs <= 0 || kotlin.math.abs(song.durationMs - durationMs) < 1000) return
        songs = songs.map { if (it.id == songId) it.copy(durationMs = durationMs) else it }
        runCatching { writeCatalog(songs) }
    }

    private fun saveArt(songId: Long, bytes: ByteArray) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= ART_PX) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return
        artFile(songId).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        bmp.recycle()
    }

    /** Portada guardada de una canción online (puede no existir). */
    fun artFile(songId: Long): File = File(artDir, "$songId.jpg")

    fun art(songId: Long): File? = artFile(songId).takeIf { it.exists() }

    // ---------------- Red ----------------

    /** Dirección para escuchar el archivo (Drive acepta saltar a cualquier punto: se puede adelantar). */
    fun streamUrl(fileId: String) = "$API/files/$fileId?alt=media&key=$apiKey"

    /**
     * Dirección de repuesto, la de "Descargar" de Drive (sin clave, sirve para archivos públicos).
     * Se usa cuando Google bloquea la de la API por un rato ("tráfico automatizado").
     */
    fun backupStreamUrl(fileId: String) = "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t"

    /** Id del archivo de Drive dentro de una dirección de streamUrl (null si no es una de ellas). */
    fun driveIdFromUrl(url: String): String? =
        Regex("googleapis\\.com/drive/v3/files/([A-Za-z0-9_-]+)\\?alt=media").find(url)?.groupValues?.get(1)

    /** Hasta cuándo se evita la dirección de la API porque Google la bloqueó. */
    @Volatile private var apiBlockedUntil = 0L
    val apiBlocked: Boolean get() = System.currentTimeMillis() < apiBlockedUntil
    fun markApiBlocked() { apiBlockedUntil = System.currentTimeMillis() + API_BLOCK_MS }

    /**
     * Abre un archivo (o un pedazo, con [range]) probando la API y, si Google la bloqueó,
     * la dirección de repuesto. Si las dos están bloqueadas lanza [DriveBlocked].
     */
    internal fun openMedia(fileId: String, range: String?): HttpURLConnection {
        val urls = if (apiBlocked) listOf(backupStreamUrl(fileId)) else listOf(streamUrl(fileId), backupStreamUrl(fileId))
        for (url in urls) {
            val conn = open(url).apply {
                instanceFollowRedirects = true
                range?.let { setRequestProperty("Range", it) }
            }
            val code = conn.responseCode
            if (code in 200..299) return conn
            conn.disconnect()
            if (code != 403 && code != 429) throw java.io.IOException("Drive respondió $code")
            if (url.startsWith(API)) markApiBlocked()
        }
        throw DriveBlocked()
    }

    internal class DriveBlocked : Exception()

    /**
     * Cabeceras que identifican a Nocturne ante Google: la clave está restringida a esta app
     * (paquete + huella de la firma) y sin ellas Drive la rechaza.
     */
    val headers: Map<String, String> by lazy {
        mapOf("X-Android-Package" to appContext.packageName, "X-Android-Cert" to signatureSha1())
    }

    private fun signatureSha1(): String = runCatching {
        val pm = appContext.packageManager
        val signature = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
        }
        MessageDigest.getInstance("SHA-1").digest(signature!!.toByteArray()).joinToString("") { "%02X".format(it) }
    }.getOrDefault("")

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }

    private fun get(url: String): String {
        val conn = open(url)
        val code = conn.responseCode
        if (code in 200..299) return conn.inputStream.use { it.readBytes().decodeToString() }
        val body = runCatching { conn.errorStream?.use { it.readBytes().decodeToString() } }.getOrNull().orEmpty()
        throw DriveException(
            when {
                code == 404 -> "No se encontró la carpeta. Revisa que esté compartida como \"Cualquier persona con el enlace\"."
                code == 403 && ("has not been used" in body || "is disabled" in body) ->
                    "La Google Drive API no está activada en tu proyecto de Google Cloud."
                code == 403 && "blocked" in body.lowercase() ->
                    "Google rechazó la clave: revisa que esté restringida a com.mimusica.app con la huella SHA-1 correcta."
                code == 400 && "API key not valid" in body -> "La clave de Drive no es válida."
                code == 403 || code == 429 -> "Google limitó las consultas por un rato. Prueba más tarde."
                else -> "Drive respondió con un error ($code)."
            },
        )
    }

    private fun isMetered(): Boolean =
        appContext.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true

    private fun String.enc() = URLEncoder.encode(this, "UTF-8")

    // ---------------- Guardado ----------------

    private fun writeCatalog(list: List<Song>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject()
                    .put("drive", s.driveId).put("title", s.title).put("artist", s.artist).put("album", s.album)
                    .put("duration", s.durationMs).put("date", s.dateAdded).put("size", s.sizeBytes)
                    .put("mime", s.mimeType).put("path", s.path),
            )
        }
        val tmp = File(catalogFile.path + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(catalogFile)
    }

    private fun readCatalog(): List<Song> {
        if (!catalogFile.exists()) return emptyList()
        val arr = JSONArray(catalogFile.readText())
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val drive = o.getString("drive")
            val id = stableId(drive)
            Song(
                id = id, title = o.getString("title"), artist = o.getString("artist"), album = o.getString("album"),
                albumId = id, durationMs = o.getLong("duration"), dateAdded = o.getLong("date"),
                sizeBytes = o.getLong("size"), mimeType = o.getString("mime"), path = o.getString("path"),
                uri = Uri.parse(streamUrl(drive)),
            )
        }
    }

    /**
     * Id numérico fijo para cada archivo de Drive (las estadísticas, Me gusta y playlists guardan
     * números). Siempre negativo: así nunca choca con las canciones del teléfono.
     */
    private fun stableId(driveId: String): Long =
        -(UUID.nameUUIDFromBytes(driveId.toByteArray()).mostSignificantBits and Long.MAX_VALUE) - 1

    private const val API = "https://www.googleapis.com/drive/v3"
    private const val FOLDER_MIME = "application/vnd.google-apps.folder"
    private val AUDIO_EXT = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav")
    private const val HEAD_BYTES = 512 * 1024
    private const val DETAILS_PER_RUN = 50
    private const val DETAILS_PAUSE_MS = 1_500L
    private const val API_BLOCK_MS = 60 * 60_000L
    private const val ART_PX = 512
    const val ONLINE_PREFIX = "online:"
}

/** Canción de la carpeta online (no está guardada en el teléfono). */
val Song.isOnline: Boolean get() = path.startsWith(OnlineMusic.ONLINE_PREFIX)

/** Id del archivo en Google Drive (solo para canciones online). */
val Song.driveId: String get() = path.removePrefix(OnlineMusic.ONLINE_PREFIX).substringBefore('/')
