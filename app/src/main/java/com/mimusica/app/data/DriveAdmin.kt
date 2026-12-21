package com.mimusica.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Un archivo de Drive que se va a renombrar. */
class RenameItem(val id: String, val oldName: String, val newName: String)

/**
 * Acciones de administrador sobre la carpeta de Drive. Todas usan la cuenta de Google con modo
 * administrador activo ([DriveAccount]); Drive rechaza lo que esa cuenta no pueda hacer.
 *
 * Renombrar: pone cada archivo como "Artista - Título.ext" según lo que Nocturne muestra (lista de
 * correcciones y tus ediciones). Drive conserva el mismo id, así que no se pierden estadísticas ni Me gusta.
 */
object DriveAdmin {
    var running by mutableStateOf(false)
        private set
    var done by mutableIntStateOf(0)
        private set
    var total by mutableIntStateOf(0)
        private set
    var message by mutableStateOf("")

    /** Cuántos cambios se pueden deshacer (de la última tanda). */
    var undoCount by mutableIntStateOf(0)
        private set

    private lateinit var undoFile: File

    fun init(context: Context) {
        if (::undoFile.isInitialized) return
        undoFile = File(context.filesDir, "drive_rename_undo.json")
        undoCount = readUndo().size
    }

    // ---------------- Vista previa ----------------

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

    /** Qué archivos cambiarían de nombre. No toca nada. */
    fun plan(): List<RenameItem> {
        val songs = OnlineMusic.songs
        // Nombres que ya existen en cada carpeta (sin distinguir mayúsculas, como Drive para escritorio).
        val taken = songs.map { it.driveFolder() to it.driveName().lowercase() }.toMutableSet()
        val out = mutableListOf<RenameItem>()
        for (song in songs) {
            val old = song.driveName()
            val ext = old.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
            val base = clean(if (song.artist == UNKNOWN_ARTIST) song.title else "${song.artist} - ${song.title}")
            if (base.isEmpty()) continue
            var wanted = base + ext
            if (wanted == old) continue
            val folder = song.driveFolder()
            taken.remove(folder to old.lowercase())
            var n = 2
            while ((folder to wanted.lowercase()) in taken) { wanted = "$base ($n)$ext"; n++ }
            taken.add(folder to wanted.lowercase())
            if (wanted != old) out += RenameItem(song.driveId, old, wanted)
        }
        return out
    }

    // ---------------- Aplicar y deshacer ----------------

    suspend fun applyRenames(context: Context, items: List<RenameItem>) {
        if (running || items.isEmpty()) return
        run(context, items.map { Triple(it.id, it.oldName, it.newName) }, "renombrados", saveUndo = true)
    }

    suspend fun undoLast(context: Context) {
        if (running) return
        val log = readUndo()
        if (log.isEmpty()) return
        run(context, log.reversed().map { Triple(it.first, it.third, it.second) }, "devueltos a su nombre anterior", saveUndo = false)
    }

    /** [steps]: id, nombre actual, nombre nuevo. */
    private suspend fun run(context: Context, steps: List<Triple<String, String, String>>, verb: String, saveUndo: Boolean) {
        val token = DriveAccount.adminToken(context)
        if (token == null) {
            message = "Hace falta activar de nuevo el modo administrador (Ajustes → Cuenta)."
            return
        }
        running = true; done = 0; total = steps.size; message = ""
        val ok = mutableListOf<Triple<String, String, String>>()
        var error: String? = null
        for (step in steps) {
            val err = withContext(Dispatchers.IO) { rename(token, step.first, step.third) }
            if (err != null) { error = err; break }
            ok += step
            done++
        }
        if (saveUndo) writeUndo(ok) else if (error == null) writeUndo(emptyList())
        running = false
        message = "${ok.size} $verb." + (error?.let { " Se detuvo: $it" } ?: "")
        runCatching { OnlineMusic.refresh() }
    }

    /** Devuelve null si salió bien, o el motivo del error. */
    private fun rename(token: String, id: String, newName: String): String? = runCatching {
        // PATCH con POST + cabecera: HttpURLConnection no sabe hacer PATCH.
        val c = URL("https://www.googleapis.com/drive/v3/files/$id?supportsAllDrives=true").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.doOutput = true
            c.outputStream.use { it.write(JSONObject().put("name", newName).toString().toByteArray()) }
            if (c.responseCode in 200..299) null
            else {
                val body = c.errorStream?.bufferedReader()?.readText().orEmpty()
                runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrDefault("Drive respondió ${c.responseCode}")
            }
        } finally { c.disconnect() }
    }.getOrElse { it.message ?: "Sin conexión" }

    // ---------------- Registro para deshacer ----------------

    private fun readUndo(): List<Triple<String, String, String>> = runCatching {
        val a = JSONArray(undoFile.readText())
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Triple(o.getString("id"), o.getString("old"), o.getString("new")) } }
    }.getOrDefault(emptyList())

    private fun writeUndo(list: List<Triple<String, String, String>>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.first).put("old", it.second).put("new", it.third)) }
        undoFile.writeText(a.toString())
        undoCount = list.size
    }
}
