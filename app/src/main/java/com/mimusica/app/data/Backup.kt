package com.mimusica.app.data

import android.content.Context
import android.net.Uri
import com.mimusica.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import kotlin.math.abs

/** Lo que trae una copia, para mostrarlo antes de restaurar. */
data class BackupInfo(
    val createdAt: Long,
    val appVersion: String,
    val favorites: Int,
    val playlists: Int,
    val raw: JSONObject,
)

/** Resultado de restaurar: cuántas canciones se reconocieron en este teléfono y cuántas no. */
data class RestoreResult(val found: Int, val missing: Int)

/**
 * Copia de seguridad de todo lo personal: favoritos, playlists, fijados, estadísticas, historial,
 * búsquedas, ajustes y letras importadas. La música no va en la copia (ya está en el teléfono).
 *
 * Android da a cada canción un número (id) que cambia al reinstalar o en otro teléfono. Por eso la
 * copia guarda de cada canción su título, artista y duración, y al restaurar la busca en la música
 * actual para saber su número nuevo.
 */
object Backup {
    private const val FORMAT = "nocturne-backup"
    private const val VERSION = 1

    /** Nombre sugerido del archivo, con la fecha de hoy. */
    fun suggestedName() = "nocturne-copia-${java.time.LocalDate.now()}.json"

    // ---------------- Crear ----------------

