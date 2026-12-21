package com.mimusica.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.text.Normalizer

/** Lo básico de una canción para reconocerla en otro teléfono, o para mostrarla aunque ya no esté. */
class SongRef(val title: String, val artist: String, val album: String, val durationMs: Long)

/**
 * Ficha de cada canción que está en tus Me gusta, playlists y escuchas. Sirve para dos cosas:
 * 1. Si una canción ya no está (la borraste, o esta cuenta se abrió en otro teléfono que no la tiene), la lista
 *    la muestra como "Canción no encontrada" con su título y artista, en vez de hacerla desaparecer.
 * 2. Esa canción se reconecta sola si vuelve a aparecer (ver [resolveGhosts]).
 *
 * Las canciones que no existen en este teléfono usan un número "fantasma" (negativo), calculado del artista y el título.
 */
object SongRefs {
    private var refs = mutableMapOf<Long, SongRef>()
    private lateinit var prefs: android.content.SharedPreferences

    /** Sube cuando cambian las fichas (para redibujar las listas). */
    var version by mutableIntStateOf(0)
        private set

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("song_refs", Context.MODE_PRIVATE)
        refs = runCatching {
            val o = JSONObject(prefs.getString("refs", "{}")!!)
            o.keys().asSequence().associate { k ->
                val r = o.getJSONObject(k)
                k.toLong() to SongRef(r.optString("t"), r.optString("a"), r.optString("al"), r.optLong("d"))
            }.toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    fun ref(id: Long): SongRef? = refs[id]

    /** Guarda la ficha de una canción (usado al juntar datos de la nube). */
    fun put(id: Long, ref: SongRef) {
        refs[id] = ref
        persist()
        version++
    }

    /** Número fantasma de una canción que no está en este teléfono: el mismo en cualquier teléfono. */
    fun ghostId(artist: String, title: String): Long {
        var h = -0x340d631b7bdddcdbL // FNV-1a de 64 bits
        for (c in "${norm(artist)}|${norm(title)}") { h = (h xor c.code.toLong()) * 0x100000001b3L }
        return -(h ushr 1) - 1
    }

    /** Anota la ficha de todo lo que aparece en tus listas y que hoy se puede ver. No borra nada. */
    fun rememberCurrent() {
        if (!::prefs.isInitialized || !MusicRepository.loaded) return
        val ids = HashSet<Long>()
        ids += LibraryStore.favorites; ids += LibraryStore.recents; ids += LibraryStore.playCounts.keys
        LibraryStore.playlists.forEach { ids += it.songIds }
        var changed = false
        for (id in ids) {
            val s = MusicRepository.song(id) ?: continue
            val old = refs[id]
            if (old == null || old.title != s.title || old.artist != s.artist) {
                refs[id] = SongRef(s.title, s.artist, s.album, s.durationMs); changed = true
            }
        }
        if (changed) { persist(); version++ }
    }

    /**
     * Si una canción "fantasma" ya existe aquí (porque la descargaste, la subiste o llegó otra copia), se cambia
     * por la real en todas las listas y estadísticas. Devuelve cuántas se reconectaron.
     */
    fun resolveGhosts(): Int {
        if (!::prefs.isInitialized || !MusicRepository.loaded) return 0
        val ghosts = refs.filterKeys { it < 0 }
        if (ghosts.isEmpty()) return 0
        val library = MusicRepository.songs + OnlineMusic.songs
        val byKey = library.groupBy { "${norm(it.artist)}|${norm(it.title)}" }
        val map = HashMap<Long, Long>()
        ghosts.forEach { (id, r) ->
            val found = byKey["${norm(r.artist)}|${norm(r.title)}"]?.firstOrNull() ?: return@forEach
            map[id] = SongLinks.canonical(found.id)
        }
        if (map.isEmpty()) return 0
        LibraryStore.replaceIds(map)
        ListenStats.remapIds(map)
        map.forEach { (ghost, real) -> refs.remove(ghost)?.let { if (refs[real] == null) refs[real] = it } }
        persist(); version++
        return map.size
    }

    private fun persist() {
        val o = JSONObject()
        refs.forEach { (id, r) -> o.put(id.toString(), JSONObject().put("t", r.title).put("a", r.artist).put("al", r.album).put("d", r.durationMs)) }
        prefs.edit().putString("refs", o.toString()).apply()
    }

    private val MARKS = Regex("\\p{Mn}+")
    private val SPACES = Regex("[^a-z0-9]+")
    private fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(MARKS, "").replace(SPACES, "")
}
