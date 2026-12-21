package com.mimusica.app.data

import java.text.Normalizer

/**
 * Canciones repetidas entre tu nube y el teléfono (por ejemplo, una que descargaste de Drive).
 * Se reconocen por artista y título (sin tildes, mayúsculas ni signos) y que la duración no difiera
 * demasiado. La del teléfono es la "principal": las escuchas, los Me gusta y el Top 50 se cuentan en ella,
 * así la misma canción no aparece dos veces ni reparte sus estadísticas.
 */
object SongLinks {
    private var seenLocal: List<Song>? = null
    private var seenOnline: List<Song>? = null
    private var map: Map<Long, Long> = emptyMap()

    /** id de la canción online → id de su copia en el teléfono. Se recalcula solo cuando cambian las bibliotecas. */
    val links: Map<Long, Long>
        get() {
            val local = MusicRepository.songs
            val online = OnlineMusic.songs
            if (local !== seenLocal || online !== seenOnline) {
                seenLocal = local; seenOnline = online
                map = build(local, online)
            }
            return map
        }

    /** El id con el que se cuenta una canción: el de su copia del teléfono si la hay, o el suyo. */
    fun canonical(id: Long): Long = links[id] ?: id

    fun hasLocal(song: Song): Boolean = song.isOnline && song.id in links

    /** Descargada de la nube, o repetida en el teléfono: ya está en este dispositivo. */
    fun onDevice(song: Song): Boolean = OnlineStorage.isDownloaded(song) || hasLocal(song)

    private val NOISE = Regex("[\\(\\[].*?[\\)\\]]")
    private val MARKS = Regex("\\p{Mn}+")
    private val NON_ALNUM = Regex("[^a-z0-9]+")

    private fun norm(text: String) =
        Normalizer.normalize(text.replace(NOISE, " ").lowercase(), Normalizer.Form.NFD).replace(MARKS, "").replace(NON_ALNUM, "")

    private fun unknown(artist: String) = artist == UNKNOWN_ARTIST || artist == "Artista desconocido"

    private fun build(local: List<Song>, online: List<Song>): Map<Long, Long> {
        if (local.isEmpty() || online.isEmpty()) return emptyMap()
        val byKey = HashMap<String, MutableList<Song>>()
        for (s in local) {
            if (unknown(s.artist)) continue
            val t = norm(s.title); val a = norm(s.artist)
            if (t.isEmpty() || a.isEmpty()) continue
            byKey.getOrPut("$a|$t") { mutableListOf() }.add(s)
        }
        val out = HashMap<Long, Long>()
        for (o in online) {
            if (unknown(o.artist)) continue
            val candidates = byKey["${norm(o.artist)}|${norm(o.title)}"] ?: continue
            val match = candidates.firstOrNull { sameLength(it, o) } ?: continue
            out[o.id] = match.id
        }
        return out
    }

    /** La duración online es una estimación: solo se descarta si es muy distinta. */
    private fun sameLength(a: Song, b: Song): Boolean {
        if (a.durationMs <= 1000 || b.durationMs <= 1000) return true
        val ratio = a.durationMs.toDouble() / b.durationMs
        return ratio in 0.65..1.55
    }
}
