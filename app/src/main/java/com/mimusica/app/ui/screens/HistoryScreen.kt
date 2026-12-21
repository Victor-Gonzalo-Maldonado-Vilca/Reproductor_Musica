package com.mimusica.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.data.ListenStats
import com.mimusica.app.data.MusicRepository
import com.mimusica.app.data.Song
import com.mimusica.app.playback.PlayerController
import com.mimusica.app.ui.AppActions
import com.mimusica.app.ui.components.SongRow
import com.mimusica.app.ui.theme.Nocturne
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private class HistoryDay(val epochDay: Long, val totalMs: Long, val songs: List<Triple<Song, Long, Int>>)

private fun dayTitle(epochDay: Long): String {
    val today = LocalDate.now().toEpochDay()
    val date = LocalDate.ofEpochDay(epochDay)
    val es = Locale("es")
    return when (epochDay) {
        today -> "Hoy"
        today - 1 -> "Ayer"
        else -> {
            val weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL, es).replaceFirstChar { it.uppercase() }
            val month = date.month.getDisplayName(TextStyle.FULL, es)
            val year = if (date.year != LocalDate.now().year) " de ${date.year}" else ""
            "$weekday ${date.dayOfMonth} de $month$year"
        }
    }
}

private fun minutes(ms: Long): String {
    val min = ms / 60_000
    return when {
        ms <= 0 -> ""
        min < 1 -> "menos de 1 min"
        min < 60 -> "$min min"
        else -> "${min / 60} h ${min % 60} min"
    }
}

/** Qué escuchaste cada día, de lo más reciente a lo más antiguo. Sale del registro de Estadísticas. */
@Composable
fun HistoryScreen(actions: AppActions, contentPadding: PaddingValues) {
    val days = remember(ListenStats.days, MusicRepository.songs) {
        ListenStats.days.entries.sortedByDescending { it.key }.mapNotNull { (d, listen) ->
            val ids = listen.songMs.keys + listen.plays.keys
            val songs = ids.mapNotNull { id ->
                MusicRepository.song(id)?.takeIf { !it.isWhatsApp }?.let { Triple(it, listen.songMs[id] ?: 0L, listen.plays[id] ?: 0) }
            }.sortedByDescending { it.second }
            if (songs.isEmpty()) null else HistoryDay(d, listen.ms, songs)
        }
    }

    LazyColumn(contentPadding = contentPadding) {
        item {
            Row(Modifier.padding(start = 8.dp, top = 12.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = actions.back) {
                    Icon(Icons.Rounded.ArrowBackIosNew, "Atrás", tint = Nocturne.TextPrimary, modifier = Modifier.size(20.dp))
                }
                Text("Historial", color = Nocturne.TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (days.isEmpty()) {
            item {
                Text(
                    "Aún no hay nada aquí. Cuando escuches música, verás qué sonó cada día.",
                    color = Nocturne.TextSecondary, fontSize = 15.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                )
            }
        }
        days.forEach { day ->
            item(key = "h" + day.epochDay) {
                Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp)) {
                    Text(dayTitle(day.epochDay), color = Nocturne.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    val total = minutes(day.totalMs)
                    Text(
                        "${day.songs.size} canciones" + if (total.isNotEmpty()) " · $total" else "",
                        color = Nocturne.TextSecondary, fontSize = 13.sp,
                    )
                }
            }
            items(day.songs, key = { "s${day.epochDay}_${it.first.id}" }) { (song, ms, plays) ->
                val list = day.songs.map { it.first }
                SongRow(
                    song, number = null,
                    isCurrent = PlayerController.currentSongId == song.id,
                    isPlaying = PlayerController.isPlaying,
                    detail = listOf(minutes(ms), if (plays > 0) (if (plays == 1) "1 vez" else "$plays veces") else "")
                        .filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { null },
                    onClick = { PlayerController.play(list, list.indexOf(song)) },
                    onMore = { actions.songOptions(song, null) },
                )
            }
        }
    }
}
