package com.mimusica.app.data

import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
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
     * Escribe título, artista y álbum DENTRO del archivo, para que también se vean en otras apps.
     * Se edita una copia en caché (la librería necesita un File) y luego se reemplaza el original.
     */
    suspend fun writeTags(context: Context, song: Song, title: String, artist: String, album: String) =
        withContext(Dispatchers.IO) {
            val ext = song.path.substringAfterLast('.', "").lowercase()
            require(ext.isNotBlank()) { "Formato desconocido" }
            val tmp = File(context.cacheDir, "edit_${song.id}.$ext")
            try {
                context.contentResolver.openInputStream(song.uri)!!.use { input ->
                    tmp.outputStream().use { input.copyTo(it) }
                }
                val audio = AudioFileIO.read(tmp)
                val tag = audio.tagOrCreateAndSetDefault
                listOf(FieldKey.TITLE to title, FieldKey.ARTIST to artist, FieldKey.ALBUM to album)
                    .forEach { (key, value) ->
                        // Un campo vacío se borra: la app lo mostrará como "desconocido".
                        if (value.isBlank()) tag.deleteField(key) else tag.setField(key, value.trim())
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
