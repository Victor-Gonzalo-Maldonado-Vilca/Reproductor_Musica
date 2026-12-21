package com.mimusica.app.data

/**
 * Bandas del ecualizador de Nocturne. Son fijas (no dependen del teléfono): el motor de audio
 * (ver playback/SoundEngine) traslada esta curva a las bandas que tenga cada equipo.
 */
val EQ_BANDS_HZ = listOf(60, 230, 910, 3_600, 14_000)
val EQ_BAND_LABELS = listOf("Graves", "Medio-graves", "Medios", "Medio-agudos", "Agudos")

/** Rango de cada banda, en decibelios. */
const val EQ_MAX_DB = 12f

/** Duración máxima del crossfade, en segundos. */
const val CROSSFADE_MAX_SEC = 12

/** Curvas listas para usar (dB por banda, de graves a agudos). Personalizado usa la del usuario. */
enum class EqPreset(val label: String, val gains: List<Float>?) {
    Flat("Normal", listOf(0f, 0f, 0f, 0f, 0f)),
    BassBoost("Más graves", listOf(7f, 4.5f, 0f, 0f, 0f)),
    Rock("Rock", listOf(5f, 3f, -1.5f, 3f, 5f)),
    Pop("Pop", listOf(-1.5f, 2f, 4f, 2f, -1f)),
    Electronic("Electrónica", listOf(5.5f, 3.5f, 0f, 2f, 4.5f)),
    HipHop("Hip hop", listOf(6f, 4f, 0f, 1.5f, 3f)),
    Jazz("Jazz", listOf(3.5f, 2f, -1f, 2f, 4f)),
    Classical("Clásica", listOf(4f, 2.5f, 0f, 2f, 3.5f)),
    Acoustic("Acústica", listOf(3f, 1.5f, 1.5f, 2.5f, 2.5f)),
    Vocal("Voces", listOf(-2f, -0.5f, 4f, 3.5f, 0.5f)),
    TrebleBoost("Más agudos", listOf(0f, 0f, 0f, 4f, 7f)),
    Custom("Personalizado", null),
}
