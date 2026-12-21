package com.mimusica.app.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import com.mimusica.app.data.OnlineStorage
import com.mimusica.app.data.SongLinks
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.foundation.layout.offset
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
import com.mimusica.app.data.CoverTier
import com.mimusica.app.data.CoverTiers
import com.mimusica.app.data.OnlineMusic
import com.mimusica.app.data.Song
import com.mimusica.app.data.isOnline
import com.mimusica.app.ui.theme.Nocturne
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.absoluteValue

private object ArtCache {
    val images = LruCache<Long, ImageBitmap>(80)
    val missing = mutableSetOf<Long>()
}

/** Olvida la carátula guardada en memoria de un álbum (por ejemplo, tras cambiarle la portada). */
fun forgetAlbumArt(albumId: Long) {
    ArtCache.images.remove(albumId)
    ArtCache.missing -= albumId
}

private fun loadArt(context: Context, song: Song): ImageBitmap? = runCatching {
    if (song.isOnline) {
        // Online: la portada que se guardó al leer las etiquetas (si la tenía).
        OnlineMusic.art(song.id)?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        context.contentResolver.loadThumbnail(song.uri, Size(512, 512), null).asImageBitmap()
    } else {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, song.uri)
            r.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
        } finally {
            r.release()
        }
    }
}.getOrNull()

/** Carátula del álbum de la canción (o null si el archivo no trae imagen). */
@Composable
fun rememberAlbumArt(song: Song?): ImageBitmap? {
    val context = LocalContext.current
    val key = song?.albumId
    val art by produceState(key?.let { ArtCache.images.get(it) }, key) {
        if (song == null || key == null) {
            value = null
            return@produceState
        }
        value = ArtCache.images.get(key)
        if (value != null) return@produceState
        if (key in ArtCache.missing) return@produceState
        val loaded = withContext(Dispatchers.IO) { loadArt(context, song) }
        if (loaded != null) ArtCache.images.put(key, loaded) else ArtCache.missing += key
        value = loaded
    }
    return art
}

/** Top 20: dorado. */
private val GoldColors = listOf(Color(0xFFFFF0A8), Color(0xFFFFD23F), Color(0xFFF2A900), Color(0xFFB8740A))
/** Puestos 21 a 50: celeste, en la línea de Descargas. */
private val CelesteColors = listOf(Color(0xFF9BEFFF), Color(0xFF22B8CF), Color(0xFF0F766E))

private fun tierColors(tier: CoverTier): List<Color>? = when (tier) {
    CoverTier.Gold -> GoldColors
    CoverTier.Celeste -> CelesteColors
    CoverTier.Normal -> null
}

fun gradientFor(seed: Any?): Brush {
    val colors = Nocturne.CoverGradients[(seed.hashCode().absoluteValue) % Nocturne.CoverGradients.size]
    return Brush.linearGradient(colors)
}

/**
 * Portada cuadrada redondeada. Muestra la carátula del archivo si existe;
 * si no, un degradado con un ícono, al estilo del diseño.
 *
 * Con [rankColors] (solo donde la portada representa a UNA canción) se marca su puesto en
 * "Tus más escuchadas": las 20 primeras en dorado y hasta la 50 en celeste. Sin imagen, el
 * degradado toma ese color; con imagen, se le pone un borde fino de ese color.
 */
@Composable
fun Artwork(
    song: Song?,
    size: Dp,
    modifier: Modifier = Modifier,
    corner: Dp = 10.dp,
    fallbackIcon: ImageVector = Icons.Rounded.GraphicEq,
    fallbackBrush: Brush? = null,
    rankColors: Boolean = false,
    /** Sin imagen, dibuja las barras del logo de Nocturne en vez de un ícono (con [logoCloud], con una nube). */
    logo: Boolean = false,
    logoCloud: Boolean = false,
) {
    val art = rememberAlbumArt(song)
    val tier = if (rankColors && song != null) CoverTiers.of(song.id) else CoverTier.Normal
    val tint = tierColors(tier)
    val shape = RoundedCornerShape(corner)
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(fallbackBrush ?: tint?.let { Brush.linearGradient(it) } ?: gradientFor(song?.albumId)),
        contentAlignment = Alignment.Center,
    ) {
        if (art != null) {
            Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (tint != null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .border((size * 0.035f).coerceIn(1.5.dp, 4.dp), Brush.linearGradient(tint), shape),
                )
            }
        } else {
            // En el oro y el celeste no se oscurece: así brillan más.
            if (tint == null) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.15f)))
            if (logo) LogoBars(size, logoCloud)
            else Icon(fallbackIcon, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(size * 0.42f))
        }
        // Sello de la nube en toda portada de una canción online (no en círculos de artista ni en miniaturas diminutas).
        if (song != null && song.isOnline && size >= 40.dp && corner * 2 < size) {
            val b = (size * 0.2f).coerceIn(16.dp, 28.dp)
            Box(
                Modifier.align(Alignment.TopEnd).padding(b * 0.3f).size(b).clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (SongLinks.onDevice(song)) Icons.Rounded.DownloadDone else Icons.Rounded.Cloud,
                    null, tint = Nocturne.Cyan, modifier = Modifier.size(b * 0.58f),
                )
            }
        }
    }
}

/** Las cinco barras del ícono de la app (mismas proporciones), en blanco sobre el degradado de la portada. */
@Composable
private fun LogoBars(size: Dp, cloud: Boolean) {
    val heights = listOf(0.22f, 0.5f, 0.78f, 0.5f, 0.22f)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.layout.Row(
            Modifier.offset(y = if (cloud) -(size * 0.06f) else 0.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(size * 0.035f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            heights.forEach { h ->
                Box(
                    Modifier
                        .size(width = size * 0.07f, height = size * 0.42f * h / 0.78f)
                        .clip(RoundedCornerShape(size * 0.035f))
                        .background(Color.White.copy(alpha = 0.92f)),
                )
            }
        }
        if (cloud) {
            Icon(
                Icons.Rounded.Cloud, null, tint = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.align(Alignment.BottomCenter).offset(y = -(size * 0.09f)).size(size * 0.2f),
            )
        }
    }
}
