package com.mimusica.app.data

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.time.LocalDate

/** Lo escuchado en un día: tiempo total, y por canción el tiempo y las reproducciones. */
data class DayListen(
    val ms: Long = 0,
    val songMs: Map<Long, Long> = emptyMap(),
    val plays: Map<Long, Int> = emptyMap(),
)

/**
 * Registro diario de escucha para la pantalla de Estadísticas. Se guarda por día (no cada
 * reproducción suelta) y solo los últimos [KEEP_DAYS] días, así el archivo no crece sin límite.
 * El tiempo se acumula en memoria y se escribe cada [FLUSH_MS] o al pausar, no en cada segundo.
 */
object ListenStats {
    private const val KEEP_DAYS = 400
    private const val FLUSH_MS = 20_000L

    private lateinit var prefs: SharedPreferences
    private var lastFlush = 0L
    private var dirty = false

    /** Datos al día (en memoria): cambian cada medio segundo mientras suena música. */
    private var store: Map<Long, DayListen> = emptyMap()

    /**
     * Días con escucha, por número de día (LocalDate.toEpochDay). Es lo que ve la interfaz y solo
     * se actualiza al guardar, para no redibujar pantallas cada medio segundo.
     */
    var days by mutableStateOf<Map<Long, DayListen>>(emptyMap())
        private set

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences("listen_stats", Context.MODE_PRIVATE)
        store = runCatching { parse(prefs.getString("days", "{}")!!) }.getOrDefault(emptyMap())
        days = store
    }

    private fun today() = LocalDate.now().toEpochDay()

    /** Suma [ms] escuchados de la canción [id] al día de hoy. */
    fun addTime(id: Long, ms: Long) {
        if (ms <= 0 || !::prefs.isInitialized) return
        val d = today()
        val day = store[d] ?: DayListen()
        store = store + (d to day.copy(ms = day.ms + ms, songMs = day.songMs + (id to (day.songMs[id] ?: 0) + ms)))
        dirty = true
        if (SystemClock.elapsedRealtime() - lastFlush > FLUSH_MS) flush()
    }

    /** Una reproducción completa (misma regla que el Top 50: 30 s o la mitad). */
    fun addPlay(id: Long) {
        if (!::prefs.isInitialized) return
        val d = today()
        val day = store[d] ?: DayListen()
        store = store + (d to day.copy(plays = day.plays + (id to (day.plays[id] ?: 0) + 1)))
        dirty = true
        flush()
    }

    /** Escribe lo pendiente (también se llama al pausar). */
    fun flush() {
        if (!dirty || !::prefs.isInitialized) return
        val oldest = today() - KEEP_DAYS
        store = store.filterKeys { it >= oldest }
        days = store
        prefs.edit().putString("days", serialize(store)).apply()
        lastFlush = SystemClock.elapsedRealtime()
        dirty = false
    }

    /** Todo el registro como JSON (para la copia de seguridad). */
    fun exportJson(): String {
        flush()
        return serialize(store)
    }

    /** Reemplaza el registro por el de una copia (con los ids ya convertidos a los de este teléfono). */
    fun replaceAll(newDays: Map<Long, DayListen>) {
        store = newDays
        days = store
        prefs.edit().putString("days", serialize(store)).apply()
        dirty = false
    }

    /** Junta los días de la nube con los de este teléfono: de cada canción, el mayor tiempo y reproducciones. */
    fun mergeDays(cloud: Map<Long, DayListen>) {
        if (!::prefs.isInitialized) return
        val merged = store.toMutableMap()
        cloud.forEach { (day, c) ->
            val l = merged[day]
            merged[day] = if (l == null) c else DayListen(
                ms = maxOf(l.ms, c.ms),
                songMs = (l.songMs.keys + c.songMs.keys).associateWith { maxOf(l.songMs[it] ?: 0L, c.songMs[it] ?: 0L) },
                plays = (l.plays.keys + c.plays.keys).associateWith { maxOf(l.plays[it] ?: 0, c.plays[it] ?: 0) },
            )
        }
        store = merged
        days = store
        prefs.edit().putString("days", serialize(store)).apply()
        dirty = false
    }

    /** Cambia números de canciones (fantasma → real) en todos los días. */
    fun remapIds(map: Map<Long, Long>) {
        if (!::prefs.isInitialized || map.isEmpty()) return
        fun <T> Map<Long, T>.remap(sum: (T, T) -> T): Map<Long, T> {
            val out = HashMap<Long, T>()
            forEach { (id, v) -> val to = map[id] ?: id; out[to] = out[to]?.let { sum(it, v) } ?: v }
            return out
        }
        store = store.mapValues { (_, d) -> DayListen(d.ms, d.songMs.remap { a, b -> a + b }, d.plays.remap { a, b -> a + b }) }
        days = store
        prefs.edit().putString("days", serialize(store)).apply()
    }

    /** Días de [from] a [to] (inclusive). */
    fun range(from: Long, to: Long): List<DayListen> = days.filterKeys { it in from..to }.values.toList()

    // JSONObject solo acepta claves de texto.
    private fun serialize(map: Map<Long, DayListen>): String = JSONObject().apply {
        map.forEach { (d, v) ->
            put(d.toString(), JSONObject().apply {
                put("ms", v.ms)
                put("s", JSONObject(v.songMs.mapKeys { it.key.toString() }))
                put("p", JSONObject(v.plays.mapKeys { it.key.toString() }))
            })
        }
    }.toString()

    internal fun parse(text: String): Map<Long, DayListen> {
        val o = JSONObject(text)
        return o.keys().asSequence().associate { key ->
            val d = o.getJSONObject(key)
            val s = d.optJSONObject("s") ?: JSONObject()
            val p = d.optJSONObject("p") ?: JSONObject()
            key.toLong() to DayListen(
                ms = d.optLong("ms"),
                songMs = s.keys().asSequence().associate { it.toLong() to s.getLong(it) },
                plays = p.keys().asSequence().associate { it.toLong() to p.getInt(it) },
            )
        }
    }
}
