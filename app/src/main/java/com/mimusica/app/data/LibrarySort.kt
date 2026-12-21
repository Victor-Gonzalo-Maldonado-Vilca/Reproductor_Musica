package com.mimusica.app.data

/** Criterios para ordenar la biblioteca. [naturalDesc]: el sentido "normal" es de mayor a menor. */
enum class SortKey(
    val label: String,
    val ascLabel: String,
    val descLabel: String,
    val naturalDesc: Boolean,
) {
    Recent("Fecha agregada", "Más antiguas primero", "Más recientes primero", true),
    Name("Nombre", "A – Z", "Z – A", false),
    Artist("Artista", "A – Z", "Z – A", false),
    Album("Álbum", "A – Z", "Z – A", false),
    Duration("Duración", "Más cortas primero", "Más largas primero", true),
    Plays("Más escuchadas", "Menos escuchadas primero", "Más escuchadas primero", true),
    Count("Cantidad de canciones", "Menos canciones primero", "Más canciones primero", true),
}

/** Orden elegido: criterio + sentido. */
data class LibrarySort(val key: SortKey, val descending: Boolean) {
    val directionLabel get() = if (descending) key.descLabel else key.ascLabel

    /** Mismo criterio con el sentido contrario. */
    fun flipped() = copy(descending = !descending)

    fun encode() = "${key.name}:${if (descending) "desc" else "asc"}"

    companion object {
        val Default = LibrarySort(SortKey.Recent, true)

        fun of(key: SortKey) = LibrarySort(key, key.naturalDesc)

        fun decode(text: String?): LibrarySort? {
            val (k, d) = text?.split(":")?.takeIf { it.size == 2 } ?: return null
            val key = SortKey.entries.firstOrNull { it.name == k } ?: return null
            return LibrarySort(key, d == "desc")
        }
    }
}

/** Ordena canciones; a igualdad, por título, para que el orden sea siempre el mismo. */
fun List<Song>.sortedForLibrary(sort: LibrarySort): List<Song> {
    val byTitle = compareBy<Song> { it.title.lowercase() }
    val primary: Comparator<Song> = when (sort.key) {
        SortKey.Recent -> compareBy { it.dateAdded }
        SortKey.Name -> byTitle
        SortKey.Artist -> compareBy { it.artist.lowercase() }
        SortKey.Album -> compareBy { it.album.lowercase() }
        SortKey.Duration -> compareBy { it.durationMs }
        SortKey.Plays -> compareBy { LibraryStore.playCounts[it.id] ?: 0 }
        SortKey.Count -> byTitle
    }
    return sortedWith((if (sort.descending) primary.reversed() else primary).then(byTitle))
}
