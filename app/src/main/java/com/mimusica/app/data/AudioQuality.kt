package com.mimusica.app.data

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Nivel de calidad del audio:
 * - HiRes: más que un CD (24 bits o más, o más de 48 kHz).
 * - Lossless: sin pérdida (FLAC/WAV) pero con calidad de CD (16 bits / 44.1–48 kHz).
 * - Standard: con pérdida (MP3, AAC, OGG...).
 */
enum class QualityTier(val badge: String?) {
    HiRes("HI-RES"),
    Lossless("LOSSLESS"),
    Standard(null),
}

/** Calidad medida de un archivo. [bits] y [sampleRate] son null si Android no los dio. */
data class AudioQuality(val tier: QualityTier, val bits: Int?, val sampleRate: Int?) {
    /** Por ejemplo "24-bit / 96 kHz", "16-bit / 44.1 kHz" o "48 kHz". */
    val detail: String?
        get() {
            val khz = sampleRate?.let { hz ->
                val k = hz / 1000.0
                if (k % 1.0 == 0.0) "${k.toInt()} kHz" else "%.1f kHz".format(k)
            }
            return listOfNotNull(bits?.let { "$it-bit" }, khz).joinToString(" / ").ifBlank { null }
        }
}

/** Mide la calidad real de cada archivo y la recuerda (medirla abre el archivo). */
object AudioQualityStore {
    private val cache = ConcurrentHashMap<Long, AudioQuality>()
    private val STANDARD = AudioQuality(QualityTier.Standard, null, null)

    /** Lo que ya se sabe sin abrir el archivo: lo medido antes, o Standard si es un formato con pérdida. */
    fun cached(song: Song): AudioQuality? = when {
        !song.isLossless -> STANDARD
        // Online no se mide (habría que descargar el archivo): se sabe que es sin pérdida por el formato.
        song.isOnline -> AudioQuality(QualityTier.Lossless, null, null)
        else -> cache[song.id]
    }

    suspend fun detect(context: Context, song: Song): AudioQuality {
        cached(song)?.let { return it }
        return withContext(Dispatchers.IO) {
            val (bits, rate) = read(context, song)
            val hiRes = when {
                bits != null || rate != null -> (bits ?: 0) >= 24 || (rate ?: 0) > 48_000
                else -> estimateHiRes(song)
            }
            AudioQuality(if (hiRes) QualityTier.HiRes else QualityTier.Lossless, bits, rate)
                .also { cache[song.id] = it }
        }
    }

    /** Bits por muestra y frecuencia (Hz). Android 12+ los da directo; antes se buscan en el formato. */
    private fun read(context: Context, song: Song): Pair<Int?, Int?> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, song.uri)
                val bits = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull()
                val rate = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()
                if (bits != null || rate != null) return bits?.takeIf { it > 0 } to rate?.takeIf { it > 0 }
            } catch (_: Exception) {
            } finally {
                r.release()
            }
        }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, song.uri, null)
            val format = (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: return null to null
            val rate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else null
            val bits = when {
                format.containsKey("bits-per-sample") -> format.getInteger("bits-per-sample")
                format.containsKey(MediaFormat.KEY_PCM_ENCODING) -> when (format.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                    3 -> 8 // ENCODING_PCM_8BIT
                    2 -> 16 // ENCODING_PCM_16BIT
                    21 -> 24 // ENCODING_PCM_24BIT_PACKED
                    22, 4 -> 32 // ENCODING_PCM_32BIT, ENCODING_PCM_FLOAT
                    else -> null
                }
                else -> null
            }
            return bits to rate
        } catch (_: Exception) {
            return null to null
        } finally {
            extractor.release()
        }
    }

    /**
     * Último recurso si Android no dice nada: el peso por segundo. Un WAV de CD usa 1411 kbps exactos
     * y un FLAC de CD ronda 700–1000; por encima de ~1500 casi seguro es de alta resolución.
     */
    private fun estimateHiRes(song: Song): Boolean {
        if (song.durationMs <= 0) return false
        val kbps = song.sizeBytes * 8 / song.durationMs
        return kbps > if (song.format == "WAV") 1500 else 1600
    }
}
