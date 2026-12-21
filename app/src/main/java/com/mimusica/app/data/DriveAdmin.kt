package com.mimusica.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Edición de canciones directamente en tu Drive (solo con el modo administrador de [DriveAccount]).
 *
 * Guardar una canción hace esto: baja el archivo, le escribe título, artista, álbum y portada DENTRO,
 * lo sube de vuelta al mismo archivo de Drive (mismo id: no se pierden estadísticas ni Me gusta) y lo
 * renombra como "Artista - Título". Drive guarda las versiones anteriores un tiempo, así que un error
 * se puede recuperar desde Drive (clic derecho → Administrar versiones).
 */
object DriveAdmin {
    var saving by mutableStateOf(false)
        private set
    /** Mientras se suben canciones: cuántas van y cuántas son (0 de 0 = nada en curso). */
    var uploadDone by mutableStateOf(0)
        private set
    var uploadTotal by mutableStateOf(0)
        private set
    val uploading get() = uploadTotal > 0
    /** Cuántas operaciones en Drive hay en curso (subir, editar, eliminar): la burbuja de carga las muestra. */
    var working by mutableStateOf(0)
        private set
    /** Avance de lo que se está haciendo, de 0 a 1; -1 si no se puede medir (la burbuja gira sin porcentaje). */
    var progress by mutableFloatStateOf(-1f)
        private set
    /** Texto corto bajo la burbuja: "2/5", "Guardando"… */
    var label by mutableStateOf("")
        private set

    private fun begin(text: String, start: Float = -1f) { working++; label = text; progress = start }
    private fun end() { working--; if (working <= 0) { working = 0; progress = -1f; label = "" } }

