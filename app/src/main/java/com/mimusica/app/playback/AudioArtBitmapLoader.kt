package com.mimusica.app.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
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
        if (uri == BRAND_URI) {
            executor.submit<Bitmap> { brandedCover }
        } else if (uri.toString().startsWith(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI.toString())) {
            // Sin portada: la de la marca, así el panel del sistema toma los colores de Nocturne.
            executor.submit<Bitmap> { coverFromAudio(context, uri, ART_PX) ?: brandedCover }
        } else {
            fallback.loadBitmap(uri)
        }

    /**
     * Portada de Nocturne para canciones sin imagen: degradado morado → cian con las barras de
     * onda, igual que en la app. Android 13+ pinta el panel con los colores de la portada, así que
     * con esta imagen el panel queda con los colores de la app. Se dibuja una sola vez.
     */
    private val brandedCover: Bitmap by lazy { brandedCover(ART_PX) }

    fun release() = executor.shutdown()

    companion object {
        /** Portada guardada dentro del archivo de audio, reducida a unos [px] píxeles; null si no tiene. */
        fun coverFromAudio(context: Context, uri: Uri, px: Int): Bitmap? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(uri, Size(px, px), null)
            } else {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(context, uri)
                    val bytes = r.embeddedPicture ?: return@runCatching null
                    // Se reduce al leerla: la notificación no necesita una imagen de 3000 px.
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                } finally {
                    r.release()
                }
            }
        }.getOrNull()


        fun brandedCover(px: Int): Bitmap {
            val size = px.toFloat()
            return Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { bmp ->
                val canvas = Canvas(bmp)
                canvas.drawRect(0f, 0f, size, size, Paint().apply {
                    shader = LinearGradient(0f, 0f, size, size, PURPLE, CYAN, Shader.TileMode.CLAMP)
                })
                // Velo oscuro, como el de las portadas vacías dentro de la app.
                canvas.drawRect(0f, 0f, size, size, Paint().apply { color = 0x26000000 })
                // Barras de onda (las mismas proporciones que WaveBars).
                val heights = floatArrayOf(0.35f, 0.65f, 1f, 0.65f, 0.35f)
                val area = size * 0.42f
                val gap = area / (heights.size * 2 - 1)
                val left = (size - area) / 2
                val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6FFFFFF.toInt() }
                heights.forEachIndexed { i, h ->
                    val barH = area * h
                    val x = left + i * gap * 2
                    val top = (size - barH) / 2
                    canvas.drawRoundRect(RectF(x, top, x + gap, top + barH), gap / 2, gap / 2, bar)
                }
            }
        }

        private const val ART_PX = 512
        /** Pide la portada de la marca (canciones online sin imagen). */
        val BRAND_URI: Uri = Uri.parse("nocturne://brand")
        /** Colores de la marca (Nocturne.Purple y Nocturne.Cyan del tema). */
        const val PURPLE = 0xFF8B7CF6.toInt()
        const val CYAN = 0xFF4FD8EE.toInt()
    }
}
