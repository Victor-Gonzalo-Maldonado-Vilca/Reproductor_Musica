package com.mimusica.app.data

import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.id3.valuepair.TextEncoding
import org.jaudiotagger.tag.images.AndroidArtwork
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume

/**
 * Cambios en los archivos de música del teléfono: editar sus etiquetas y borrarlos.
 *
 * Permisos: desde Android 11 hay que pedir acceso a cada archivo con [writeRequest] o
 * [deleteRequest] (Android muestra su propia ventana). En Android 10 la escritura lanza
 * RecoverableSecurityException, que trae la ventana para pedirlo. En Android 8 y 9 basta el
 * permiso WRITE_EXTERNAL_STORAGE. Eso lo resuelve la interfaz (NocturneApp).
 */
/** Etiquetas editables de una canción, tal como están (o quedarán) dentro del archivo. */
data class SongTags(
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val year: String,
)

/** Portada elegida por el usuario, ya recortada en cuadrado y comprimida en JPEG. */
class SongCover(val preview: Bitmap, val jpeg: ByteArray, val sizePx: Int)

/** Lado de la portada que se guarda: suficiente para la pantalla y no engorda el archivo. */
private const val COVER_PX = 800

object SongFiles {

    /** Ventana del sistema para permitir editar el archivo (Android 11+). */
    fun writeRequest(context: Context, song: Song): IntentSender? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            MediaStore.createWriteRequest(context.contentResolver, listOf(song.uri)).intentSender
        } else null

    /** Ventana del sistema que confirma y borra el archivo (Android 11+). */
    fun deleteRequest(context: Context, song: Song): IntentSender? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            MediaStore.createDeleteRequest(context.contentResolver, listOf(song.uri)).intentSender
        } else null

    /**
     * Lee las etiquetas reales del archivo. Mejor que los datos de MediaStore, que rellena lo que
     * falta (por ejemplo, pone el nombre de la carpeta como álbum).
     */
    suspend fun readTags(context: Context, song: Song): SongTags = withContext(Dispatchers.IO) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, song.uri)
            // Al editar se ven los nombres ya reparados; al guardar quedan bien (en Unicode) dentro del archivo.
            fun get(key: Int) = TextFix.repair(r.extractMetadata(key))?.trim().orEmpty()
            SongTags(
                title = get(MediaMetadataRetriever.METADATA_KEY_TITLE).ifBlank { song.title },
                artist = get(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = get(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                genre = get(MediaMetadataRetriever.METADATA_KEY_GENRE),
                year = get(MediaMetadataRetriever.METADATA_KEY_YEAR).take(4),
            )
        } catch (e: Exception) {
            SongTags(song.title, "", "", "", "")
        } finally {
            r.release()
        }
    }

    /**
     * Prepara una imagen de la galería como portada: la recorta en cuadrado (centrada), la reduce a
     * [COVER_PX] y la comprime. Devuelve null si no se pudo leer.
     */
    suspend fun prepareCover(context: Context, uri: Uri): SongCover? = withContext(Dispatchers.IO) {
        runCatching {
            val src: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // ImageDecoder respeta la orientación de las fotos (si no, salen giradas).
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    decoder.setTargetSampleSize((minOf(info.size.width, info.size.height) / COVER_PX).coerceAtLeast(1))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= COVER_PX) sample *= 2
                context.contentResolver.openInputStream(uri)!!.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                }!!
            }
            val side = minOf(src.width, src.height)
            val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
            val px = minOf(side, COVER_PX)
            val cover = Bitmap.createScaledBitmap(square, px, px, true)
            val jpeg = ByteArrayOutputStream().use { out ->
                cover.compress(Bitmap.CompressFormat.JPEG, 90, out)
                out.toByteArray()
            }
            SongCover(cover, jpeg, px)
        }.getOrNull()
    }

    /**
     * Escribe las etiquetas (y la portada, si se eligió una) DENTRO del archivo, para que también se
     * vean en otras apps. Se edita una copia en caché (la librería necesita un File) y luego se
     * reemplaza el original.
     */
    suspend fun writeTags(context: Context, song: Song, tags: SongTags, cover: SongCover?) =
        withContext(Dispatchers.IO) {
            val ext = song.path.substringAfterLast('.', "").lowercase()
            require(ext.isNotBlank()) { "Formato desconocido" }
            configureTagOptions()
            val tmp = File(context.cacheDir, "edit_${song.id}.$ext")
            try {
                context.contentResolver.openInputStream(song.uri)!!.use { input ->
                    tmp.outputStream().use { input.copyTo(it) }
                }
                val audio = AudioFileIO.read(tmp)
                val tag = audio.tagOrCreateAndSetDefault
                listOf(
                    FieldKey.TITLE to tags.title,
                    FieldKey.ARTIST to tags.artist,
                    FieldKey.ALBUM to tags.album,
                    FieldKey.GENRE to tags.genre,
                    FieldKey.YEAR to tags.year,
                ).forEach { (key, value) ->
                    // Un campo vacío se borra: la app lo mostrará como "desconocido".
                    if (value.isBlank()) runCatching { tag.deleteField(key) } else tag.setField(key, value.trim())
                }
                if (cover != null) {
                    val art = AndroidArtwork().apply {
                        binaryData = cover.jpeg
                        mimeType = "image/jpeg"
                        pictureType = 3 // portada frontal
                        description = ""
                        width = cover.sizePx
                        height = cover.sizePx
                    }
                    runCatching { tag.deleteArtworkField() }
                    tag.setField(art)
                }
                audio.commit()
                // "wt" = sobrescribir desde cero. Aquí Android 10 puede pedir permiso (ver arriba).
                context.contentResolver.openOutputStream(song.uri, "wt")!!.use { out ->
                    tmp.inputStream().use { it.copyTo(out) }
                }
            } finally {
                tmp.delete()
            }
            scan(context, song.path)
        }

    private fun configureTagOptions() {
        TagOptionSingleton.getInstance().apply {
            // Sin esto la librería intenta usar clases de imagen de Java de escritorio, que Android no tiene.
            isAndroid = true
            // Textos siempre en Unicode. Por defecto se guardan en ISO-8859-1 y, si llevan tildes o ñ,
            // Android "adivina" otra codificación y muestra caracteres chinos/japoneses.
            id3v23DefaultTextEncoding = TextEncoding.UTF_16 // ID3v2.3: UTF-16 con BOM
            id3v24DefaultTextEncoding = TextEncoding.UTF_8
            id3v24UnicodeTextEncoding = TextEncoding.UTF_8
            // También se reescriben en Unicode los campos que ya estaban (artista, álbum...).
            isResetTextEncodingForExistingFrames = true
        }
    }

    /**
     * Escribe título, artista, álbum y portada en un archivo que ya está en el almacenamiento de la app
     * (las descargas de la nube). Si el formato no lo permite, el archivo queda como estaba.
     */
    suspend fun tagLocalFile(file: File, title: String, artist: String, album: String, coverJpeg: ByteArray?) =
        withContext(Dispatchers.IO) {
            runCatching {
                configureTagOptions()
                val audio = AudioFileIO.read(file)
                val tag = audio.tagOrCreateAndSetDefault
                if (title.isNotBlank()) tag.setField(FieldKey.TITLE, title)
                if (artist.isNotBlank()) tag.setField(FieldKey.ARTIST, artist)
                if (album.isNotBlank()) tag.setField(FieldKey.ALBUM, album)
                if (coverJpeg != null) {
                    val art = AndroidArtwork().apply {
                        binaryData = coverJpeg
                        mimeType = "image/jpeg"
                        pictureType = 3
                        description = ""
                    }
                    runCatching { tag.deleteArtworkField() }
                    tag.setField(art)
                }
                audio.commit()
            }
        }

    /** Borra el archivo. En Android 11+ no hace falta: lo borra la ventana de [deleteRequest]. */
    suspend fun delete(context: Context, song: Song) = withContext(Dispatchers.IO) {
        context.contentResolver.delete(song.uri, null, null)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) File(song.path).delete()
    }

    /** Pide a Android que vuelva a leer el archivo, para que MediaStore tenga los datos nuevos. */
    private suspend fun scan(context: Context, path: String) {
        withTimeoutOrNull(5_000) {
            suspendCancellableCoroutine { cont ->
                MediaScannerConnection.scanFile(context, arrayOf(path), null) { _, _ ->
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }
}