    /** Copia avisando del avance (0 a 1) según el tamaño total. */
    private fun copyWithProgress(input: InputStream, out: OutputStream, total: Long, report: (Float) -> Unit) {
        val buf = ByteArray(64 * 1024)
        var read = 0L
        var last = -1
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            read += n
            if (total > 0) {
                val pct = (read * 100 / total).toInt()
                if (pct != last) { last = pct; report((read.toFloat() / total).coerceIn(0f, 1f)) }
            }
        }
    }

    // Mismas reglas que tools/renombrar_drive.py, para que los nombres sigan el mismo estilo.
    private val BAD = mapOf("<" to "", ">" to "", ":" to " -", "\"" to "", "/" to "-", "\\" to "-", "|" to "-", "?" to "", "*" to "-")

    private fun clean(text: String): String {
        var name = text
        if ("?" in name) name = name.replace("¿", "")
        BAD.forEach { (k, v) -> name = name.replace(k, v) }
        return name.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").trim(' ', '.').take(180)
    }

    private fun Song.driveName() = path.substringAfterLast('/')
    private fun Song.driveFolder() = path.removePrefix(OnlineMusic.ONLINE_PREFIX + driveId + "/").substringBeforeLast('/', "")

    /** Nombre nuevo del archivo: "Artista - Título.ext" (o "Título.ext" sin artista), sin pisar a otro de la carpeta. */
    private fun newName(song: Song, tags: SongTags): String {
        val old = song.driveName()
        val ext = old.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        val artist = tags.artist.trim()
        val base = clean(if (artist.isEmpty()) tags.title else "$artist - ${tags.title}").ifEmpty { return old }
        val folder = song.driveFolder()
        val others = OnlineMusic.songs.filter { it.driveId != song.driveId && it.driveFolder() == folder }.map { it.driveName().lowercase() }.toSet()
        var wanted = base + ext
        var n = 2
        while (wanted.lowercase() in others) { wanted = "$base ($n)$ext"; n++ }
        return wanted
    }

    /** Devuelve null si salió bien, o el motivo del error. Si falla, el archivo de Drive queda como estaba. */
    suspend fun saveSong(context: Context, song: Song, tags: SongTags, cover: SongCover?): String? {
        if (saving) return "Ya hay un guardado en curso"
        val token = DriveAccount.adminToken(context) ?: return "Hace falta activar de nuevo el modo administrador (Ajustes → Cuenta)."
        saving = true
        begin("Guardando", 0f)
        val dir = File(context.cacheDir, "admin_edit").apply { mkdirs() }
        var file: File? = null
        try {
            return withContext(Dispatchers.IO) {
                // 1. Bajar el archivo completo.
                val raw = File(dir, "${song.driveId}.part")
                download(token, song.driveId, raw) { progress = it * 0.45f }?.let { return@withContext it }
                // 2. Ponerle un nombre con la extensión real (hay ".mp3" que en verdad son M4A) y escribir las etiquetas.
                val ext = if (isM4a(raw)) "m4a" else song.driveName().substringAfterLast('.', "mp3").lowercase()
                file = File(dir, "${song.driveId}.$ext").also { raw.renameTo(it) }
                val tagged = SongFiles.tagLocalFile(
                    file!!, tags.title.trim(), tags.artist.trim(), tags.album.trim(), cover?.jpeg,
                )
                progress = 0.5f
                if (tagged.isFailure) return@withContext "No se pudieron escribir las etiquetas en este formato (no se cambió nada en Drive)."
                // 3. Subirlo al mismo archivo de Drive, con el nombre nuevo.
                upload(token, song, file!!, newName(song, tags)) { progress = 0.5f + it * 0.5f }?.let { return@withContext it }
                // 4. Lo escuchado antes está en la caché con el contenido viejo: se olvida.
                runCatching { OnlineStorage.cache(context).removeResource(song.driveId) }
                null
            }
        } catch (e: Exception) {
            return e.message ?: "Sin conexión"
        } finally {
            saving = false
            end()
            dir.listFiles()?.forEach { it.delete() }
        }
    }

    /**
     * Sube canciones del teléfono a la carpeta de Drive. El nombre queda como "Artista - Título" si el archivo
     * trae esas etiquetas; si no, con su nombre de siempre. Devuelve cuántas se subieron y el primer error, si hubo.
     */
    suspend fun addSongs(context: Context, uris: List<android.net.Uri>): Pair<Int, String?> {
        if (uploading || uris.isEmpty()) return 0 to null
        val token = DriveAccount.adminToken(context)
            ?: return 0 to "Hace falta activar de nuevo el modo administrador (Ajustes → Cuenta)."
        val folder = OnlineMusic.folderId ?: return 0 to "No hay carpeta de música conectada."
        uploadDone = 0; uploadTotal = uris.size
        begin(if (uris.size == 1) "Subiendo" else "1/${uris.size}", 0f)
        var ok = 0
        var firstError: String? = null
        try {
            // Nombres ya usados en la carpeta principal, para no repetir ninguno.
            val taken = OnlineMusic.songs.filter { it.driveFolder().isEmpty() }.map { it.driveName().lowercase() }.toMutableSet()
            for (uri in uris) {
                val err = withContext(Dispatchers.IO) {
                    runCatching { uploadNew(context, token, folder, uri, taken) { f -> progress = (uploadDone + f) / uris.size } }.getOrElse { it.message ?: "Sin conexión" }
                }
                if (err == null) ok++ else if (firstError == null) firstError = err
                uploadDone++
                if (uris.size > 1 && uploadDone < uris.size) label = "${uploadDone + 1}/${uris.size}"
            }
        } finally {
            uploadTotal = 0; uploadDone = 0
            end()
        }
        if (ok > 0) runCatching { OnlineMusic.refresh() }
        return ok to firstError
    }

    private fun uploadNew(context: Context, token: String, folder: String, uri: android.net.Uri, taken: MutableSet<String>, onProgress: (Float) -> Unit): String? {
        val resolver = context.contentResolver
        var display = "cancion.mp3"
        var size = -1L
        resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { display = it }
                size = c.getLong(1)
            }
        }
        if (size <= 0) return "No se pudo leer \"$display\""
        val ext = display.substringAfterLast('.', "mp3").lowercase().let { ".$it" }
        // Si trae título y artista, el nombre sigue el estilo "Artista - Título".
        val (title, artist) = runCatching {
            val r = android.media.MediaMetadataRetriever()
            try {
                r.setDataSource(context, uri)
                r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim() to
                    r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim()
            } finally { r.release() }
        }.getOrDefault("" to "")
        val base = if (title.isNotEmpty() && artist.isNotEmpty()) clean("$artist - $title") else clean(display.substringBeforeLast('.'))
        var name = base.ifEmpty { "cancion" } + ext
        var n = 2
        while (name.lowercase() in taken) { name = "$base ($n)$ext"; n++ }
        taken.add(name.lowercase())

        val mime = resolver.getType(uri)?.takeIf { it.startsWith("audio/") } ?: "audio/mpeg"
        val start = URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&supportsAllDrives=true").openConnection() as HttpURLConnection
        val location: String
        try {
            start.requestMethod = "POST"
            start.setRequestProperty("Authorization", "Bearer $token")
            start.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            start.setRequestProperty("X-Upload-Content-Type", mime)
            start.setRequestProperty("X-Upload-Content-Length", size.toString())
            start.doOutput = true
            start.outputStream.use {
                it.write(JSONObject().put("name", name).put("parents", org.json.JSONArray().put(folder)).toString().toByteArray())
            }
            if (start.responseCode !in 200..299) return error(start)
            location = start.getHeaderField("Location") ?: return "Drive no aceptó la subida"
        } finally { start.disconnect() }

        val put = URL(location).openConnection() as HttpURLConnection
        try {
            put.requestMethod = "PUT"
            put.setFixedLengthStreamingMode(size)
            put.setRequestProperty("Content-Type", mime)
            put.doOutput = true
            (resolver.openInputStream(uri) ?: return "No se pudo abrir \"$display\"").use { i -> put.outputStream.use { copyWithProgress(i, it, size, onProgress) } }
            return if (put.responseCode in 200..299) null else error(put)
        } finally { put.disconnect() }
    }

    /** Manda la canción a la papelera de Drive (no se borra para siempre: se recupera desde Drive). Null si salió bien. */
    suspend fun trash(context: Context, song: Song): String? {
        val token = DriveAccount.adminToken(context) ?: return "Hace falta activar de nuevo el modo administrador (Ajustes → Cuenta)."
        begin("Eliminando")
        return try { withContext(Dispatchers.IO) {
            runCatching {
                val c = URL("https://www.googleapis.com/drive/v3/files/${song.driveId}?supportsAllDrives=true").openConnection() as HttpURLConnection
                try {
                    c.requestMethod = "POST"
                    c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
                    c.setRequestProperty("Authorization", "Bearer $token")
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    c.doOutput = true
                    c.outputStream.use { it.write("""{"trashed":true}""".toByteArray()) }
                    if (c.responseCode in 200..299) null else error(c)
                } finally { c.disconnect() }
            }.getOrElse { it.message ?: "Sin conexión" }
        } } finally { end() }
    }

    private fun isM4a(f: File): Boolean {
        val h = ByteArray(8)
        f.inputStream().use { it.read(h) }
        return String(h, 4, 4, Charsets.ISO_8859_1) == "ftyp"
    }

    private fun download(token: String, id: String, to: File, onProgress: (Float) -> Unit): String? {
        val c = URL("https://www.googleapis.com/drive/v3/files/$id?alt=media&supportsAllDrives=true").openConnection() as HttpURLConnection
        try {
            c.setRequestProperty("Authorization", "Bearer $token")
            if (c.responseCode != 200) return error(c)
            val total = c.contentLengthLong
            c.inputStream.use { i -> to.outputStream().use { copyWithProgress(i, it, total, onProgress) } }
            return null
        } finally { c.disconnect() }
    }

    /** Sube el contenido nuevo al archivo [song] y le pone [name], en una sola operación (subida reanudable). */
    private fun upload(token: String, song: Song, file: File, name: String, onProgress: (Float) -> Unit): String? {
        val start = URL("https://www.googleapis.com/upload/drive/v3/files/${song.driveId}?uploadType=resumable&supportsAllDrives=true")
            .openConnection() as HttpURLConnection
        val location: String
        try {
            start.requestMethod = "POST"
            start.setRequestProperty("X-HTTP-Method-Override", "PATCH") // HttpURLConnection no sabe hacer PATCH
            start.setRequestProperty("Authorization", "Bearer $token")
            start.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            start.setRequestProperty("X-Upload-Content-Type", song.mimeType.ifBlank { "audio/mpeg" })
            start.setRequestProperty("X-Upload-Content-Length", file.length().toString())
            start.doOutput = true
            start.outputStream.use { it.write(JSONObject().put("name", name).toString().toByteArray()) }
            if (start.responseCode !in 200..299) return error(start)
            location = start.getHeaderField("Location") ?: return "Drive no aceptó la subida"
        } finally { start.disconnect() }

        val put = URL(location).openConnection() as HttpURLConnection
        try {
            put.requestMethod = "PUT"
            put.setFixedLengthStreamingMode(file.length())
            put.setRequestProperty("Content-Type", song.mimeType.ifBlank { "audio/mpeg" })
            put.doOutput = true
            file.inputStream().use { i -> put.outputStream.use { copyWithProgress(i, it, file.length(), onProgress) } }
            return if (put.responseCode in 200..299) null else error(put)
        } finally { put.disconnect() }
    }

    private fun error(c: HttpURLConnection): String {
        val body = c.errorStream?.bufferedReader()?.readText().orEmpty()
        val reason = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrDefault("")
        return "Drive respondió ${c.responseCode}" + if (reason.isNotEmpty()) ": $reason" else ""
    }
}
