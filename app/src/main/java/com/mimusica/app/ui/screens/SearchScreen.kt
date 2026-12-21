package com.mimusica.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.ui.AppActions
import com.mimusica.app.data.Collection
import com.mimusica.app.data.LibraryStore
import com.mimusica.app.data.MusicRepository
import com.mimusica.app.data.OnlineMusic
import com.mimusica.app.ui.components.Tab
import com.mimusica.app.data.Song
import com.mimusica.app.playback.PlayerController
import com.mimusica.app.ui.components.Artwork
import com.mimusica.app.ui.components.SectionTitle
import com.mimusica.app.ui.components.SongRow
import com.mimusica.app.ui.theme.Nocturne
import java.text.Normalizer

private fun String.norm() = Normalizer.normalize(lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

@Composable
fun SearchScreen(actions: AppActions, contentPadding: PaddingValues) {
    var query by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val q = query.trim().norm()
    val all = MusicRepository.songs
    // Toda la biblioteca en orden alfabético: es la cola al tocar una canción, haya búsqueda o no.
    val library = all.sortedBy { it.title.lowercase() }
    val songs: List<Song> = if (q.isEmpty()) library
    else all.filter { it.title.norm().contains(q) || it.artist.norm().contains(q) || it.album.norm().contains(q) }
    val artists = if (q.isEmpty()) emptyList() else MusicRepository.artists.filter { it.name.norm().contains(q) }.take(8)
    val albums = if (q.isEmpty()) emptyList() else MusicRepository.albums.filter { it.title.norm().contains(q) }.take(8)
    // También busca en la música online (Google Drive), en su propia sección.
    val cloud = if (q.isEmpty()) emptyList() else OnlineMusic.songs
        .filter { it.title.norm().contains(q) || it.artist.norm().contains(q) || it.album.norm().contains(q) }
        .sortedBy { it.title.lowercase() }

    LazyColumn(contentPadding = contentPadding) {
        item {
            Text(
                "Buscar", color = Nocturne.TextPrimary, fontSize = 30.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 14.dp),
            )
        }
        item {
            TextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Canciones, artistas o álbumes", color = Nocturne.TextMuted, fontSize = 15.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Nocturne.TextSecondary) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        Icon(Icons.Rounded.Close, "Borrar", tint = Nocturne.TextSecondary, modifier = Modifier.clip(androidx.compose.foundation.shape.CircleShape).clickable { query = "" }.padding(8.dp))
                    }
                },
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Nocturne.Surface,
                    unfocusedContainerColor = Nocturne.Surface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = Nocturne.TextPrimary,
                    unfocusedTextColor = Nocturne.TextPrimary,
                    cursorColor = Nocturne.Cyan,
                ),
                // La lupa del teclado también guarda la búsqueda.
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    LibraryStore.addSearch(query)
                    focusManager.clearFocus()
                }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            )
        }

        // ---------- Búsquedas recientes (solo con el buscador vacío) ----------
        val recents = LibraryStore.recentSearches
        if (q.isEmpty() && recents.isNotEmpty()) {
            item {
                SectionTitle(
                    "Búsquedas recientes", Modifier.padding(top = 20.dp, bottom = 4.dp),
                    action = "Borrar todo",
                ) { LibraryStore.clearSearches() }
            }
            items(recents, key = { "r$it" }) { text ->
                RecentSearchRow(text, onClick = { query = text }, onRemove = { LibraryStore.removeSearch(text) })
            }
        }

        if (artists.isNotEmpty()) {
            item { SectionTitle("Artistas", Modifier.padding(top = 24.dp, bottom = 8.dp)) }
            items(artists, key = { "ar" + it.name }) { a ->
                ResultRow(a.songs.first(), a.name, "Artista  •  ${a.songs.size} canciones", circle = true) {
                    LibraryStore.addSearch(query)
                    actions.openCollection(Collection.ArtistOf(a.name))
                }
            }
        }
        if (albums.isNotEmpty()) {
            item { SectionTitle("Álbumes", Modifier.padding(top = 24.dp, bottom = 8.dp)) }
            items(albums, key = { "al" + it.id }) { a ->
                ResultRow(a.songs.first(), a.title, "Álbum  •  ${a.artist}", circle = false) {
                    LibraryStore.addSearch(query)
                    actions.openCollection(Collection.AlbumOf(a.id))
                }
            }
        }
        if (cloud.isNotEmpty()) {
            item {
                SectionTitle(
                    "En tu nube", Modifier.padding(top = 24.dp, bottom = 8.dp),
                    action = if (cloud.size > 5) "Ver en Online" else null,
                ) { actions.goToTab(Tab.Online) }
            }
            items(cloud.take(5), key = { "c" + it.id }) { s ->
                SongRow(
                    s, number = null,
                    isCurrent = PlayerController.currentSongId == s.id,
                    isPlaying = PlayerController.isPlaying,
                    onClick = {
                        LibraryStore.addSearch(query)
                        PlayerController.play(cloud, cloud.indexOf(s))
                    },
                    onMore = { actions.songOptions(s, null) },
                )
            }
        }
        item {
            SectionTitle(
                if (q.isEmpty()) "Todas las canciones" else "Canciones",
                Modifier.padding(top = 24.dp, bottom = 8.dp),
            )
        }
        if (songs.isEmpty()) {
            item { InfoCard(if (q.isEmpty()) "No hay canciones en el teléfono." else "Sin resultados para \"$query\".") }
        }
        items(songs, key = { "s" + it.id }) { s ->
            SongRow(
                s, number = null,
                isCurrent = PlayerController.currentSongId == s.id,
                isPlaying = PlayerController.isPlaying,
                // La búsqueda solo sirve para encontrar la canción; después sigue el resto de la música.
                onClick = {
                    LibraryStore.addSearch(query)
                    PlayerController.play(library, library.indexOf(s))
                },
                onMore = { actions.songOptions(s, null) },
            )
        }
    }
}

/** Fila de una búsqueda anterior: tocarla la repite, la X la borra. */
@Composable
private fun RecentSearchRow(text: String, onClick: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 24.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.History, null, tint = Nocturne.TextMuted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(text, color = Nocturne.TextPrimary, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Icon(
            Icons.Rounded.Close, "Quitar de recientes", tint = Nocturne.TextMuted,
            modifier = Modifier.clip(CircleShape).clickable(onClick = onRemove).padding(10.dp).size(18.dp),
        )
    }
}

@Composable
private fun ResultRow(cover: Song, title: String, subtitle: String, circle: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 30.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(cover, 56.dp, corner = if (circle) 28.dp else 8.dp, fallbackIcon = if (circle) Icons.Rounded.Person else Icons.Rounded.Search)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, color = Nocturne.TextPrimary, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Nocturne.TextSecondary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

