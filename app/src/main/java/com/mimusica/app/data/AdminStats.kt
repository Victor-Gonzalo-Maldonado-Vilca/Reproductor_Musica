package com.mimusica.app.data

import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.text.Normalizer
import java.time.LocalDate
import java.util.zip.GZIPInputStream
import kotlin.coroutines.resume

enum class StatsPeriod(val label: String, val days: Int?) {
    Week("7 días", 7), Month("30 días", 30), All("Todo", null),
}

class AggSong(val title: String, val artist: String, val plays: Int, val listeners: Int)

class AdminReport(
    val users: Int,
    /** Cuántas personas tienen datos sincronizados. */
    val withData: Int,
    /** Personas con escucha en los últimos 7 días. */
    val activeWeek: Int,
    val minutes: Long,
    val topSongs: List<AggSong>,
    val topArtists: List<Pair<String, Int>>,
)

/**
 * Estadísticas de TODA la nube, sumadas y sin nombres: solo el administrador las ve. No se muestra quién escuchó qué.
 * Lee los datos de cada cuenta (las reglas de Firestore solo lo permiten al correo del administrador) y los suma aquí.
 */
object AdminStats {
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf("")
        private set
    var loaded by mutableStateOf(false)
        private set

    private class UserData(
        val keys: Map<Long, Pair<String, String>>, // id viejo → (título, artista)
        val counts: Map<Long, Int>,
        val days: Map<Long, DayListen>,
    )

    private var data: List<UserData> = emptyList()
    private var userCount = 0

    /** Descarga los datos de todas las cuentas. Devuelve null si salió bien, o el motivo. */
    suspend fun load(): String? {
        if (loading) return null
        loading = true
        error = ""
        try {
            val db = FirebaseFirestore.getInstance()
            val users = db.collection("users").get().await()
            userCount = users.size()
            val out = ArrayList<UserData>()
            for (u in users.documents) {
                val gz = u.reference.collection("sync").document("backup").get().await().getString("gz") ?: continue
                out += withContext(Dispatchers.Default) { parse(gz) }
            }
            data = out
            loaded = true
            return null
        } catch (e: Exception) {
            error = when {
                "PERMISSION_DENIED" in (e.message ?: "") ->
                    "Firestore no te deja leer los datos de todos. Revisa las reglas (permiso del administrador)."
                else -> e.message ?: "No se pudo leer la nube"
            }
            return error
        } finally {
            loading = false
        }
    }

    private fun parse(gz: String): UserData {
        val json = GZIPInputStream(ByteArrayInputStream(Base64.decode(gz, Base64.NO_WRAP))).use { it.readBytes().decodeToString() }
        val o = JSONObject(json)
        val fichas = o.optJSONObject("songs") ?: JSONObject()
        val keys = fichas.keys().asSequence().associate { k ->
            val s = fichas.getJSONObject(k)
            k.toLong() to (s.optString("t") to s.optString("a"))
        }
        val counts = HashMap<Long, Int>()
        o.optJSONObject("playCounts")?.let { pc -> pc.keys().forEach { k -> counts[k.toLong()] = pc.getInt(k) } }
        val days = ListenStats.parse(o.optJSONObject("listenDays")?.toString() ?: "{}")
        return UserData(keys, counts, days)
    }

    private fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace(Regex("[^a-z0-9]+"), "")

    /** Suma todo para el periodo elegido. */
    fun report(period: StatsPeriod): AdminReport {
        val today = LocalDate.now().toEpochDay()
        val from = period.days?.let { today - it + 1 }
        class Acc(var title: String, var artist: String, var plays: Int = 0, var listeners: Int = 0)
        val songs = HashMap<String, Acc>()
        var ms = 0L
        var active = 0
        for (u in data) {
            val mine = HashMap<String, Int>()
            fun add(id: Long, n: Int) {
                val (t, a) = u.keys[id] ?: return
                val key = "${norm(a)}|${norm(t)}"
                songs.getOrPut(key) { Acc(t, a) }
                mine[key] = (mine[key] ?: 0) + n
            }
            if (from == null) {
                u.counts.forEach { (id, n) -> add(id, n) }
                ms += u.days.values.sumOf { it.ms }
            } else {
                u.days.filterKeys { it >= from }.values.forEach { d ->
                    d.plays.forEach { (id, n) -> add(id, n) }
                    ms += d.ms
                }
            }
            mine.forEach { (key, n) -> songs[key]!!.also { it.plays += n; if (n > 0) it.listeners++ } }
            if (u.days.any { (day, d) -> day >= today - 6 && d.ms > 0 }) active++
        }
        val top = songs.values.filter { it.plays > 0 }.sortedWith(compareByDescending<Acc> { it.plays }.thenByDescending { it.listeners })
        val artists = top.groupBy { it.artist }.map { (a, l) -> a to l.sumOf { it.plays } }.sortedByDescending { it.second }
        return AdminReport(
            users = userCount, withData = data.size, activeWeek = active, minutes = ms / 60_000,
            topSongs = top.take(10).map { AggSong(it.title, it.artist, it.plays, it.listeners) },
            topArtists = artists.take(5),
        )
    }

    /** Canciones de tu Drive que ninguna cuenta ha escuchado nunca. */
    fun unplayed(): List<Song> {
        val played = HashSet<String>()
        for (u in data) {
            val ids = u.counts.keys + u.days.values.flatMap { it.plays.keys }
            ids.forEach { id -> u.keys[id]?.let { (t, a) -> played += "${norm(a)}|${norm(t)}" } }
        }
        return OnlineMusic.songs.filter { "${norm(it.artist)}|${norm(it.title)}" !in played }
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { e -> cont.resumeWith(Result.failure(e)) }
}