    suspend fun write(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val json = build(context).toString(2)
        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) }
    }

    /** [forCloud]: es la copia que va a tu cuenta; no lleva las letras importadas (pesan y son del teléfono). */
    internal fun build(context: Context, forCloud: Boolean = false): JSONObject {
        val ids = mutableSetOf<Long>()
        ids += LibraryStore.favorites
        ids += LibraryStore.recents
        ids += LibraryStore.playCounts.keys
        LibraryStore.playlists.forEach { ids += it.songIds }
        val days = JSONObject(ListenStats.exportJson())
        ListenStats.days.values.forEach { d -> ids += d.songMs.keys; ids += d.plays.keys }

        // Letras importadas (archivos .lrc de la app).
        val lyrics = JSONObject()
        if (!forCloud) java.io.File(context.filesDir, "lyrics").listFiles()?.forEach { f ->
            val id = f.nameWithoutExtension.toLongOrNull() ?: return@forEach
            runCatching { lyrics.put(id.toString(), f.readText()) }
            ids += id
        }

        // Ficha de cada canción mencionada (solo las que siguen en el teléfono se pueden describir).
        val songs = JSONObject()
        ids.forEach { id ->
            val s = MusicRepository.song(id)
            if (s != null) songs.put(id.toString(), JSONObject().put("t", s.title).put("a", s.artist).put("al", s.album).put("d", s.durationMs))
            // Las que ya no están aquí se describen con su ficha guardada (así no se pierden en la nube).
            else SongRefs.ref(id)?.let { r -> songs.put(id.toString(), JSONObject().put("t", r.title).put("a", r.artist).put("al", r.album).put("d", r.durationMs)) }
        }
        // Álbumes fijados: también tienen número que cambia; se guardan por nombre y artista.
        val albums = JSONObject()
        LibraryStore.pinned.filter { it.startsWith("album:") }.forEach { key ->
            val id = key.substringAfter(":").toLongOrNull() ?: return@forEach
            val a = MusicRepository.albums.firstOrNull { it.id == id } ?: return@forEach
            albums.put(id.toString(), JSONObject().put("t", a.title).put("a", a.artist))
        }

        val playlists = JSONArray()
        LibraryStore.playlists.forEach { p ->
            playlists.put(
                JSONObject().put("id", p.id).put("name", p.name).put("created", p.createdAt)
                    .put("songs", JSONArray(p.songIds)),
            )
        }

        // Ajustes: se copian tal cual las claves que no dependen de las canciones.
        val settings = JSONObject()
        SETTING_KEYS.forEach { k -> LibraryStore.raw(k)?.let { settings.put(k, it.toJson()) } }
        listOfNotNull(LibraryStore.raw("artwork_effects")).forEach { settings.put("artwork_effects", it.toJson()) }
        LibraryStore.librarySorts.forEach { (tab, sort) -> settings.put("sort_$tab", sort.encode()) }

        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("app", BuildConfig.VERSION_NAME)
            .put("created", System.currentTimeMillis())
            .put("songs", songs)
            .put("albums", albums)
            .put("favorites", JSONArray(LibraryStore.favorites))
            .put("recents", JSONArray(LibraryStore.recents))
            .put("playCounts", JSONObject(LibraryStore.playCounts.mapKeys { it.key.toString() }))
            .put("playlists", playlists)
            .put("pinned", JSONArray(LibraryStore.pinned.toList()))
            .put("listenDays", days)
            .put("lyrics", lyrics)
            .put("settings", settings)
    }

    /** Ajustes sencillos que se copian tal cual. */
    private val SETTING_KEYS = listOf(
        "skip_short", "smooth_fade", "theme_mode", "playback_speed", "artwork_base", "user_name", "recent_searches",
        "eq_enabled", "eq_preset", "eq_custom", "crossfade_sec", "normalize",
    )

    private fun Any.toJson(): Any = when (this) {
        is Set<*> -> JSONArray(this.toList())
        else -> this
    }

    // ---------------- Restaurar ----------------

    /** Lee el archivo y comprueba que sea una copia de Nocturne. null si no lo es. */
    suspend fun read(context: Context, uri: Uri): BackupInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
            val o = JSONObject(text)
            if (o.optString("format") != FORMAT) return@runCatching null
            BackupInfo(
                createdAt = o.optLong("created"),
                appVersion = o.optString("app"),
                favorites = o.optJSONArray("favorites")?.length() ?: 0,
                playlists = o.optJSONArray("playlists")?.length() ?: 0,
                raw = o,
            )
        }.getOrNull()
    }

    suspend fun restore(context: Context, info: BackupInfo): RestoreResult = withContext(Dispatchers.IO) {
        val o = info.raw
        val map = matchSongs(o.optJSONObject("songs") ?: JSONObject())
        fun newId(old: Long): Long? = map[old]
        fun ids(key: String): List<Long> = o.optJSONArray(key).longs().mapNotNull(::newId).distinct()

        val favorites = ids("favorites")
        val recents = ids("recents")
        val counts = JSONObject()
        o.optJSONObject("playCounts")?.let { pc ->
            pc.keys().forEach { k -> newId(k.toLong())?.let { counts.put(it.toString(), counts.optInt(it.toString()) + pc.getInt(k)) } }
        }
        val playlists = JSONArray()
        o.optJSONArray("playlists")?.let { arr ->
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
                val songs = p.optJSONArray("songs").longs().mapNotNull(::newId).distinct()
                playlists.put(JSONObject(p.toString()).put("songs", JSONArray(songs)))
            }
        }
        // Fijados: playlists y artistas valen igual; los álbumes se buscan por nombre y artista.
        val albumMap = matchAlbums(o.optJSONObject("albums") ?: JSONObject())
        val pinned = o.optJSONArray("pinned").strings().mapNotNull { key ->
            if (key.startsWith("album:")) albumMap[key.substringAfter(":").toLongOrNull()]?.let { "album:$it" } else key
        }.toSet()

        // Estadísticas por día, con los ids nuevos.
        val days = ListenStats.parse(o.optJSONObject("listenDays")?.toString() ?: "{}").mapValues { (_, d) ->
            DayListen(
                ms = d.ms,
                songMs = d.songMs.entries.mapNotNull { (id, ms) -> newId(id)?.let { it to ms } }.toMap(),
                plays = d.plays.entries.mapNotNull { (id, n) -> newId(id)?.let { it to n } }.toMap(),
            )
        }

        // Letras importadas.
        val lyricsDir = java.io.File(context.filesDir, "lyrics").apply { mkdirs() }
        o.optJSONObject("lyrics")?.let { ly ->
            ly.keys().forEach { k -> newId(k.toLong())?.let { java.io.File(lyricsDir, "$it.lrc").writeText(ly.getString(k)) } }
        }
        LyricsStore.forgetAll()

        val settings = o.optJSONObject("settings") ?: JSONObject()
        withContext(Dispatchers.Main) {
            LibraryStore.restore { e ->
                e.putString("favorites", JSONArray(favorites).toString())
                e.putString("recents", JSONArray(recents).toString())
                e.putString("play_counts", counts.toString())
                e.putString("playlists", playlists.toString())
                e.putStringSet("pinned", pinned)
                settings.keys().forEach { k ->
                    when (val v = settings.get(k)) {
                        is Boolean -> e.putBoolean(k, v)
                        is JSONArray -> if (k == "artwork_effects") e.putStringSet(k, v.strings().toSet()) else e.putString(k, v.toString())
                        is Number -> when (k) {
                            "playback_speed" -> e.putFloat(k, v.toFloat())
                            "crossfade_sec" -> e.putInt(k, v.toInt())
                            else -> e.putLong(k, v.toLong())
                        }
                        else -> e.putString(k, v.toString())
                    }
                }
                // Lo que ya está en el teléfono no se anuncia como novedad.
                e.putString("known_songs", JSONArray((MusicRepository.songs + MusicRepository.whatsappAudios).map { it.id }).toString())
            }
            ListenStats.replaceAll(days)
        }
        val total = o.optJSONObject("songs")?.length() ?: 0
        RestoreResult(found = map.size, missing = total - map.size)
    }

    /** id viejo → id en este teléfono, buscando cada canción por título, artista y duración. */
    private fun matchSongs(songs: JSONObject): Map<Long, Long> {
        val current = MusicRepository.songs + MusicRepository.whatsappAudios
        val byTitle = current.groupBy { norm(it.title) }
        val result = HashMap<Long, Long>()
        songs.keys().forEach { k ->
            val s = songs.getJSONObject(k)
            val candidates = byTitle[norm(s.optString("t"))].orEmpty()
            val duration = s.optLong("d")
            val artist = norm(s.optString("a"))
            // Mismo título: primero el mismo artista; entre ellos, la duración más parecida (hasta 3 s).
            val best = candidates
                .filter { abs(it.durationMs - duration) <= 3_000 }
                .minWithOrNull(compareBy({ if (norm(it.artist) == artist) 0 else 1 }, { abs(it.durationMs - duration) }))
            if (best != null) result[k.toLong()] = best.id
        }
        return result
    }

    private fun matchAlbums(albums: JSONObject): Map<Long?, Long> {
        val result = HashMap<Long?, Long>()
        albums.keys().forEach { k ->
            val a = albums.getJSONObject(k)
            MusicRepository.albums.firstOrNull { norm(it.title) == norm(a.optString("t")) && norm(it.artist) == norm(a.optString("a")) }
                ?.let { result[k.toLongOrNull()] = it.id }
        }
        return result
    }

    // ---------------- Juntar con lo de la nube ----------------

    /**
     * Junta una copia de tu cuenta con lo de este teléfono sin perder nada: Me gusta y recientes se suman, las escuchas
     * se quedan con el mayor valor y las playlists se unen por nombre de creación. Lo que no existe aquí queda como
     * "Canción no encontrada" (ver [SongRefs]). Devuelve cuántas canciones no se encontraron.
     */
    suspend fun mergeCloud(o: JSONObject): Int = withContext(Dispatchers.Default) {
        val fichas = o.optJSONObject("songs") ?: JSONObject()
        val phone = matchSongs(fichas)
        val online = OnlineMusic.songs
        val map = HashMap<Long, Long>()
        var ghosts = 0
        fichas.keys().forEach { k ->
            val old = k.toLong()
            val s = fichas.getJSONObject(k)
            val t = s.optString("t"); val a = s.optString("a")
            val real = online.firstOrNull { it.id == old && norm(it.title) == norm(t) }?.id
                ?: phone[old]
                ?: online.firstOrNull { norm(it.title) == norm(t) && norm(it.artist) == norm(a) }?.id
            val id = real ?: SongRefs.ghostId(a, t).also {
                SongRefs.put(it, SongRef(t, a, s.optString("al"), s.optLong("d"))); ghosts++
            }
            map[old] = SongLinks.canonical(id)
        }
        fun newId(old: Long): Long? = map[old]

        val favs = (LibraryStore.favorites + o.optJSONArray("favorites").longs().mapNotNull(::newId)).distinct()
        val recents = (LibraryStore.recents + o.optJSONArray("recents").longs().mapNotNull(::newId)).distinct().take(50)
        val counts = LibraryStore.playCounts.toMutableMap()
        val cloudCounts = HashMap<Long, Int>()
        o.optJSONObject("playCounts")?.let { pc ->
            pc.keys().forEach { k -> newId(k.toLong())?.let { cloudCounts[it] = (cloudCounts[it] ?: 0) + pc.getInt(k) } }
        }
        cloudCounts.forEach { (id, n) -> counts[id] = maxOf(counts[id] ?: 0, n) }

        val lists = LibraryStore.playlists.toMutableList()
        o.optJSONArray("playlists")?.let { arr ->
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
                val songs = p.optJSONArray("songs").longs().mapNotNull(::newId).distinct()
                val id = p.optLong("id")
                val at = lists.indexOfFirst { it.id == id }
                if (at >= 0) lists[at] = lists[at].copy(songIds = (lists[at].songIds + songs).distinct())
                else lists += Playlist(id, p.optString("name"), p.optLong("created"), songs)
            }
        }
        val days = ListenStats.parse(o.optJSONObject("listenDays")?.toString() ?: "{}").mapValues { (_, d) ->
            DayListen(
                ms = d.ms,
                songMs = d.songMs.entries.mapNotNull { (id, ms) -> newId(id)?.let { it to ms } }.toMap(),
                plays = d.plays.entries.mapNotNull { (id, n) -> newId(id)?.let { it to n } }.toMap(),
            )
        }
        withContext(Dispatchers.Main) {
            LibraryStore.applyMerged(favs, recents, counts, lists)
            ListenStats.mergeDays(days)
        }
        ghosts
    }

    /** Para comparar nombres: sin mayúsculas, tildes ni espacios de más. */
    private fun norm(s: String) = Normalizer.normalize(s.trim().lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .replace(Regex("\\s+"), " ")

    private fun JSONArray?.longs(): List<Long> = this?.let { a -> (0 until a.length()).mapNotNull { a.optLong(it).takeIf { v -> v != 0L } } }.orEmpty()
    private fun JSONArray?.strings(): List<String> = this?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
}
