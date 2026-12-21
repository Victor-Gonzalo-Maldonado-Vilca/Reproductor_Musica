package com.mimusica.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.data.AdminStats
import com.mimusica.app.data.StatsPeriod
import com.mimusica.app.ui.theme.Nocturne

/** Estadísticas de toda la nube, sumadas y sin nombres. Solo con el modo administrador. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminStatsSheet(onDismiss: () -> Unit) {
    var period by remember { mutableStateOf(StatsPeriod.Week) }
    var showUnplayed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { AdminStats.load() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Nocturne.Surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            Text("Estadísticas de la nube", color = Nocturne.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Sumadas entre todas las cuentas, sin nombres", color = Nocturne.TextMuted, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))

            when {
                AdminStats.loading && !AdminStats.loaded -> Text("Leyendo los datos de las cuentas…", color = Nocturne.TextSecondary, fontSize = 15.sp)
                AdminStats.error.isNotEmpty() -> Text(AdminStats.error, color = Nocturne.Danger, fontSize = 14.sp)
                AdminStats.loaded -> {
                    val report = remember(period, AdminStats.loaded) { AdminStats.report(period) }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Nocturne.SurfaceHigh).padding(4.dp),
                    ) {
                        StatsPeriod.entries.forEach { p ->
                            val selected = p == period
                            Text(
                                p.label, color = if (selected) Nocturne.TextPrimary else Nocturne.TextSecondary,
                                fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) Nocturne.Surface else androidx.compose.ui.graphics.Color.Transparent)
                                    .clickable { period = p }
                                    .padding(vertical = 9.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))

                    Card {
                        CardHeader(Icons.Rounded.Insights, "Resumen", "") {}
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Figure("${report.users}", "cuentas", Modifier.weight(1f))
                            Figure("${report.activeWeek}", "activas esta semana", Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Figure(minutes(report.minutes), "escuchado (${period.label.lowercase()})", Modifier.weight(1f))
                            Figure("${report.withData}", "con datos sincronizados", Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(12.dp))

                    Card {
                        Text("Canciones más escuchadas", color = Nocturne.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        if (report.topSongs.isEmpty()) Text("Todavía no hay escuchas en este periodo.", color = Nocturne.TextSecondary, fontSize = 14.sp)
                        report.topSongs.forEachIndexed { i, s ->
                            Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${i + 1}", color = Nocturne.Cyan, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(s.title, color = Nocturne.TextPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(s.artist, color = Nocturne.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(
                                    "${s.plays} ×  •  ${s.listeners} ${if (s.listeners == 1) "persona" else "personas"}",
                                    color = Nocturne.TextMuted, fontSize = 12.sp,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))

                    if (report.topArtists.isNotEmpty()) {
                        Card {
                            Text("Artistas más escuchados", color = Nocturne.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(8.dp))
                            report.topArtists.forEach { (name, n) ->
                                Row(Modifier.padding(vertical = 4.dp)) {
                                    Text(name, color = Nocturne.TextPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text("$n reproducciones", color = Nocturne.TextMuted, fontSize = 12.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }

                    val unplayed = remember(AdminStats.loaded) { AdminStats.unplayed() }
                    Card {
                        Row(Modifier.clickable { showUnplayed = !showUnplayed }, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Nadie las ha escuchado", color = Nocturne.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text("${unplayed.size} canciones de tu Drive, de siempre", color = Nocturne.TextSecondary, fontSize = 13.sp)
                            }
                            Text(if (showUnplayed) "Ocultar" else "Ver", color = Nocturne.Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (showUnplayed) {
                            Spacer(Modifier.height(8.dp))
                            unplayed.take(40).forEach { s ->
                                Text("${s.title} — ${s.artist}", color = Nocturne.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 2.dp))
                            }
                            if (unplayed.size > 40) Text("…y ${unplayed.size - 40} más", color = Nocturne.TextMuted, fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Solo cuentan las cuentas que ya sincronizaron sus datos.",
                        color = Nocturne.TextMuted, fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

private fun minutes(min: Long) = when {
    min < 60 -> "$min min"
    else -> "${min / 60} h ${min % 60} min"
}

@Composable
private fun Figure(value: String, label: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(Nocturne.SurfaceHigh).padding(12.dp),
    ) {
        Text(value, color = Nocturne.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Nocturne.TextSecondary, fontSize = 12.sp)
    }
}
