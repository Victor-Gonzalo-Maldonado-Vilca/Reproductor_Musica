package com.mimusica.app.playback

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import android.util.Log
import com.mimusica.app.data.EQ_BANDS_HZ
import kotlin.math.log10

/**
 * Efectos de sonido sobre la sesión de audio del reproductor: el ecualizador y "Normalizar
 * volumen". Todo lo que suena con ese número de sesión (también el final de la canción anterior
 * durante el crossfade) pasa por estos efectos.
 */
class SoundEngine(private val audioSessionId: Int) {

    private val equalizer: Equalizer? = runCatching { Equalizer(0, audioSessionId) }
        .onFailure { Log.w(TAG, "Este teléfono no permite ecualizador", it) }
        .getOrNull()

    /**
     * Normalizar: un compresor suave sube lo bajito y frena lo fuerte, y un limitador evita que
     * algo "explote". Así las canciones quedan a un volumen parecido. Necesita Android 9.
     */
    private val leveler: DynamicsProcessing? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) runCatching { createLeveler() }
            .onFailure { Log.w(TAG, "Este teléfono no permite normalizar el volumen", it) }
            .getOrNull()
        else null

    /**
     * Aplica la curva (dB por banda de [EQ_BANDS_HZ]) a las bandas que tenga este teléfono,
     * que no siempre son las mismas: cada banda del equipo toma el valor de la curva en su frecuencia.
     */
    fun apply(eqOn: Boolean, gains: List<Float>, normalize: Boolean) {
        equalizer?.runCatching {
            val (min, max) = bandLevelRange.let { it[0].toInt() to it[1].toInt() }
            for (band in 0 until numberOfBands) {
                val hz = getCenterFreq(band.toShort()) / 1000f
                val mB = (gainAt(hz, gains) * 100).toInt().coerceIn(min, max)
                setBandLevel(band.toShort(), mB.toShort())
            }
            enabled = eqOn
        }
        leveler?.runCatching { enabled = normalize }
    }

    fun release() {
        equalizer?.release()
        leveler?.release()
    }

    /** Interpola la curva en escala logarítmica (como oye el oído). */
    private fun gainAt(hz: Float, gains: List<Float>): Float {
        val x = log10(hz.coerceAtLeast(1f))
        val xs = EQ_BANDS_HZ.map { log10(it.toFloat()) }
        if (x <= xs.first()) return gains.first()
        if (x >= xs.last()) return gains.last()
        val i = xs.indexOfLast { it <= x }
        val t = (x - xs[i]) / (xs[i + 1] - xs[i])
        return gains[i] + (gains[i + 1] - gains[i]) * t
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
    private fun createLeveler(): DynamicsProcessing {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            /* channelCount = */ 2,
            /* preEqInUse = */ false, /* preEqBandCount = */ 0,
            /* mbcInUse = */ true, /* mbcBandCount = */ 1,
            /* postEqInUse = */ false, /* postEqBandCount = */ 0,
            /* limiterInUse = */ true,
        ).build()
        return DynamicsProcessing(0, audioSessionId, config).apply {
            setMbcBandAllChannelsTo(
                0,
                DynamicsProcessing.MbcBand(
                    /* inUse = */ true,
                    /* cutoffFrequency = */ 20_000f,
                    /* attackTime = */ 30f,
                    /* releaseTime = */ 500f,
                    /* ratio = */ 3f,
                    /* threshold = */ -24f,
                    /* kneeWidth = */ 8f,
                    /* noiseGateThreshold = */ -90f,
                    /* expanderRatio = */ 1f,
                    /* preGain = */ 0f,
                    /* postGain = */ 7f,
                ),
            )
            setLimiterAllChannelsTo(
                DynamicsProcessing.Limiter(
                    /* inUse = */ true,
                    /* enabled = */ true,
                    /* linkGroup = */ 0,
                    /* attackTime = */ 1f,
                    /* releaseTime = */ 80f,
                    /* ratio = */ 10f,
                    /* threshold = */ -1.5f,
                    /* postGain = */ 0f,
                ),
            )
            enabled = false
        }
    }

    companion object {
        private const val TAG = "SoundEngine"

        /** Si "Normalizar volumen" puede funcionar en este teléfono. */
        val canNormalize: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
    }
}
