package com.mimusica.app.data

import com.mimusica.app.ui.theme.ThemeMode
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

data class LastSession(val songIds: List<Long>, val index: Int, val positionMs: Long)

/** Guarda en el teléfono los favoritos, las playlists, el historial y los ajustes. */
object LibraryStore {

    private lateinit var prefs: SharedPreferences

    var favorites by mutableStateOf<List<Long>>(emptyList())
        private set
    var playlists by mutableStateOf<List<Playlist>>(emptyList())
        private set
    var recents by mutableStateOf<List<Long>>(emptyList())
        private set
    var knownSongs by mutableStateOf<Set<Long>>(emptySet())
        private set
    var pinned by mutableStateOf<Set<String>>(emptySet())
        private set
    var skipShortTracks by mutableStateOf(true)
        private set

    /** Orden elegido en cada pestaña de la Biblioteca (clave: nombre de la pestaña). */
    var librarySorts by mutableStateOf<Map<String, LibrarySort>>(emptyMap())
        private set

    fun sortFor(tab: String): LibrarySort = librarySorts[tab] ?: LibrarySort.Default

    fun changeSort(tab: String, sort: LibrarySort) {
        librarySorts = librarySorts + (tab to sort)
        prefs.edit().putString("sort_$tab", sort.encode()).apply()
    }

    /** Tema de la app: Sistema (sigue al teléfono), Claro u Oscuro. */
    var themeMode by mutableStateOf(ThemeMode.System)
        private set

    fun changeThemeMode(mode: ThemeMode) {
        themeMode = mode
        prefs.edit().putString("theme_mode", mode.name).apply()
    }

    /** Combinación de colores elegida (Ajustes → Apariencia). */
    var accentTheme by mutableStateOf(com.mimusica.app.ui.theme.AccentTheme.Nocturne)
        private set

    fun changeAccentTheme(a: com.mimusica.app.ui.theme.AccentTheme) {
        accentTheme = a
        prefs.edit().putString("accent_theme", a.name).apply()
    }

    /** Subir y bajar el volumen suavemente al reproducir y pausar. */
    var smoothFade by mutableStateOf(true)
        private set

    var artworkBase by mutableStateOf(ArtworkBase.Cover)
        private set

    var artworkEffects by mutableStateOf<Set<ArtworkEffect>>(emptySet())
        private set

    var userName by mutableStateOf("")
        private set

    /** Veces que sonó cada canción (id → reproducciones). */
    var playCounts by mutableStateOf<Map<Long, Int>>(emptyMap())
        private set

    var playbackSpeed by mutableStateOf(1f)
        private set

    // ---------- Sonido (ver SoundSheet y playback/SoundEngine) ----------
    var eqEnabled by mutableStateOf(false)
        private set
    var eqPreset by mutableStateOf(EqPreset.Flat)
        private set
    /** Curva del preset Personalizado, en dB por banda (ver EQ_BANDS_HZ). */
    var eqCustom by mutableStateOf(List(EQ_BANDS_HZ.size) { 0f })
        private set
    /** Segundos que una canción se funde con la siguiente; 0 = sin crossfade. */
    var crossfadeSec by mutableIntStateOf(0)
        private set
    var normalizeVolume by mutableStateOf(false)
        private set

    /** La curva que suena ahora (la del preset o la personalizada). */
    val eqGains: List<Float> get() = eqPreset.gains ?: eqCustom

