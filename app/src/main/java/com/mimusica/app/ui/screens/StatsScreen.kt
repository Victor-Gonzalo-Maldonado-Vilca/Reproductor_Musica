package com.mimusica.app.ui.screens

import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.ui.graphics.vector.ImageVector
import com.mimusica.app.data.isOnline
import kotlin.math.roundToInt

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.data.Collection
import com.mimusica.app.data.DayListen
import com.mimusica.app.data.LibraryStore
import com.mimusica.app.data.ListenStats
import com.mimusica.app.data.MusicRepository
import com.mimusica.app.data.SongLinks
import com.mimusica.app.data.Song
import com.mimusica.app.playback.PlayerController
import com.mimusica.app.ui.AppActions
import com.mimusica.app.ui.components.Artwork
import com.mimusica.app.ui.theme.Nocturne
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private enum class Period(val label: String, val days: Int?) {
    Week("7 días", 7),
    Month("30 días", 30),
    All("Todo", null),
}

/** Lo que se muestra para un periodo, ya calculado. */
private class PeriodStats(
    val ms: Long,
    val plays: Map<Long, Int>,
    val songMs: Map<Long, Long>,
    /** Barras del gráfico: etiqueta y minutos. */
    val bars: List<Pair<String, Long>>,
    /** Tiempo del periodo anterior del mismo largo (para comparar); null en "Todo". */
    val previousMs: Long?,
)

private val spanish = Locale("es")

private fun compute(period: Period): PeriodStats {
    val today = LocalDate.now().toEpochDay()
    val days = ListenStats.days
    fun sumOf(list: Iterable<DayListen>): Triple<Long, Map<Long, Int>, Map<Long, Long>> {
        val plays = HashMap<Long, Int>()
        val songMs = HashMap<Long, Long>()
        list.forEach { d ->
            d.plays.forEach { (id, n) -> plays[id] = (plays[id] ?: 0) + n }
            d.songMs.forEach { (id, ms) -> songMs[id] = (songMs[id] ?: 0) + ms }
        }
        return Triple(list.sumOf { it.ms }, plays, songMs)
    }
    val n = period.days
    if (n == null) {
        val (ms, _, songMs) = sumOf(days.values)
        // Últimos 12 meses, por mes.
        val now = LocalDate.now()
        val bars = (11 downTo 0).map { back ->
            val month = now.minusMonths(back.toLong())
            val total = days.filterKeys { LocalDate.ofEpochDay(it).let { d -> d.year == month.year && d.month == month.month } }
                .values.sumOf { it.ms }
            month.month.getDisplayName(TextStyle.NARROW, spanish).uppercase() to total
        }
        // Para "Todo" se usan los conteos de siempre (incluyen lo escuchado antes de las estadísticas).
        return PeriodStats(ms, LibraryStore.playCounts, songMs, bars, null)
    }
    val from = today - n + 1
    val (ms, plays, songMs) = sumOf(ListenStats.range(from, today))
    val bars = (from..today).map { d ->
        val date = LocalDate.ofEpochDay(d)
        val label = if (n <= 7) date.dayOfWeek.getDisplayName(TextStyle.NARROW, spanish).uppercase()
        else if (date.dayOfMonth == 1 || d == from || (today - d) % 7 == 0L) date.dayOfMonth.toString() else ""
        label to (days[d]?.ms ?: 0L)
    }
    val previous = ListenStats.range(from - n, from - 1).sumOf { it.ms }
    return PeriodStats(ms, plays, songMs, bars, previous)
}

private fun formatTime(ms: Long): String {
    val min = ms / 60_000
    return when {
        ms in 1 until 60_000 -> "< 1 min"
        min < 60 -> "$min min"
        min % 60 == 0L -> "${min / 60} h"
        else -> "${min / 60} h ${min % 60} min"
    }
}

/** Ranking de canciones: por reproducciones y, a igualdad, por tiempo. Sin las borradas ni WhatsApp. */
private fun ranking(stats: PeriodStats): List<Pair<Song, Int>> {
    // Una canción de la nube y su copia en el teléfono cuentan como una sola.
    val plays = HashMap<Long, Int>()
    stats.plays.forEach { (id, n) -> SongLinks.canonical(id).let { plays[it] = (plays[it] ?: 0) + n } }
    val ms = HashMap<Long, Long>()
    stats.songMs.forEach { (id, t) -> SongLinks.canonical(id).let { ms[it] = (ms[it] ?: 0L) + t } }
    return (plays.keys + ms.keys).mapNotNull { id ->
        MusicRepository.song(id)?.takeIf { !it.isWhatsApp }?.let { it to (plays[id] ?: 0) }
    }.sortedWith(compareByDescending<Pair<Song, Int>> { it.second }.thenByDescending { ms[it.first.id] ?: 0L })
}

