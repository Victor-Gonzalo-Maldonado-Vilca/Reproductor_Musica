package com.mimusica.app.data

/** Forma de la carátula en "Ahora suena". */
enum class ArtworkBase(val label: String) {
    Cover("Portada"),
    Vinyl("Vinilo"),
}

private val VinylOnly = setOf(ArtworkBase.Vinyl)
private val CoverOnly = setOf(ArtworkBase.Cover)
private val AnyShape = ArtworkBase.entries.toSet()

/**
 * Efectos que se pueden combinar. Para añadir uno nuevo:
 * una línea aquí (con las formas en que tiene sentido) + su dibujo en AnimatedArtwork.
 * Ajustes solo muestra los efectos de la forma elegida.
 */
enum class ArtworkEffect(
    val label: String,
    val description: String,
    val shapes: Set<ArtworkBase>,
) {
    Spin("Girar", "El disco gira mientras suena la música", VinylOnly),
    Halo("Halo", "Un resplandor que se enciende al reproducir y se apaga en pausa", VinylOnly),
    Ring("Anillo", "Se llena al reproducir y se vacía en pausa", VinylOnly),
    Progress("Anillo de progreso", "Muestra el avance de la canción alrededor del borde", VinylOnly),
    Tilt("Flotar", "La portada se inclina suavemente en 3D mientras suena", CoverOnly),
    Pulse("Rebote", "La carátula se encoge en pausa y rebota al reproducir", AnyShape),
}
