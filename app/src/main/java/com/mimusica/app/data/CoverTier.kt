package com.mimusica.app.data

import androidx.compose.runtime.derivedStateOf

/** Color de la portada según el puesto en "Tus más escuchadas". */
enum class CoverTier { Gold, Celeste, Normal }

object CoverTiers {
    const val GOLD_COUNT = 20
    const val CELESTE_UNTIL = 50

    /**
     * Puesto de cada canción del Top 50 (0 = la más escuchada). Igual que la lista de la app:
     * solo cuentan las canciones que siguen en el teléfono. Se recalcula solo cuando cambian las
     * reproducciones o la biblioteca, no en cada dibujo.
     */
    private val ranks = derivedStateOf {
        val present = (MusicRepository.songs + MusicRepository.whatsappAudios + OnlineMusic.songs).mapTo(HashSet()) { it.id }
        LibraryStore.mostPlayed()
            .filter { it in present }
            .take(CELESTE_UNTIL)
            .withIndex()
            .associate { (rank, id) -> id to rank }
    }

    fun of(songId: Long): CoverTier = when (ranks.value[SongLinks.canonical(songId)]) {
        null -> CoverTier.Normal
        in 0 until GOLD_COUNT -> CoverTier.Gold
        else -> CoverTier.Celeste
    }
}
