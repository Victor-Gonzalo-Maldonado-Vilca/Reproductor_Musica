package com.mimusica.app.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListeningExecutorService
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Executors

/**
 * Carga la portada para la notificación, la pantalla de bloqueo y los controles del panel.
 *
 * A cada canción se le da como "artworkUri" la URI del propio archivo de audio
 * (content://media/external/audio/media/<id>). Esta clase reconoce esas URI y saca la portada
 * del archivo, igual que hace la app en sus pantallas. La dirección antigua de carátulas
 * (…/audio/albumart/…) ya no funciona desde Android 10 y por eso la portada salía negra.
 */
@UnstableApi
class AudioArtBitmapLoader(private val context: Context) : BitmapLoader {

    /** Para cualquier otra URI o imagen en bytes, el cargador normal de Media3. */
    private val fallback = DataSourceBitmapLoader(context)
    private val executor: ListeningExecutorService = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    override fun supportsMimeType(mimeType: String) = fallback.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = fallback.decodeBitmap(data)

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
        if (uri.toString().startsWith(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI.toString())) {
            executor.submit<Bitmap> { fromAudioFile(uri) ?: error("La canción no trae portada") }
        } else {
            fallback.loadBitmap(uri)
        }

    private fun fromAudioFile(uri: Uri): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.loadThumbnail(uri, Size(ART_PX, ART_PX), null)
        } else {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, uri)
                val bytes = r.embeddedPicture ?: return@runCatching null
                // Se reduce al leerla: la notificación no necesita una imagen de 3000 px.
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= ART_PX) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            } finally {
                r.release()
            }
        }
    }.getOrNull()

    fun release() = executor.shutdown()

    private companion object {
        const val ART_PX = 512
    }
}
