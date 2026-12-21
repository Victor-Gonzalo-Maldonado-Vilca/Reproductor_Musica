package com.mimusica.app.data

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Artista que se muestra cuando todavía no se sabe de quién es: esas canciones quedan "Pendientes". */
const val UNKNOWN_ARTIST = "Desconocido"

/** Canción online a la que todavía le falta el artista (para el filtro "Pendientes"). */
val Song.isPending: Boolean get() = isOnline && artist == UNKNOWN_ARTIST

/** Canción del teléfono a la que todavía le falta el artista (para el filtro "Pendientes" de la Biblioteca). */
val Song.isPendingLocal: Boolean get() = !isOnline && !isWhatsApp && artist == "Artista desconocido"

/**
 * Nombres corregidos de la música online, sin tocar los archivos de Drive:
 * 1. Lo que edites en la app (⋮ → Editar información) manda siempre.
 * 2. Si no, la lista de correcciones que viene dentro de la app (tools/correcciones-musica.csv).
 * 3. Si no, lo que se leyó del archivo.
 */
object OnlineEdits {

    private class Fix(val title: String, val artist: String, val album: String?)

    private var builtIn: Map<String, Fix> = emptyMap()
    private var mine: MutableMap<String, Fix> = mutableMapOf()
    private lateinit var file: File

    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.filesDir, "online_edits.json")
        builtIn = runCatching {
            context.assets.open("online_corrections.csv").use { parseCsv(it.readBytes().decodeToString()) }
        }.getOrDefault(emptyMap())
        mine = runCatching { readMine() }.getOrDefault(mutableMapOf())
    }

    fun apply(song: Song): Song {
        if (!song.isOnline || !::file.isInitialized) return song
        val fix = mine[song.driveId] ?: builtIn[song.driveId] ?: return song
        return song.copy(
            title = fix.title.ifBlank { song.title },
            artist = fix.artist.ifBlank { UNKNOWN_ARTIST },
            album = fix.album?.ifBlank { null } ?: song.album,
        )
    }

    /** Guarda lo que editaste de una canción online. */
    fun save(song: Song, title: String, artist: String, album: String) {
        mine[song.driveId] = Fix(title.trim(), artist.trim(), album.trim().ifBlank { null })
        writeMine()
        OnlineMusic.reapplyEdits()
    }

    // ---------------- Archivos ----------------

    private fun readMine(): MutableMap<String, Fix> {
        if (!file.exists()) return mutableMapOf()
        val o = JSONObject(file.readText())
        return o.keys().asSequence().associateWith { k ->
            val f = o.getJSONObject(k)
            Fix(f.getString("title"), f.getString("artist"), f.optString("album").ifBlank { null })
        }.toMutableMap()
    }

    private fun writeMine() {
        val o = JSONObject()
        mine.forEach { (k, f) ->
            o.put(k, JSONObject().put("title", f.title).put("artist", f.artist).put("album", f.album ?: ""))
        }
        file.writeText(o.toString())
    }

    /**
     * Lee la lista (separada por ";", como la guarda Excel). Se ubican las columnas por su nombre:
     * Título, Artista e IdDrive; "Álbum" es opcional.
     */
    private fun parseCsv(text: String): Map<String, Fix> {
        val rows = splitCsv(text.removePrefix("\uFEFF"))
        if (rows.isEmpty()) return emptyMap()
        val head = rows.first().map { it.trim().lowercase() }
        val iTitle = head.indexOfFirst { it.startsWith("t") && "tulo" in it }
        val iArtist = head.indexOf("artista")
        val iAlbum = head.indexOfFirst { it == "álbum" || it == "album" }
        val iId = head.indexOf("iddrive")
        if (iTitle < 0 || iArtist < 0 || iId < 0) return emptyMap()
        return rows.drop(1).mapNotNull { r ->
            val id = r.getOrNull(iId)?.trim().orEmpty()
            if (id.isEmpty()) null
            else id to Fix(r.getOrNull(iTitle)?.trim().orEmpty(), r.getOrNull(iArtist)?.trim().orEmpty(),
                if (iAlbum >= 0) r.getOrNull(iAlbum)?.trim() else null)
        }.toMap()
    }

    /** CSV con ";" y comillas (un título puede llevar ";" o comillas dentro). */
    private fun splitCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && c == ';' -> { row.add(cell.toString()); cell.clear() }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                    row.add(cell.toString()); cell.clear()
                    if (row.any { it.isNotBlank() }) rows.add(row)
                    row = mutableListOf()
                }
                else -> cell.append(c)
            }
            i++
        }
        row.add(cell.toString())
        if (row.any { it.isNotBlank() }) rows.add(row)
        return rows
    }
}
