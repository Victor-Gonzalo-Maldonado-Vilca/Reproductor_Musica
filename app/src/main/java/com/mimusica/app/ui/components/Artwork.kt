package com.mimusica.app.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mimusica.app.data.Song
import com.mimusica.app.ui.theme.Nocturne
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.absoluteValue

/**
 * Carátulas ya cargadas, en memoria. El límite es en bytes (antes eran 80 imágenes de 512 px,
 * hasta ~80 MB de RAM). Al salir de la app se vacía (MainActivity.onTrimMemory).
 */
object ArtCache {
    private val maxBytes = (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(24L * 1024 * 1024).toInt()
    val images = object : LruCache<String, ImageBitmap>(maxBytes) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    /** Álbumes sin imagen: no se vuelve a intentar leerlos. */
    val missing = mutableSetOf<Long>()

    /** Tras volver a escanear: puede haber carátulas nuevas o canciones que ya no existen. */
    fun clear() {
        images.evictAll()
        missing.clear()
    }
}

// Las filas y la barra inferior son pequeñas: con 200 px sobra y ocupa ~6 veces menos que 512.
private const val SMALL_PX = 200
private const val LARGE_PX = 512

private fun loadArt(context: Context, song: Song, px: Int): ImageBitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        context.contentResolver.loadThumbnail(song.uri, Size(px, px), null).asImageBitmap()
    } else {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, song.uri)
            val bytes = r.embeddedPicture ?: return@runCatching null
            // Se reduce al decodificar: una portada de 3000 px a tamaño completo ocuparía ~36 MB.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?.asImageBitmap()
        } finally {
            r.release()
        }
    }
}.getOrNull()

/** Carátula del álbum de la canción (o null si el archivo no trae imagen). [small] para miniaturas. */
@Composable
fun rememberAlbumArt(song: Song?, small: Boolean = false): ImageBitmap? {
    val context = LocalContext.current
    val albumId = song?.albumId
    val large = albumId?.let { "$it:L" }
    val key = albumId?.let { if (small) "$it:S" else large }
    // Si ya está la grande, sirve también para una miniatura.
    fun cached() = large?.let { ArtCache.images.get(it) } ?: key?.let { ArtCache.images.get(it) }
    val art by produceState(cached(), key) {
        if (song == null || key == null || albumId == null) {
            value = null
            return@produceState
        }
        value = cached()
        if (value != null) return@produceState
        if (albumId in ArtCache.missing) return@produceState
        val loaded = withContext(Dispatchers.IO) { loadArt(context, song, if (small) SMALL_PX else LARGE_PX) }
        if (loaded != null) ArtCache.images.put(key, loaded) else ArtCache.missing += albumId
        value = loaded
    }
    return art
}

fun gradientFor(seed: Any?): Brush {
    val colors = Nocturne.CoverGradients[(seed.hashCode().absoluteValue) % Nocturne.CoverGradients.size]
    return Brush.linearGradient(colors)
}

/**
 * Portada cuadrada redondeada. Muestra la carátula del archivo si existe;
 * si no, un degradado con un ícono, al estilo del diseño.
 */
@Composable
fun Artwork(
    song: Song?,
    size: Dp,
    modifier: Modifier = Modifier,
    corner: Dp = 10.dp,
    fallbackIcon: ImageVector = Icons.Rounded.GraphicEq,
    fallbackBrush: Brush? = null,
) {
    val art = rememberAlbumArt(song, small = size <= 96.dp)
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(fallbackBrush ?: gradientFor(song?.albumId)),
        contentAlignment = Alignment.Center,
    ) {
        if (art != null) {
            Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.15f)))
            Icon(fallbackIcon, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(size * 0.42f))
        }
    }
}
