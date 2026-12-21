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
    Arm("Brazo", "La aguja baja sobre el disco al reproducir y se levanta en pausa", VinylOnly),
    Shine("Reflejo", "Un brillo recorre la portada de vez en cuando", CoverOnly),
    Bars("Ecualizador", "Barras que bailan al ritmo en la parte baja de la portada", CoverOnly),
    Glow("Luz ambiental", "Una luz de color respira detrás de la portada", CoverOnly),
    Border("Borde de progreso", "El avance de la canción recorre el borde de la portada", CoverOnly),
    Pulse("Rebote", "La carátula se encoge en pausa y rebota al reproducir", AnyShape),
}
