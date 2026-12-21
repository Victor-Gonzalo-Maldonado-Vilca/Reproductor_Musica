package com.mimusica.app.data

import android.content.Context
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File

/** Una línea de la letra. [timeMs] es cuándo empieza a cantarse (-1 si la letra no está sincronizada). */
data class LyricLine(val timeMs: Long, val text: String)

/** Letra de una canción. [synced] = trae tiempos y se puede resaltar la línea que suena. */
data class Lyrics(val lines: List<LyricLine>, val synced: Boolean, val source: LyricsSource) {
    /** Índice de la línea que se canta en [positionMs], o -1 si todavía no empieza. */
    fun currentIndex(positionMs: Long): Int {
        if (!synced) return -1
        // Búsqueda binaria: la última línea cuyo tiempo ya pasó.
        var lo = 0
        var hi = lines.lastIndex
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (lines[mid].timeMs <= positionMs) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return found
    }
}

/** De dónde salió la letra: importada por el usuario, un .lrc al lado del archivo o dentro del archivo. */
enum class LyricsSource { Imported, Sidecar, Embedded }

/**
 * Lee el formato LRC:
 *   [ti:Título]            ← etiquetas, se ignoran
 *   [offset:+250]          ← corrimiento en ms (positivo = la letra va antes)
 *   [00:12.34]Una línea    ← minuto:segundo.centésimas + texto
 *   [00:20.00][01:05.50]Coro  ← la misma línea en varios momentos
 */
object LrcParser {
    private val timeTag = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val offsetTag = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

    fun parse(raw: String, source: LyricsSource): Lyrics? {
        val text = raw.removePrefix("\uFEFF") // marca BOM de algunos editores de Windows
        val offset = offsetTag.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val synced = mutableListOf<LyricLine>()
        val plain = mutableListOf<String>()
        text.lineSequence().forEach { line ->
            val tags = timeTag.findAll(line).toList()
            if (tags.isEmpty()) {
                // Sin tiempo: puede ser letra normal o una etiqueta tipo [ar:...] que se descarta.
                val t = line.trim()
                if (t.isNotEmpty() && !(t.startsWith("[") && t.endsWith("]"))) plain += t
                return@forEach
            }
            val lyric = line.substring(tags.last().range.last + 1).trim()
            tags.forEach { m ->
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                // ".5" = 500 ms, ".50" = 500 ms, ".500" = 500 ms
                val ms = if (frac.isEmpty()) 0 else frac.padEnd(3, '0').take(3).toLong()
                synced += LyricLine((min * 60_000 + sec * 1000 + ms - offset).coerceAtLeast(0), lyric)
            }
        }
        return when {
            synced.isNotEmpty() -> Lyrics(synced.sortedBy { it.timeMs }, synced = true, source)
            plain.isNotEmpty() -> Lyrics(plain.map { LyricLine(-1, it) }, synced = false, source)
            else -> null
        }
    }
}

/** Busca, guarda e importa letras. Recuerda las últimas para no releer el archivo cada vez. */
object LyricsStore {
    /** Letras ya buscadas; [NONE] marca las canciones sin letra (para no volver a buscar). */
    private val cache = LruCache<Long, Lyrics>(30)
    private val NONE = Lyrics(emptyList(), false, LyricsSource.Imported)

    /** Archivos grandes (WAV) no se copian solo para buscar la letra. */
    private const val MAX_COPY_BYTES = 60L * 1024 * 1024

    private fun importedFile(context: Context, song: Song) = importedFile(context, song.id)

    /** Archivo de la letra importada de una canción (por id). También lo usa la copia de seguridad. */
    fun importedFile(context: Context, songId: Long) = File(File(context.filesDir, "lyrics"), "$songId.lrc")

    /** Olvida las letras ya leídas (después de restaurar una copia). */
    fun forgetAll() = cache.evictAll()

    suspend fun load(context: Context, song: Song): Lyrics? = withContext(Dispatchers.IO) {
        cache.get(song.id)?.let { return@withContext it.takeIf { l -> l !== NONE } }
        val found = fromImported(context, song) ?: fromSidecar(song) ?: fromEmbedded(context, song)
        cache.put(song.id, found ?: NONE)
        found
    }

    /** 1) La que el usuario importó: está en la carpeta privada de la app. */
    private fun fromImported(context: Context, song: Song): Lyrics? = runCatching {
        LrcParser.parse(importedFile(context, song).readText(), LyricsSource.Imported)
    }.getOrNull()

    /** 2) Un .lrc con el mismo nombre al lado de la canción (Android 11+ suele no dejar leerlo). */
    private fun fromSidecar(song: Song): Lyrics? = runCatching {
        if (song.path.isBlank()) return null
        val lrc = File(song.path.substringBeforeLast('.') + ".lrc")
        LrcParser.parse(lrc.readText(), LyricsSource.Sidecar)
    }.getOrNull()

    /** 3) La letra guardada dentro del archivo (etiqueta USLT en MP3, LYRICS en FLAC/OGG...). */
    private fun fromEmbedded(context: Context, song: Song): Lyrics? {
        if (song.isWhatsApp || song.isOnline) return null
        // Primero directo por la ruta (funciona con el permiso de audio en la mayoría de teléfonos).
        runCatching { readLyricsTag(File(song.path)) }.getOrNull()?.let { return it }
        // Si no, una copia temporal (Android 10 no deja abrir la ruta directamente).
        if (song.sizeBytes > MAX_COPY_BYTES) return null
        val ext = song.path.substringAfterLast('.', "").ifBlank { return null }
        val tmp = File(context.cacheDir, "lyrics_${song.id}.$ext")
        return try {
            context.contentResolver.openInputStream(song.uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            runCatching { readLyricsTag(tmp) }.getOrNull()
        } finally {
            tmp.delete()
        }
    }

    private fun readLyricsTag(file: File): Lyrics? {
        val raw = AudioFileIO.read(file).tag?.getFirst(FieldKey.LYRICS)
        return if (raw.isNullOrBlank()) null else LrcParser.parse(raw, LyricsSource.Embedded)
    }

    /**
     * Importa un .lrc elegido por el usuario y lo guarda para esa canción.
     * Devuelve la letra, o null si el archivo no tenía letra válida.
     */
    suspend fun import(context: Context, song: Song, uri: Uri): Lyrics? = withContext(Dispatchers.IO) {
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
        }.getOrNull() ?: return@withContext null
        val lyrics = LrcParser.parse(text, LyricsSource.Imported) ?: return@withContext null
        val file = importedFile(context, song)
        file.parentFile?.mkdirs()
        file.writeText(text)
        cache.put(song.id, lyrics)
        lyrics
    }

    /** Borra la letra importada; vuelve a buscar en el archivo por si trae la suya. */
    suspend fun removeImported(context: Context, song: Song): Lyrics? = withContext(Dispatchers.IO) {
        importedFile(context, song).delete()
        cache.remove(song.id)
        load(context, song)
    }
}