    /** Lo último que se buscó, de lo más nuevo a lo más viejo (máximo [MAX_SEARCHES]). */
    var recentSearches by mutableStateOf<List<String>>(emptyList())
        private set

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences("nocturne", Context.MODE_PRIVATE)
        ListenStats.init(context)
        OnlineMusic.init(context)
        load()
    }

    /**
     * Para restaurar una copia (ver Backup): escribe los datos de golpe y vuelve a leerlo todo,
     * así la interfaz se actualiza sin reiniciar la app.
     */
    internal fun restore(write: (SharedPreferences.Editor) -> Unit) {
        val e = prefs.edit()
        write(e)
        e.commit()
        load()
    }

    /** Valor guardado tal cual (para armar la copia). */
    internal fun raw(key: String): Any? = prefs.all[key]

    private fun load() {
        favorites = readIds("favorites")
        recents = readIds("recents")
        knownSongs = readIds("known_songs").toSet()
        pinned = prefs.getStringSet("pinned", emptySet())!!.toSet()
        skipShortTracks = prefs.getBoolean("skip_short", true)
        smoothFade = prefs.getBoolean("smooth_fade", true)
        librarySorts = prefs.all.keys.filter { it.startsWith("sort_") }.mapNotNull { k ->
            LibrarySort.decode(prefs.getString(k, null))?.let { k.removePrefix("sort_") to it }
        }.toMap()
        themeMode = ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme_mode", null) } ?: ThemeMode.System
        accentTheme = com.mimusica.app.ui.theme.AccentTheme.entries.firstOrNull { it.name == prefs.getString("accent_theme", null) }
            ?: com.mimusica.app.ui.theme.AccentTheme.Nocturne
        playbackSpeed = prefs.getFloat("playback_speed", 1f)
        eqEnabled = prefs.getBoolean("eq_enabled", false)
        eqPreset = EqPreset.entries.firstOrNull { it.name == prefs.getString("eq_preset", null) } ?: EqPreset.Flat
        eqCustom = prefs.getString("eq_custom", null)?.split(",")?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == EQ_BANDS_HZ.size } ?: List(EQ_BANDS_HZ.size) { 0f }
        crossfadeSec = prefs.getInt("crossfade_sec", 0).coerceIn(0, CROSSFADE_MAX_SEC)
        normalizeVolume = prefs.getBoolean("normalize", false)
        recentSearches = runCatching {
            val arr = JSONArray(prefs.getString("recent_searches", "[]"))
            (0 until arr.length()).map { arr.getString(it) }
        }.getOrDefault(emptyList())
        userName = prefs.getString("user_name", "") ?: ""
        artworkBase = ArtworkBase.entries.firstOrNull { it.name == prefs.getString("artwork_base", null) }
            ?: ArtworkBase.Cover
        artworkEffects = prefs.getStringSet("artwork_effects", emptySet())!!
            .mapNotNull { saved -> ArtworkEffect.entries.firstOrNull { it.name == saved } }
            .toSet()
        playCounts = runCatching {
            val o = JSONObject(prefs.getString("play_counts", "{}"))
            o.keys().asSequence().associate { it.toLong() to o.getInt(it) }
        }.getOrDefault(emptyMap())
        playlists = runCatching {
            val arr = JSONArray(prefs.getString("playlists", "[]"))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val ids = o.getJSONArray("songs")
                Playlist(
                    id = o.getLong("id"),
                    name = o.getString("name"),
                    createdAt = o.getLong("created"),
                    songIds = (0 until ids.length()).map { ids.getLong(it) },
                )
            }
        }.getOrDefault(emptyList())
    }

    // ---------- Favoritos ----------
    fun isFavorite(id: Long) = SongLinks.canonical(id) in favorites

    fun toggleFavorite(songId: Long) {
        val id = SongLinks.canonical(songId)
        favorites = if (id in favorites) favorites - id else listOf(id) + favorites
        writeIds("favorites", favorites)
    }

    // ---------- Historial ----------
    fun addRecent(songId: Long) {
        val id = SongLinks.canonical(songId)
        recents = (listOf(id) + (recents - id)).take(50)
        writeIds("recents", recents)
    }

    // ---------- Más escuchadas ----------
    fun addPlay(songId: Long) {
        val id = SongLinks.canonical(songId)
        playCounts = playCounts + (id to (playCounts[id] ?: 0) + 1)
        // JSONObject necesita claves de texto: con claves Long la app se cerraría.
        prefs.edit().putString("play_counts", JSONObject(playCounts.mapKeys { it.key.toString() }).toString()).apply()
    }

    /**
     * Junta lo que se contó por separado para una canción de la nube y su copia del teléfono: escuchas,
     * Me gusta y recientes pasan al id de la copia del teléfono. Se puede repetir sin problema.
     */
    fun mergeLinked(links: Map<Long, Long>) {
        if (links.isEmpty()) return
        var counts = playCounts
        links.forEach { (online, local) ->
            val n = counts[online] ?: return@forEach
            counts = counts - online + (local to (counts[local] ?: 0) + n)
        }
        if (counts != playCounts) {
            playCounts = counts
            prefs.edit().putString("play_counts", JSONObject(playCounts.mapKeys { it.key.toString() }).toString()).apply()
        }
        val fav = favorites.map { links[it] ?: it }.distinct()
        if (fav != favorites) { favorites = fav; writeIds("favorites", favorites) }
        val rec = recents.map { links[it] ?: it }.distinct()
        if (rec != recents) { recents = rec; writeIds("recents", recents) }
    }

    /** Cambia números de canciones (por ejemplo, de "fantasma" a la real) en Me gusta, recientes, escuchas y playlists. */
    fun replaceIds(map: Map<Long, Long>) {
        if (map.isEmpty()) return
        val fav = favorites.map { map[it] ?: it }.distinct()
        if (fav != favorites) { favorites = fav; writeIds("favorites", fav) }
        val rec = recents.map { map[it] ?: it }.distinct()
        if (rec != recents) { recents = rec; writeIds("recents", rec) }
        var counts = playCounts
        map.forEach { (from, to) ->
            val n = counts[from] ?: return@forEach
            counts = counts - from + (to to (counts[to] ?: 0) + n)
        }
        if (counts != playCounts) { playCounts = counts; savePlayCounts() }
        val lists = playlists.map { p -> p.copy(songIds = p.songIds.map { map[it] ?: it }.distinct()) }
        if (lists != playlists) { playlists = lists; savePlaylists() }
    }

    /** Aplica lo que resultó de juntar los datos de la nube con los de este teléfono. */
    fun applyMerged(favs: List<Long>, rec: List<Long>, counts: Map<Long, Int>, lists: List<Playlist>) {
        favorites = favs; writeIds("favorites", favs)
        recents = rec; writeIds("recents", rec)
        playCounts = counts; savePlayCounts()
        playlists = lists; savePlaylists()
    }

    private fun savePlayCounts() {
        // JSONObject necesita claves de texto: con claves Long la app se cerraría.
        prefs.edit().putString("play_counts", JSONObject(playCounts.mapKeys { it.key.toString() }).toString()).apply()
    }

    /** Ids de todas las canciones escuchadas, de la más a la menos reproducida. */
    fun mostPlayed(): List<Long> = playCounts.entries.sortedByDescending { it.value }.map { it.key }

    // ---------- Búsquedas recientes ----------
    private const val MAX_SEARCHES = 10

    /** Guarda una búsqueda arriba de la lista. Si ya estaba (sin importar mayúsculas), solo sube. */
    fun addSearch(text: String) {
        val t = text.trim()
        if (t.length < 2) return // una sola letra no sirve para volver a buscar
        recentSearches = (listOf(t) + recentSearches.filterNot { it.equals(t, ignoreCase = true) }).take(MAX_SEARCHES)
        saveSearches()
    }

    fun removeSearch(text: String) {
        recentSearches = recentSearches - text
        saveSearches()
    }

    fun clearSearches() {
        recentSearches = emptyList()
        saveSearches()
    }

    private fun saveSearches() {
        prefs.edit().putString("recent_searches", JSONArray(recentSearches).toString()).apply()
    }

    // ---------- Novedades ----------
    fun markAllSeen(ids: Iterable<Long>) {
        knownSongs = ids.toSet()
        writeIds("known_songs", knownSongs.toList())
    }

    val hasKnownSongs: Boolean get() = prefs.contains("known_songs")

    // ---------- Colecciones fijadas ----------
    fun isPinned(key: String) = key in pinned

    fun togglePinned(key: String) {
        pinned = if (key in pinned) pinned - key else pinned + key
        prefs.edit().putStringSet("pinned", pinned).apply()
    }

    // ---------- Playlists ----------
    fun playlist(id: Long) = playlists.firstOrNull { it.id == id }

    fun createPlaylist(name: String, songIds: List<Long> = emptyList()): Playlist {
        val now = System.currentTimeMillis()
        val p = Playlist(now, name.trim(), now, songIds)
        playlists = listOf(p) + playlists
        savePlaylists()
        return p
    }

    fun renamePlaylist(id: Long, name: String) = update(id) { it.copy(name = name.trim()) }

    fun deletePlaylist(id: Long) {
        playlists = playlists.filterNot { it.id == id }
        pinned = pinned - Collection.UserPlaylist(id).key
        prefs.edit().putStringSet("pinned", pinned).apply()
        savePlaylists()
    }

    fun addToPlaylist(id: Long, songIds: List<Long>) =
        update(id) { p -> p.copy(songIds = p.songIds + songIds.filterNot { it in p.songIds }) }

    // Se trabaja por ID y no por posición: la playlist guardada puede tener canciones que ya no
    // existen en el teléfono, así que la posición en pantalla no coincide con la guardada.
    fun removeFromPlaylist(id: Long, songId: Long) =
        update(id) { p -> p.copy(songIds = p.songIds - songId) }

    /** Mueve [songId] al lugar que ocupa [targetSongId] (la canción vecina visible en pantalla). */
    fun moveInPlaylist(id: Long, songId: Long, targetSongId: Long) = update(id) { p ->
        val from = p.songIds.indexOf(songId)
        val to = p.songIds.indexOf(targetSongId)
        if (from == -1 || to == -1) return@update p
        val list = p.songIds.toMutableList()
        list.add(to, list.removeAt(from))
        p.copy(songIds = list)
    }

    // ---------- Última sesión ----------
    fun saveSession(songIds: List<Long>, index: Int, positionMs: Long) {
        writeIds("session_songs", songIds)
        prefs.edit()
            .putInt("session_index", index)
            .putLong("session_position", positionMs)
            .apply()
    }

    fun loadSession(): LastSession? {
        val ids = readIds("session_songs")
        if (ids.isEmpty()) return null
        return LastSession(
            songIds = ids,
            index = prefs.getInt("session_index", 0),
            positionMs = prefs.getLong("session_position", 0L),
        )
    }

    // ---------- Ajustes ----------
    fun changeSmoothFade(value: Boolean) {
        smoothFade = value
        prefs.edit().putBoolean("smooth_fade", value).apply()
    }

    fun setSkipShort(value: Boolean) {
        skipShortTracks = value
        prefs.edit().putBoolean("skip_short", value).apply()
    }

    // No se llama setPlaybackSpeed: chocaría con el setter que genera `var playbackSpeed`.
    fun saveSpeed(value: Float) {
        playbackSpeed = value
        prefs.edit().putFloat("playback_speed", value).apply()
    }

    fun changeEqEnabled(value: Boolean) {
        eqEnabled = value
        prefs.edit().putBoolean("eq_enabled", value).apply()
    }

    fun changeEqPreset(preset: EqPreset) {
        eqPreset = preset
        prefs.edit().putString("eq_preset", preset.name).apply()
    }

    /** Mover una banda pasa a Personalizado, partiendo de la curva que sonaba. */
    fun changeEqBand(band: Int, db: Float) {
        val gains = eqGains.toMutableList().also { it[band] = db.coerceIn(-EQ_MAX_DB, EQ_MAX_DB) }
        eqCustom = gains
        prefs.edit().putString("eq_custom", gains.joinToString(",")).apply()
        if (eqPreset != EqPreset.Custom) changeEqPreset(EqPreset.Custom)
    }

    fun changeCrossfade(seconds: Int) {
        crossfadeSec = seconds.coerceIn(0, CROSSFADE_MAX_SEC)
        prefs.edit().putInt("crossfade_sec", crossfadeSec).apply()
    }

    fun changeNormalize(value: Boolean) {
        normalizeVolume = value
        prefs.edit().putBoolean("normalize", value).apply()
    }

    fun setArtworkShape(base: ArtworkBase) {
        artworkBase = base
        prefs.edit().putString("artwork_base", base.name).apply()
    }

    fun toggleEffect(effect: ArtworkEffect) {
        artworkEffects = if (effect in artworkEffects) artworkEffects - effect else artworkEffects + effect
        prefs.edit().putStringSet("artwork_effects", artworkEffects.map { it.name }.toSet()).apply()
    }

    fun saveUserName(value: String) {
        userName = value.trim()
        prefs.edit().putString("user_name", userName).apply()
    }

    private fun update(id: Long, block: (Playlist) -> Playlist) {
        playlists = playlists.map { if (it.id == id) block(it) else it }
        savePlaylists()
    }

    private fun savePlaylists() {
        val arr = JSONArray()
        playlists.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("created", p.createdAt)
                    .put("songs", JSONArray(p.songIds)),
            )
        }
        prefs.edit().putString("playlists", arr.toString()).apply()
    }

    private fun readIds(key: String): List<Long> = runCatching {
        val arr = JSONArray(prefs.getString(key, "[]"))
        (0 until arr.length()).map { arr.getLong(it) }
    }.getOrDefault(emptyList())

    private fun writeIds(key: String, ids: List<Long>) {
        prefs.edit().putString(key, JSONArray(ids).toString()).apply()
    }
}