@Composable
fun StatsScreen(actions: AppActions, contentPadding: PaddingValues) {
    var period by remember { mutableStateOf(Period.Week) }
    // Se recalcula cuando cambia el periodo o llegan datos nuevos (ListenStats.days es observable).
    val stats = remember(period, ListenStats.days, LibraryStore.playCounts, MusicRepository.songs) { compute(period) }
    val songs = remember(stats) { ranking(stats) }
    val artists = remember(songs) {
        songs.groupBy { it.first.artist }
            .map { (name, list) -> Triple(name, list.sumOf { it.second }, list.first().first) }
            .sortedByDescending { it.second }
            .take(5)
    }
    val totalPlays = stats.plays.values.sum()

    LazyColumn(contentPadding = contentPadding) {
        item {
            Row(Modifier.padding(start = 8.dp, top = 12.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = actions.back) {
                    Icon(Icons.Rounded.ArrowBackIosNew, "Atrás", tint = Nocturne.TextPrimary, modifier = Modifier.size(20.dp))
                }
                Text("Estadísticas", color = Nocturne.TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
        }
        // ---------- Periodo ----------
        item {
            Row(
                Modifier
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Nocturne.Surface)
                    .padding(4.dp),
            ) {
                Period.entries.forEach { p ->
                    val selected = p == period
                    val bg by animateColorAsState(if (selected) Nocturne.SurfaceHigher else Color.Transparent, label = "periodo")
                    Text(
                        p.label, textAlign = TextAlign.Center, fontSize = 14.sp,
                        color = if (selected) Nocturne.TextPrimary else Nocturne.TextSecondary,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(11.dp))
                            .background(bg)
                            .clickable { period = p }
                            .padding(vertical = 10.dp),
                    )
                }
            }
        }

        if (stats.ms == 0L && totalPlays == 0) {
            item {
                InfoCard(
                    if (period == Period.All) "Escucha tu música y aquí verás cuánto tiempo, tus artistas y tus canciones favoritas."
                    else "No escuchaste música en este periodo. Las estadísticas empiezan a contarse desde la versión 4.6.",
                )
            }
            return@LazyColumn
        }

        // ---------- Tiempo escuchado ----------
        item { TimeCard(stats, totalPlays, songs.size) }
        // ---------- Actividad ----------
        item { ActivityChart(stats.bars, if (period == Period.All) "Por mes" else "Por día") }
        // ---------- Teléfono o nube ----------
        val cloudMs = stats.songMs.filterKeys { it < 0 }.values.sum()
        val phoneMs = stats.songMs.filterKeys { it >= 0 }.values.sum()
        if (cloudMs > 0) item { SourceCard(phoneMs, cloudMs) }

        // ---------- La canción del periodo ----------
        songs.firstOrNull()?.let { (top, plays) ->
            item {
                TopSongCard(
                    top, plays, stats.songMs[top.id] ?: 0,
                    title = when (period) {
                        Period.Week -> "TU CANCIÓN DE LA SEMANA"
                        Period.Month -> "TU CANCIÓN DEL MES"
                        Period.All -> "TU CANCIÓN FAVORITA"
                    },
                ) { PlayerController.play(songs.map { it.first }, 0) }
            }
        }

        // ---------- Artistas ----------
        if (artists.isNotEmpty()) {
            item { StatsTitle("Artistas más escuchados") }
            val max = artists.first().second.coerceAtLeast(1)
            itemsIndexed(artists, key = { _, a -> "a" + a.first }) { i, (name, plays, cover) ->
                RankRow(
                    rank = i + 1, cover = cover, round = true, title = name,
                    subtitle = playsText(plays), fraction = plays.toFloat() / max,
                ) {
                    actions.openCollection(if (cover.isOnline) Collection.OnlineArtist(name) else Collection.ArtistOf(name))
                }
            }
        }

        // ---------- Canciones ----------
        if (songs.size > 1) {
            item { StatsTitle("Canciones más escuchadas") }
            val top = songs.take(5)
            val max = top.first().second.coerceAtLeast(1)
            itemsIndexed(top, key = { _, s -> "s" + s.first.id }) { i, (song, plays) ->
                RankRow(
                    rank = i + 1, cover = song, round = false, title = song.title,
                    subtitle = "${song.artist}  •  ${playsText(plays)}", fraction = plays.toFloat() / max,
                ) { PlayerController.play(top.map { it.first }, i) }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

/** Cuánto escuchaste de tu teléfono y cuánto de tu nube (Google Drive), con una barra partida. */
@Composable
private fun SourceCard(phoneMs: Long, cloudMs: Long) {
    val total = (phoneMs + cloudMs).coerceAtLeast(1)
    val cloudShare = cloudMs.toFloat() / total
    Column(
        Modifier
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Nocturne.Surface)
            .padding(18.dp),
    ) {
        Text("¿De dónde escuchas?", color = Nocturne.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp))) {
            if (phoneMs > 0) Box(Modifier.weight((1f - cloudShare).coerceAtLeast(0.001f)).fillMaxHeight().background(Nocturne.Purple))
            if (cloudMs > 0) Box(Modifier.weight(cloudShare.coerceAtLeast(0.001f)).fillMaxHeight().background(Nocturne.Cyan))
        }
        Spacer(Modifier.height(14.dp))
        Row {
            SourceLegend(Icons.Rounded.Smartphone, "Teléfono", phoneMs, 1f - cloudShare, Nocturne.Purple, Modifier.weight(1f))
            SourceLegend(Icons.Rounded.Cloud, "Tu nube", cloudMs, cloudShare, Nocturne.Cyan, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SourceLegend(icon: ImageVector, label: String, ms: Long, share: Float, color: Color, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column {
            Text("$label  ${(share * 100).roundToInt()}%", color = Nocturne.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(formatTime(ms), color = Nocturne.TextSecondary, fontSize = 12.sp)
        }
    }
}

private fun playsText(n: Int) = if (n == 1) "1 reproducción" else "$n reproducciones"

@Composable
private fun StatsTitle(text: String) {
    Text(
        text, color = Nocturne.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, top = 22.dp, bottom = 8.dp),
    )
}

@Composable
private fun TimeCard(stats: PeriodStats, plays: Int, distinct: Int) {
    Column(
        Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Nocturne.Hero)
            .padding(20.dp),
    ) {
        Text("TIEMPO ESCUCHADO", color = Nocturne.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        Spacer(Modifier.height(6.dp))
        Text(formatTime(stats.ms).ifEmpty { "0 min" }, color = Nocturne.TextPrimary, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text(
            "${playsText(plays)}  •  $distinct ${if (distinct == 1) "canción" else "canciones"}",
            color = Nocturne.TextSecondary, fontSize = 14.sp,
        )
        // Comparación con el periodo anterior del mismo largo.
        val prev = stats.previousMs
        if (prev != null && prev > 0) {
            val change = ((stats.ms - prev) * 100 / prev).toInt()
            val up = change >= 0
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(Nocturne.TextPrimary.copy(alpha = 0.08f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (up) Icons.Rounded.TrendingUp else Icons.Rounded.TrendingDown, null,
                    tint = if (up) Nocturne.Cyan else Nocturne.Lavender, modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "${if (up) "+" else ""}$change% que el periodo anterior",
                    color = Nocturne.TextPrimary, fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun ActivityChart(bars: List<Pair<String, Long>>, caption: String) {
    val max = bars.maxOf { it.second }.coerceAtLeast(1)
    Column(
        Modifier
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Nocturne.Surface)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Actividad", color = Nocturne.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(caption, color = Nocturne.TextMuted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(14.dp))
        val gap = if (bars.size > 12) 3.dp else 8.dp
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Bottom) {
            bars.forEachIndexed { i, (_, ms) ->
                val target = if (ms == 0L) 0.03f else (ms.toFloat() / max).coerceAtLeast(0.06f)
                val h by animateFloatAsState(target, label = "barra")
                val last = i == bars.lastIndex // hoy / este mes
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(h)
                        .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                        .background(
                            if (ms == 0L) SolidBrush(Nocturne.SurfaceHigher)
                            else Brush.verticalGradient(
                                if (last) listOf(Nocturne.Cyan, Nocturne.Purple) else listOf(Nocturne.Purple, Nocturne.PurpleDim),
                            ),
                        ),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            bars.forEach { (label, _) ->
                Text(
                    label, color = Nocturne.TextMuted, fontSize = 11.sp, textAlign = TextAlign.Center,
                    maxLines = 1, softWrap = false, modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Suppress("FunctionName")
private fun SolidBrush(color: Color): Brush = Brush.linearGradient(listOf(color, color))

@Composable
private fun TopSongCard(song: Song, plays: Int, ms: Long, title: String, onPlay: () -> Unit) {
    Row(
        Modifier
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Nocturne.Surface)
            .clickable(onClick = onPlay)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Artwork(song, 84.dp, corner = 16.dp, rankColors = true)
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(5.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Nocturne.Background.copy(alpha = 0.75f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.EmojiEvents, null, tint = Color(0xFFFFD166), modifier = Modifier.size(15.dp)) }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Nocturne.Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Spacer(Modifier.height(4.dp))
            Text(song.title, color = Nocturne.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = Nocturne.TextSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(playsText(plays).takeIf { plays > 0 }, formatTime(ms).takeIf { ms > 0 }).joinToString("  •  "),
                color = Nocturne.TextMuted, fontSize = 12.sp,
            )
        }
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Nocturne.Purple, Nocturne.Cyan))),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.PlayArrow, "Reproducir", tint = Color.White) }
    }
}

@Composable
private fun RankRow(rank: Int, cover: Song, round: Boolean, title: String, subtitle: String, fraction: Float, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$rank", color = if (rank == 1) Nocturne.Cyan else Nocturne.TextMuted, fontSize = 16.sp,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(24.dp),
        )
        Spacer(Modifier.width(10.dp))
        Artwork(cover, 48.dp, corner = if (round) 24.dp else 10.dp, fallbackIcon = if (round) Icons.Rounded.Person else Icons.Rounded.PlayArrow)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Nocturne.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Nocturne.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            // Barra proporcional al primero del ranking.
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Nocturne.SurfaceHigh)) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(Nocturne.Purple, Nocturne.Cyan))),
                )
            }
        }
    }
}
